/**
 * The Elysium game server on Cloudflare.
 *
 *   player -> Spectrum -> Worker.connect -> World (Durable Object) -> container :25565
 *                                             |
 *   container's supervisor -> Saves (Worker) -+-> R2
 *
 * Voice chat comes in beside it as UDP, on the same address (see voice.ts).
 *
 * - World is one object with one name, so there is one place that decides whether
 *   the server runs, and never two servers on one world.
 * - R2 holds the world. The container's disk is empty after every stop.
 * - Each start gets a new run number. A save counts only if its run is still the
 *   current one, so an old container that is slow to die cannot overwrite newer
 *   progress.
 */
import { DurableObject, WorkerEntrypoint, WorkflowEntrypoint } from "cloudflare:workers";
import type { WorkflowEvent, WorkflowStep } from "cloudflare:workers";
import { askLogin, askStatus, kick, PacketReader, statusReply } from "./protocol";
import { BRIDGE_PORT, openBridge, voiceFlow } from "./voice";

const PORT = 25565;
const MINUTE = 60_000;
const HOUR = 60 * MINUTE;
/** The supervisor stops an empty server after 10 minutes. This is the backstop. */
const INACTIVITY = 30 * MINUTE;
/** Longest that a start may take before it is treated as failed. */
const START_LIMIT = 20 * MINUTE;
const SOCKET = { allowHalfOpen: true, secureTransport: "off" } as const;
const NAME = /^[A-Za-z0-9_]{1,16}$/;

type Phase = "asleep" | "starting" | "ready" | "stopping";
type Save = { key: string; at: number; run: number; files: number; bytes: number; reason: string };
/** A file is a list of chunks, each stored once under its SHA-256. */
type Manifest = { files: Record<string, { size: number; chunks: string[] }> };

const blobKey = (hash: string) => `blobs/${hash}`;

/**
 * The object for the current world. Cloudflare picks its data centre the first
 * time a name is used and never moves it, so the hint matters only then.
 */
function world(env: Env, name: string = env.WORLD_NAME, hint: string = env.LOCATION) {
	return env.WORLD.getByName(name, { locationHint: hint as DurableObjectLocationHint });
}

/** Each world's saves live under its own name, so tidying one never touches another. */
const inWorld = (env: Env, key: string) => `${env.WORLD_NAME}/${key}`;

const month = () => new Date().toISOString().slice(0, 7);

export class World extends DurableObject<Env> {
	constructor(ctx: DurableObjectState, env: Env) {
		super(ctx, env);
		// After a deploy the container lives on, but a new object starts without
		// its timeout and its route to R2.
		if (ctx.container?.running) {
			void ctx.blockConcurrencyWhile(async () => {
				const run = await this.get("run", 0);
				await this.attach(run);
			});
		}
	}

	private get container(): Container {
		if (!this.ctx.container) throw new Error("No container is configured for World");
		return this.ctx.container;
	}

	private async get<T>(key: string, fallback: T): Promise<T> {
		return (await this.ctx.storage.get<T>(key)) ?? fallback;
	}

	private async phase(): Promise<Phase> {
		return this.container.running ? this.get<Phase>("phase", "starting") : "asleep";
	}

	private async attach(run: number): Promise<void> {
		await this.container.interceptOutboundHttp("saves.internal", this.ctx.exports.Saves({ props: { run } }));
		await this.container.setInactivityTimeout(INACTIVITY);
	}

	// ---- starting and stopping -------------------------------------------------

	/** Returns why the server cannot start, or null when it is on its way. */
	private async wake(): Promise<string | null> {
		if (this.container.running) return null;
		const used = await this.get(`hours:${month()}`, 0);
		if (used >= Number(this.env.MAX_HOURS_PER_MONTH)) return "This month's server hours are used up.";
		const image = this.container.images["server"];
		if (!image) throw new Error("The server image is missing");

		const run = (await this.get("run", 0)) + 1;
		const save = await this.get<Save | null>("latest", null);
		const allowed = await this.get<string[]>("allowed", []);
		// Another request may have started it while this one was reading storage.
		if (this.container.running) return null;
		this.container.start({
			image,
			// CPU is billed on use. The spare cores keep a chunk generation run from
			// starving players: on 4 cores a run held the CPU at 97%.
			instance: { vcpu: 8, memoryMib: 16_384, diskMb: 30_000 },
			enableInternet: true, // Mojang checks who is joining
			env: { HEAP: this.env.HEAP, SEED: this.env.SEED, RESTORE: save?.key ?? "", ALLOWED: allowed.join(",") },
		});
		await this.ctx.storage.put({ run, phase: "starting", startedAt: Date.now(), countedAt: Date.now(), restoring: save?.key ?? null });
		await this.ctx.storage.setAlarm(Date.now() + 5 * MINUTE);
		await this.attach(run);
		return null;
	}

	/** Adds the time since the last count to this month's hours. */
	private async count(): Promise<void> {
		const now = Date.now();
		const key = `hours:${month()}`;
		const since = await this.get("countedAt", now);
		await this.ctx.storage.put({ [key]: (await this.get(key, 0)) + (now - since) / HOUR, countedAt: now });
	}

	/**
	 * Runs every 5 minutes while the container does. Renews the inactivity
	 * timeout, so that a long save after the last player leaves is not cut off.
	 */
	override async alarm(): Promise<void> {
		const now = Date.now();
		await this.count();
		if (!this.container.running) {
			await this.ctx.storage.put("phase", "asleep");
			await this.tidy();
			return;
		}
		if ((await this.phase()) === "starting" && now - (await this.get("startedAt", now)) > START_LIMIT) {
			console.error("The server did not start in time");
			await this.container.destroy();
		} else {
			await this.container.setInactivityTimeout(INACTIVITY);
		}
		await this.ctx.storage.setAlarm(now + 5 * MINUTE);
	}

	/** The supervisor reports in through Saves. False: that run is over. */
	async report(run: number, phase: Phase): Promise<boolean> {
		if (run !== (await this.get("run", 0))) return false;
		await this.count();
		await this.ctx.storage.put("phase", phase);
		return true;
	}

	// ---- saves -----------------------------------------------------------------

	async commit(run: number, save: Omit<Save, "run" | "at">): Promise<boolean> {
		if (run !== (await this.get("run", 0))) return false;
		await this.count();
		const at = Date.now();
		const full: Save = { ...save, run, at };
		await this.ctx.storage.put({ [`save:${String(at).padStart(14, "0")}`]: full, latest: full });
		return true;
	}

	private async saves(): Promise<Map<string, Save>> {
		return this.ctx.storage.list<Save>({ prefix: "save:" });
	}

	/**
	 * Thins out old saves: every save of the last 24 hours, then one a day for 30
	 * days, and those marked with "game.py keep" for good. Then deletes chunks that no kept save uses. Runs only while asleep,
	 * when nothing is uploading.
	 */
	private async tidy(): Promise<void> {
		const all = [...(await this.saves())].reverse(); // newest first
		const latest = await this.get<Save | null>("latest", null);
		const pinned = new Set(await this.get<string[]>("pinned", []));
		const days = new Set<string>();
		const keep: Save[] = [];
		const drop: [string, Save][] = [];
		for (const [id, s] of all) {
			const age = Date.now() - s.at;
			const day = new Date(s.at).toISOString().slice(0, 10);
			const wanted = pinned.has(s.key) || s.key === latest?.key || age < 24 * HOUR || (age < 30 * 24 * HOUR && !days.has(day));
			if (wanted) {
				days.add(day);
				keep.push(s);
			} else {
				drop.push([id, s]);
			}
		}
		if (!drop.length) return;

		const used = new Set<string>();
		for (const s of keep) {
			const m = await (await this.env.SAVES.get(inWorld(this.env, s.key)))?.json<Manifest>();
			// Without its list a save's chunks look unused, so touch nothing.
			if (!m) throw new Error(`Save ${s.key} has no manifest; not tidying`);
			for (const f of Object.values(m.files)) for (const c of f.chunks) used.add(inWorld(this.env, blobKey(c)));
		}
		let cursor: string | undefined;
		do {
			const page = await this.env.SAVES.list({ prefix: inWorld(this.env, "blobs/"), cursor });
			if (this.container.running) return; // someone joined; finish another day
			const unused = page.objects.filter((o) => !used.has(o.key)).map((o) => o.key);
			if (unused.length) await this.env.SAVES.delete(unused);
			cursor = page.truncated ? page.cursor : undefined;
		} while (cursor);
		for (const [id, s] of drop) {
			await this.env.SAVES.delete(inWorld(this.env, s.key));
			await this.ctx.storage.delete(id);
		}
	}

	// ---- players ---------------------------------------------------------------

	override async connect(player: Socket): Promise<void> {
		const source = player.readable.getReader() as ReadableStreamDefaultReader<Uint8Array>;
		const packets = new PacketReader(source);
		try {
			const hello = await within(10_000, packets.hello());
			if ((await this.phase()) === "ready") {
				source.releaseLock();
				await this.relay(player, packets.seen);
				return;
			}
			const answer = hello.wants === "login" ? kick(await this.answerJoin(hello.name ?? "")) : null;
			const writer = player.writable.getWriter();
			if (answer) {
				await writer.write(answer);
			} else {
				await within(10_000, packets.next()); // "what is your status?"
				await writer.write(statusReply(await this.motd(), hello.protocol));
				await writer.write((await within(10_000, packets.next())).raw); // ping: send it back
			}
			await writer.close();
		} catch (e) {
			console.log("connection ended early:", String(e));
		} finally {
			await player.close().catch(() => {});
		}
	}

	private async motd(): Promise<string> {
		const phase = await this.phase();
		if (phase === "asleep") return "Asleep. Join to wake it (about 5 minutes).";
		if (phase === "stopping") return "Saving and going to sleep.";
		const minutes = Math.round((Date.now() - (await this.get("startedAt", Date.now()))) / MINUTE);
		return `Waking up (${minutes} min so far).`;
	}

	private async answerJoin(name: string): Promise<string> {
		// The name is only a claim here. It decides who may wake the server, not
		// who may play: the real server checks the account with Mojang.
		const allowed = await this.get<string[]>("allowed", []);
		if (!allowed.some((a) => a.toLowerCase() === name.toLowerCase())) return "You are not on this server's allowlist.";
		if ((await this.phase()) === "stopping") return "The server is saving. Try again in a minute.";
		const refusal = await this.wake();
		return refusal ?? "Waking the server. Join again in about 5 minutes.";
	}

	private async relay(player: Socket, first: Uint8Array): Promise<void> {
		const server = this.container.getTcpPort(PORT).connect({ hostname: "10.0.0.1", port: PORT }, SOCKET);
		await within(5_000, server.opened);
		const writer = server.writable.getWriter();
		await writer.write(first);
		writer.releaseLock();
		await pipeBoth(player, server);
	}

	/** One player's voice packets. Null until the server is up: voice never wakes it. */
	async voice(packets: ReadableStream<Uint8Array>): Promise<ReadableStream<Uint8Array> | null> {
		if ((await this.phase()) !== "ready") return null;
		const bridge = this.container.getTcpPort(BRIDGE_PORT).connect({ hostname: "10.0.0.1", port: BRIDGE_PORT }, SOCKET);
		return openBridge(bridge, packets);
	}

	// ---- control, from game.py through Admin -----------------------------------

	async admin(op: string, args: string[]): Promise<unknown> {
		switch (op) {
			case "status":
				return {
					phase: await this.phase(),
					running: this.container.running,
					run: await this.get("run", 0),
					world: this.env.WORLD_NAME,
					// Set by game.py when it deploys, so it can tell when this version answers.
					build: (this.env as Env & { BUILD?: string }).BUILD ?? null,
					hoursThisMonth: Number((await this.get(`hours:${month()}`, 0)).toFixed(2)),
					allowed: await this.get("allowed", []),
					latest: await this.get("latest", null),
				};
			case "wake":
				return (await this.wake()) ?? "waking";
			case "sleep":
				if (!this.container.running) return "already asleep";
				this.container.signal(15); // the supervisor saves, then exits
				return "saving, then sleeping";
			case "allow":
			case "disallow": {
				const bad = args.find((n) => !NAME.test(n));
				if (bad || !args.length) throw new Error(`Not a player name: ${bad ?? "(none given)"}`);
				const names = new Map((await this.get<string[]>("allowed", [])).map((n) => [n.toLowerCase(), n]));
				for (const n of args) op === "allow" ? names.set(n.toLowerCase(), n) : names.delete(n.toLowerCase());
				await this.ctx.storage.put("allowed", [...names.values()]);
				if ((await this.phase()) === "ready") {
					for (const n of args) await this.console(`whitelist ${op === "allow" ? "add" : "remove"} ${n}`);
				}
				return [...names.values()];
			}
			case "console":
				return this.console(args.join(" "));
			case "log":
				// With a pattern, all of this run is searched: only the last 60,000 characters come back.
				return args[1]
					? this.exec(["sh", "-c", 'grep -E -e "$1" /run/elysium/server.log | tail -n "$0"', args[0], args[1]])
					: this.exec(["tail", "-n", args[0] ?? "60", "/run/elysium/server.log"]);
			case "where": {
				// Cloudflare names its data centres after airports.
				const trace = "https://www.cloudflare.com/cdn-cgi/trace";
				const here = await (await fetch(trace)).text();
				const there = this.container.running
					? await this.exec(["python3", "-c", `import os, urllib.request as u; print(u.urlopen("${trace}").read().decode(), "cores=%d" % os.cpu_count())`])
					: "";
				const colo = (text: string) => /colo=(\w+)/.exec(text)?.[1] ?? null;
				return { object: colo(here), container: colo(there), cores: /cores=(\d+)/.exec(there)?.[1] ?? null };
			}
			case "saves":
				return [...(await this.saves()).values()].reverse();
			case "keep": {
				if (![...(await this.saves()).values()].some((s) => s.key === args[0])) throw new Error("No such save");
				const pinned = [...new Set([...(await this.get<string[]>("pinned", [])), args[0]])];
				await this.ctx.storage.put("pinned", pinned);
				return pinned;
			}
			case "crashes": {
				if (args[0]) return (await (await this.env.SAVES.get(inWorld(this.env, args[0])))?.text())?.slice(0, 900_000) ?? "No such report";
				const page = await this.env.SAVES.list({ prefix: inWorld(this.env, "crashes/") });
				return page.objects.map((o) => o.key.slice(inWorld(this.env, "").length)).reverse();
			}
			case "adopt": {
				// A save made outside the server (put_save.py), in place of the one it was made from.
				const [key = "", base = "", reason = "adopted"] = args;
				if (this.container.running) throw new Error("Put the server to sleep first");
				const latest = await this.get<Save | null>("latest", null);
				if (latest?.key === key) return latest;
				if (latest?.key !== base) throw new Error(`The newest save is ${latest?.key}, not ${base}: make the changed one again from it`);
				if (!/^manifests\/[\w.-]+$/.test(key)) throw new Error("Not a save's name");
				const made = await this.env.SAVES.get(inWorld(this.env, key));
				if (!made) throw new Error("No such save");
				const all = Object.values((await made.json<Manifest>()).files);
				const at = Date.now();
				const save: Save = { key, reason, files: all.length, bytes: all.reduce((n, f) => n + f.size, 0), run: await this.get("run", 0), at };
				// Reading took a moment, and a player may have woken the server meanwhile.
				if (this.container.running) throw new Error("The server woke up meanwhile");
				const pinned = [...new Set([...(await this.get<string[]>("pinned", [])), base, key])];
				await this.ctx.storage.put({ [`save:${String(at).padStart(14, "0")}`]: save, latest: save, pinned });
				return save;
			}
			case "rollback": {
				if (this.container.running) throw new Error("Put the server to sleep first");
				const save = [...(await this.saves()).values()].find((s) => s.key === args[0]);
				if (!save) throw new Error("No such save");
				// The newer saves stay listed, so this can be undone.
				await this.ctx.storage.put("latest", save);
				return save;
			}
			default:
				throw new Error(`Unknown operation: ${op}`);
		}
	}

	private console(command: string): Promise<string> {
		return this.exec(["python3", "/opt/elysium/supervisor.py", "send", command]);
	}

	private async exec(cmd: string[]): Promise<string> {
		if (!this.container.running) throw new Error("The server is asleep");
		const out = await (await this.container.exec(cmd, { stderr: "combined" })).output();
		return new TextDecoder().decode(out.stdout).slice(-60_000);
	}
}

/**
 * The container's only way to R2. It holds no R2 key: Cloudflare routes its
 * requests for http://saves.internal here, with the run number attached where
 * the container cannot change it.
 */
export class Saves extends WorkerEntrypoint<Env, { run: number }> {
	override async fetch(request: Request): Promise<Response> {
		const owner = world(this.env);
		const { run } = this.ctx.props;
		const [, kind, id = ""] = new URL(request.url).pathname.split("/");
		const route = `${request.method} ${kind}`;

		if (route === "PUT blobs" && /^[0-9a-f]{64}$/.test(id)) {
			if (!request.body) return new Response("no body", { status: 400 });
			// R2 rejects the upload if the bytes do not match the name.
			await this.env.SAVES.put(inWorld(this.env, blobKey(id)), request.body, { sha256: id });
			return new Response("ok");
		}
		if (route === "GET blobs" && /^[0-9a-f]{64}$/.test(id)) return found(await this.env.SAVES.get(inWorld(this.env, blobKey(id))));
		if (route === "GET manifests" && /^[\w.-]+$/.test(id)) return found(await this.env.SAVES.get(inWorld(this.env, `manifests/${id}`)));
		if (route === "PUT crashes" && (id === "crashed" || id === "hung")) {
			const key = `crashes/${new Date().toISOString().replace(/[:.]/g, "-")}-run${run}-${id}.txt`;
			await this.env.SAVES.put(inWorld(this.env, key), await request.arrayBuffer());
			return new Response(key);
		}
		if (route === "POST commit") {
			const { reason, files } = await request.json<Manifest & { reason: string }>();
			const key = `manifests/${new Date().toISOString().replace(/[:.]/g, "-")}-run${run}.json`;
			await this.env.SAVES.put(inWorld(this.env, key), JSON.stringify({ files } satisfies Manifest));
			const all = Object.values(files);
			const ok = await owner.commit(run, { key, reason, files: all.length, bytes: all.reduce((n, f) => n + f.size, 0) });
			return ok ? new Response(key) : new Response("this run is over", { status: 409 });
		}
		if (route === "POST phase" && (id === "ready" || id === "stopping")) {
			return (await owner.report(run, id)) ? new Response("ok") : new Response("this run is over", { status: 409 });
		}
		return new Response("not found", { status: 404 });
	}
}

const found = (o: R2ObjectBody | null) => (o ? new Response(o.body) : new Response("not found", { status: 404 }));

/** Control from outside: game.py starts one of these for each command. */
export class Admin extends WorkflowEntrypoint<Env, { op: string; args?: string[] }> {
	override async run(event: Readonly<WorkflowEvent<{ op: string; args?: string[] }>>, step: WorkflowStep) {
		const { op, args = [] } = event.payload;
		// Not retried: "console" may not be safe to run twice.
		return step.do(op, { retries: { limit: 0, delay: 0 } }, async () => {
			const out =
				op === "probe"
					? await this.probe(args[0])
					: op === "place"
						? await world(this.env, args[0], args[1]).admin("where", [])
						: await world(this.env).admin(op, args);
			return JSON.stringify(out);
		});
	}

	/** Connects the way Spectrum does, and returns what a player would see. */
	private async probe(name?: string): Promise<unknown> {
		const begin = Date.now();
		const socket = this.ctx.exports.default.connect({ hostname: "minecraft", port: PORT }, SOCKET);
		const writer = socket.writable.getWriter();
		await writer.write(name ? askLogin(name, 0) : askStatus());
		const { id, body } = await within(15_000, new PacketReader(socket.readable.getReader() as ReadableStreamDefaultReader<Uint8Array>).next());
		const answer = id === 0 ? body.string() : `packet ${id}`;
		await socket.close().catch(() => {});
		return { ms: Date.now() - begin, answer: answer.slice(0, 2000) };
	}
}

async function within<T>(ms: number, work: Promise<T>): Promise<T> {
	let timer: ReturnType<typeof setTimeout> | undefined;
	const late = new Promise<never>((_, reject) => {
		timer = setTimeout(() => reject(new Error(`no answer within ${ms} ms`)), ms);
	});
	try {
		return await Promise.race([work, late]);
	} finally {
		clearTimeout(timer ?? null);
	}
}

/** Copies bytes both ways until either side is done, then closes both. */
async function pipeBoth(a: Socket, b: Socket): Promise<void> {
	try {
		await Promise.race([a.readable.pipeTo(b.writable), b.readable.pipeTo(a.writable)]);
	} finally {
		await Promise.allSettled([a.close(), b.close()]);
	}
}

export default class extends WorkerEntrypoint<Env> {
	override async connect(player: Socket): Promise<void> {
		// Spectrum's UDP application is voice chat; its TCP one is the game.
		// (The generated types do not list `protocol` yet.)
		if ((player as Socket & { protocol?: string }).protocol === "udp") {
			await voiceFlow(player, (packets) => world(this.env).voice(packets)).catch((e) => console.log("voice ended:", String(e)));
			return;
		}
		const server = world(this.env).connect({ hostname: "minecraft", port: PORT }, SOCKET);
		await pipeBoth(player, server).catch((e) => console.log("connection ended:", String(e)));
	}

	override fetch(): Response {
		return new Response("Not found", { status: 404 });
	}
}
