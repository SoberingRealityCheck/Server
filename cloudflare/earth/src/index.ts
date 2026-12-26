/**
 * Terrain tiles for the 1:1 world: made once, then served from R2.
 *
 *   client -> Worker -> R2
 *                   \-> Maker (Durable Object) -> Container (elysium-tiles) -> R2
 *
 * - The Worker checks the token and the tile's place, and answers from R2.
 * - A Maker owns one container. A tile always goes to the same Maker, so the
 *   Maker can join requests for one tile, and neighbours share its cache.
 * - The Ledger counts, and refuses after DAILY_TILES a day.
 * - Admin is the way in from a machine that cannot reach the public address
 *   (a cloud thread): earth.py starts it through Cloudflare's API.
 */
import { DurableObject, WorkerEntrypoint, WorkflowEntrypoint } from "cloudflare:workers";
import type { WorkflowEvent, WorkflowStep } from "cloudflare:workers";

const SECOND = 1000;
const MINUTE = 60 * SECOND;
const PORT = 8080;
const IDLE = 5 * MINUTE;
const SIZE = { vcpu: 2, memoryMib: 6144, diskMb: 10_000 };
/** North America's box, in blocks (elysium-tiles/FORMAT.md). */
const BOX = { x0: -6_200_000, x1: 5_000_000, z0: -6_200_000, z1: 4_200_000 };

const text = (status: number, message: string, headers: HeadersInit = {}) => new Response(message + "\n", { status, headers });

// ---- tiles -------------------------------------------------------------------

/** elt = ground and water, elc = land cover (levels 2 to 4). */
type Tile = { level: number; tx: number; tz: number; ending: "elt" | "elc" };

function parseTile(path: string): Tile | null {
	const m = /^([0-4])\/(0|-?[1-9]\d{0,6})_(0|-?[1-9]\d{0,6})\.(elt|elc)$/.exec(path);
	if (!m || (m[4] === "elc" && Number(m[1]) < 2)) return null;
	return { level: Number(m[1]), tx: Number(m[2]), tz: Number(m[3]), ending: m[4] as Tile["ending"] };
}

function inBox({ level, tx, tz }: Tile): boolean {
	const span = 512 * 4 ** level;
	return (tx + 1) * span > BOX.x0 && tx * span < BOX.x1 && (tz + 1) * span > BOX.z0 && tz * span < BOX.z1;
}

const tileName = (t: Tile) => `${t.level}/${t.tx}_${t.tz}.${t.ending}`;
/** Fakes live apart, so they can never be taken for real tiles. */
const tileKey = (t: Tile, fake: boolean) => `tiles/${fake ? "placeholder" : "v1"}/${tileName(t)}`;

/** Real only if the header is that of this very tile. */
function kindOf(bytes: ArrayBuffer, t: Tile): "real" | "fake" | "bad" {
	if (bytes.byteLength < 24) return "bad";
	const v = new DataView(bytes);
	const magic = v.getUint32(0);
	if (magic === 0x46414b45) return "fake"; // FAKE
	const right = magic === (t.ending === "elt" ? 0x454c5431 /* ELT1 */ : 0x454c4331) /* ELC1 */ && v.getUint8(4) === t.level && v.getInt32(8, true) === t.tx && v.getInt32(12, true) === t.tz;
	return right ? "real" : "bad";
}

function makerFor(env: Env, { level, tx, tz }: Tile) {
	// FNV-1a over the parent block of 8 x 8 tiles.
	let h = 0x811c9dc5;
	for (const c of `${level}/${tx >> 3}/${tz >> 3}`) h = Math.imul(h ^ c.charCodeAt(0), 0x01000193) >>> 0;
	// ">>> 0" keeps it positive: a negative index would be an extra container.
	return makerAt(env, ((h ^ (h >>> 16)) >>> 0) % Number(env.MAX_CONTAINERS));
}

/** Deployed with fake tiles? (The generated type only knows wrangler.jsonc's value.) */
const faking = (env: Env) => (env.MAKER as string) === "placeholder";

const makerAt = (env: Env, i: number) => env.MAKER_DO.getByName(`maker-${i}`, { locationHint: "wnam" });
const ledger = (env: Env) => env.LEDGER.getByName("all", { locationHint: "wnam" });

// ---- counting ----------------------------------------------------------------

type Counts = { since: string; hits: number; joined: number; made: number; failed: number; refused: number; makeMs: number; day: string; today: number };

export class Ledger extends DurableObject<Env> {
	private counts: Counts;

	constructor(ctx: DurableObjectState, env: Env) {
		super(ctx, env);
		this.counts = ctx.storage.kv.get<Counts>("counts") ?? {
			since: new Date().toISOString(), hits: 0, joined: 0, made: 0, failed: 0, refused: 0, makeMs: 0, day: "", today: 0,
		};
	}

	/** Hits are saved a few seconds late, to write once for many. */
	private async saveSoon(): Promise<void> {
		if ((await this.ctx.storage.getAlarm()) === null) await this.ctx.storage.setAlarm(Date.now() + 5 * SECOND);
	}

	override alarm(): void {
		this.ctx.storage.kv.put("counts", this.counts);
	}

	async count(what: "hits" | "joined"): Promise<void> {
		this.counts[what]++;
		await this.saveSoon();
	}

	/** Goes up when all tiles are thrown away, so that players' machines know to drop theirs. */
	version(): number {
		return this.ctx.storage.kv.get<number>("version") ?? 1;
	}

	newVersion(): void {
		this.ctx.storage.kv.put("version", this.version() + 1);
	}

	/** Take one tile from today's allowance, before making it. */
	reserve(): boolean {
		const day = new Date().toISOString().slice(0, 10);
		if (this.counts.day !== day) Object.assign(this.counts, { day, today: 0 });
		const ok = this.counts.today < Number(this.env.DAILY_TILES);
		if (ok) this.counts.today++;
		else this.counts.refused++;
		this.ctx.storage.kv.put("counts", this.counts);
		return ok;
	}

	finish(ok: boolean, ms: number): void {
		if (ok) {
			this.counts.made++;
			this.counts.makeMs += ms;
		} else this.counts.failed++;
		this.ctx.storage.kv.put("counts", this.counts);
	}

	stats() {
		const { makeMs, ...c } = this.counts;
		return { ...c, dailyLimit: Number(this.env.DAILY_TILES), averageMakeMs: c.made ? Math.round(makeMs / c.made) : null, maker: this.env.MAKER };
	}
}

// ---- making ------------------------------------------------------------------

type Made = { status: number; how: "made" | "hit"; body: ArrayBuffer | string };

export class Maker extends DurableObject<Env> {
	private making = new Map<string, Promise<Made>>();
	private starting: Promise<void> | null = null;
	private busy = 0;
	private queue: (() => void)[] = [];
	private alarmAt = 0;

	private get container(): Container {
		if (!this.ctx.container) throw new Error("No container is configured for Maker");
		return this.ctx.container;
	}

	constructor(ctx: DurableObjectState, env: Env) {
		super(ctx, env);
		// The alarm below stops it on time; this is for when that fails.
		if (ctx.container?.running) void ctx.blockConcurrencyWhile(() => this.container.setInactivityTimeout(2 * IDLE));
	}

	async tile(t: Tile, origin: string): Promise<Made> {
		const name = tileName(t);
		const running = this.making.get(name);
		if (running) {
			this.ctx.waitUntil(ledger(this.env).count("joined"));
			return running;
		}
		const work = this.make(t, origin);
		this.making.set(name, work);
		const forget = () => void this.making.delete(name);
		work.then(async (made) => {
			// Requests keep joining until the tile is on R2, or it would be made twice.
			if (made.how === "made" && typeof made.body !== "string") {
				await this.env.FILES.put(tileKey(t, kindOf(made.body, t) === "fake"), made.body).catch((e) => console.error("not stored", name, String(e)));
			}
		}).then(forget, forget);
		return work;
	}

	private async make(t: Tile, origin: string): Promise<Made> {
		// The request may have missed R2 just before another one's tile landed there.
		const stored = await this.env.FILES.get(tileKey(t, faking(this.env)));
		if (stored) return { status: 200, how: "hit", body: await stored.arrayBuffer() };
		if (!(await ledger(this.env).reserve())) {
			return { status: 429, how: "made", body: `Daily limit reached: ${this.env.DAILY_TILES} new tiles per UTC day. Tiles already made are still served.` };
		}
		await this.slot();
		const begin = Date.now();
		let made: Made;
		try {
			made = await this.ask(t, origin);
		} catch (e) {
			made = { status: 502, how: "made", body: `Could not make ${tileName(t)}: ${e instanceof Error ? e.message : e}` };
		} finally {
			this.busy--;
			this.queue.shift()?.();
		}
		if (made.status !== 200) console.error(tileName(t), made.status, made.body);
		await ledger(this.env).finish(made.status === 200, Date.now() - begin);
		return made;
	}

	private async slot(): Promise<void> {
		if (this.busy >= Number(this.env.PARALLEL_TILES)) await new Promise<void>((go) => this.queue.push(go));
		this.busy++;
	}

	private async ask(t: Tile, origin: string): Promise<Made> {
		for (let attempt = 0; ; attempt++) {
			await this.up(origin, attempt > 0);
			let r: Response;
			let body: ArrayBuffer;
			try {
				r = await this.container.getTcpPort(PORT).fetch(`http://maker/${tileName(t)}`, { signal: AbortSignal.timeout(90 * SECOND) });
				body = await r.arrayBuffer();
			} catch (e) {
				// The program died or was swapped for a new one: one more try.
				if (attempt || (e instanceof Error && e.name === "TimeoutError")) throw e;
				continue;
			}
			if (r.status !== 200) {
				return { status: 502, how: "made", body: `The tile program answered ${r.status}: ${new TextDecoder().decode(body.slice(0, 2000))}` };
			}
			const kind = kindOf(body, t);
			if (kind === "real" || (kind === "fake" && faking(this.env))) return { status: 200, how: "made", body };
			throw new Error(kind === "fake" ? "the container still runs the placeholder" : "the answer is not this tile (wrong header)");
		}
	}

	/** Makes sure this version's program is running and answering. */
	private async up(origin: string, doubt: boolean): Promise<void> {
		if (Date.now() + IDLE - this.alarmAt > 30 * SECOND) {
			this.alarmAt = Date.now() + IDLE;
			await this.ctx.storage.setAlarm(this.alarmAt);
		}
		this.starting ??= this.start(origin, doubt).finally(() => (this.starting = null));
		await this.starting;
	}

	private async start(origin: string, doubt: boolean): Promise<void> {
		const image = this.container.images.tiles;
		if (!image) throw new Error('No image "tiles"');
				if (this.container.running) {
			// A deploy leaves the old program running. Replace it, and one that fell silent.
			if (this.ctx.storage.kv.get("image") === image && (!doubt || (await this.healthy(5 * SECOND)) === true)) return;
			await this.container.destroy();
		}
		this.ctx.storage.kv.put("image", image);
		this.container.start({
			image,
			instance: SIZE,
			enableInternet: true, // public elevation data
			env: { EARTH_DATA_URL: `${origin}/data`, EARTH_TOKEN: this.env.EARTH_TOKEN },
		});
		await this.container.setInactivityTimeout(2 * IDLE);
		const state = await this.healthy(MINUTE);
		if (state === true) return;
		if (this.container.running) await this.container.destroy();
		throw new Error(`the container did not start (${state})`);
	}

	/** True once the program answers, or what was wrong when the time was up or it exited. */
	private async healthy(ms: number): Promise<true | string> {
		let last = "no answer";
		for (const deadline = Date.now() + ms; Date.now() < deadline; ) {
			if (!this.container.running) return `it exited; ${last}`;
			try {
				const r = await this.container.getTcpPort(PORT).fetch("http://maker/health", { signal: AbortSignal.timeout(5 * SECOND) });
				await r.arrayBuffer();
				if (r.ok) return true;
				last = `health ${r.status}`;
			} catch (e) {
				last = String(e);
			}
			await new Promise((ok) => setTimeout(ok, 250));
		}
		return last;
	}

	/** Set at each use to five minutes later. */
	override async alarm(): Promise<void> {
		if (this.busy) await this.ctx.storage.setAlarm(Date.now() + MINUTE);
		else await this.stop();
	}

	async stop(): Promise<boolean> {
		const was = this.container.running;
		if (was) await this.container.destroy();
		return was;
	}

	/**
	 * Is this Maker on that build? A Maker keeps its old code for as long as its
	 * container runs, whatever is deployed, so an old one stops and resets itself.
	 */
	async renew(build: string): Promise<boolean> {
		if (this.env.BUILD === build) return true;
		await this.stop();
		setTimeout(() => this.ctx.abort("new build"), 100); // after this answer
		return false;
	}

	/** What runs now, and the image that the next start will use. */
	state() {
		const short = (image?: string) => image?.replace(/^.*sha256:/, "").slice(0, 12);
		return { build: this.env.BUILD, running: this.container.running, image: short(this.ctx.storage.kv.get<string>("image")), latest: short(this.container.images.tiles) };
	}
}

// ---- shared by the Worker and Admin --------------------------------------------

async function stats(env: Env) {
	const makers = Array.from({ length: Number(env.MAX_CONTAINERS) }, (_, i) => makerAt(env, i).state());
	return { ...(await ledger(env).stats()), containers: await Promise.all(makers) };
}

async function purge(env: Env, prefix: string): Promise<number> {
	if ("tiles/v1/".startsWith(prefix)) await ledger(env).newVersion();
	let deleted = 0;
	for (;;) {
		const page = await env.FILES.list({ prefix });
		if (!page.objects.length) return deleted;
		await env.FILES.delete(page.objects.map((o) => o.key));
		deleted += page.objects.length;
	}
}

const purgeable = (prefix: string) => /^(tiles|data)\/./.test(prefix);

// ---- the public address --------------------------------------------------------

async function same(a: string, b: string): Promise<boolean> {
	const hash = (s: string) => crypto.subtle.digest("SHA-256", new TextEncoder().encode(s));
	return crypto.subtle.timingSafeEqual(await hash(a), await hash(b));
}

async function may(request: Request, env: Env): Promise<"write" | "read" | null> {
	const given = /^Bearer (\S+)$/.exec(request.headers.get("Authorization") ?? "")?.[1] ?? "";
	// An unset secret must not match an empty token.
	if (!given) return null;
	if (env.EARTH_WRITE_TOKEN && (await same(given, env.EARTH_WRITE_TOKEN))) return "write";
	if (env.EARTH_TOKEN && (await same(given, env.EARTH_TOKEN))) return "read";
	return null;
}

const PRIVATE = { "Cache-Control": "private" };

export default class extends WorkerEntrypoint<Env> {
	override async fetch(request: Request): Promise<Response> {
		const access = await may(request, this.env);
		if (!access) return text(401, "Unauthorized", { "WWW-Authenticate": "Bearer" });
		const url = new URL(request.url);
		const { method } = request;
		if (method !== "GET" && access !== "write") return text(401, "This needs the write token");

		if (url.pathname === "/v1/version" && method === "GET") return Response.json({ version: await ledger(this.env).version() }, { headers: PRIVATE });
		if (url.pathname.startsWith("/v1/") && (method === "GET" || method === "PUT")) {
			const t = parseTile(url.pathname.slice(4));
			if (!t) return text(400, "Use /v1/{level 0-4}/{tx}_{tz}.elt, or .elc from level 2, with whole numbers");
			if (!inBox(t)) return text(404, "Outside the mapped box");
			return method === "GET" ? this.tile(t, url.origin) : this.putTile(t, request);
		}
		if (url.pathname.startsWith("/data/") && (method === "GET" || method === "PUT")) {
			let path: string;
			try {
				path = decodeURIComponent(url.pathname.slice(6));
			} catch {
				return text(400, "Bad path");
			}
			if (!path || path.length > 900 || path.split("/").some((p) => p === "" || p === "." || p === "..")) return text(400, "Bad path");
			return method === "GET" ? this.data(`data/${path}`, request) : this.put(`data/${path}`, request);
		}
		if (url.pathname === "/stats" && method === "GET") return Response.json(await stats(this.env), { headers: PRIVATE });
		if (url.pathname === "/purge" && method === "POST") {
			const prefix = url.searchParams.get("prefix") ?? "";
			if (!purgeable(prefix)) return text(400, "prefix must start with tiles/ or data/ and name something in it");
			return Response.json({ deleted: await purge(this.env, prefix) });
		}
		return text(404, "Not found");
	}

	private async tile(t: Tile, origin: string): Promise<Response> {
		const headers = { ...PRIVATE, "Content-Type": "application/octet-stream" };
		const stored = await this.env.FILES.get(tileKey(t, faking(this.env)));
		if (stored) {
			this.ctx.waitUntil(ledger(this.env).count("hits"));
			return new Response(stored.body, { headers: { ...headers, "Content-Length": String(stored.size), "x-tile": "hit" } });
		}
		const made = await makerFor(this.env, t).tile(t, origin);
		if (typeof made.body !== "string" && !faking(this.env) && kindOf(made.body, t) !== "real") {
			return text(503, "The tile program is being replaced; try again in a minute", { "Retry-After": "30" });
		}
		if (typeof made.body === "string") {
			const midnight = Math.ceil((86_400_000 - (Date.now() % 86_400_000)) / 1000);
			return text(made.status, made.body, made.status === 429 ? { "Retry-After": String(midnight) } : {});
		}
		return new Response(made.body, { headers: { ...headers, "x-tile": made.how } });
	}

	private async putTile(t: Tile, request: Request): Promise<Response> {
		const bytes = await request.arrayBuffer();
		if (kindOf(bytes, t) !== "real") return text(400, "The body is not this tile (its header must name its level, tx and tz)");
		await this.env.FILES.put(tileKey(t, false), bytes);
		return text(200, "ok");
	}

	private async data(key: string, request: Request): Promise<Response> {
		const range = request.headers.has("Range");
		let object: R2ObjectBody | null;
		try {
			object = await this.env.FILES.get(key, range ? { range: request.headers } : {});
		} catch (e) {
			return text(range ? 416 : 502, String(e));
		}
		if (!object) return text(404, "No such file");
		const headers = new Headers({ ...PRIVATE, "Content-Type": "application/octet-stream", ETag: object.httpEtag, "Accept-Ranges": "bytes" });
		const r = object.range as { offset?: number; length?: number } | undefined;
		if (!range || !r) return new Response(object.body, { headers: { ...Object.fromEntries(headers), "Content-Length": String(object.size) } });
		const offset = r.offset ?? 0;
		const length = r.length ?? object.size - offset;
		headers.set("Content-Range", `bytes ${offset}-${offset + length - 1}/${object.size}`);
		return new Response(object.body, { status: 206, headers });
	}

	private async put(key: string, request: Request): Promise<Response> {
		if (!request.body || !request.headers.has("Content-Length")) return text(411, "Send a body with Content-Length");
		await this.env.FILES.put(key, request.body);
		return text(200, "ok");
	}
}

// ---- admin, through Cloudflare's API ---------------------------------------------

type Op = { op: "stats" | "stop" | "purge" | "tile" | "test" | "crowd" | "renew"; origin: string; build?: string; prefix?: string; path?: string; paths?: string[]; at?: number };

export class Admin extends WorkflowEntrypoint<Env, Op> {
	override async run(event: Readonly<WorkflowEvent<Op>>, step: WorkflowStep) {
		const p = event.payload;
		return step.do(p.op, { retries: { limit: 0, delay: 0 }, timeout: "10 minutes" }, async () => JSON.stringify((await this.act(p)) ?? null));
	}

	private async act(p: Op): Promise<unknown> {
		switch (p.op) {
			case "stats":
				return stats(this.env);
			case "stop": {
				const all = Array.from({ length: Number(this.env.MAX_CONTAINERS) }, (_, i) => makerAt(this.env, i).stop());
				return { stopped: (await Promise.all(all)).filter(Boolean).length };
			}
			case "renew":
				return Promise.all(Array.from({ length: Number(this.env.MAX_CONTAINERS) }, (_, i) => makerAt(this.env, i).renew(p.build ?? "")));
			case "purge":
				if (!purgeable(p.prefix ?? "")) throw new Error("prefix must start with tiles/ or data/ and name something in it");
				return { deleted: await purge(this.env, p.prefix!) };
			case "tile": {
				const r = await this.call(p.origin, `/v1/${p.path}`);
				const t = parseTile(p.path ?? "");
				return { status: r.status, key: t && tileKey(t, faking(this.env)), tile: r.tile, ms: r.ms, bytes: r.bytes, message: r.status === 200 ? undefined : r.text };
			}
			case "crowd":
				await new Promise((ok) => setTimeout(ok, Math.max(0, (p.at ?? 0) - Date.now())));
				return Promise.all((p.paths ?? []).map((path) => this.call(p.origin, path)));
			case "test":
				return this.test(p.origin);
		}
	}

	private async call(origin: string, path: string, method = "GET", token: string | null = this.env.EARTH_TOKEN, body?: BodyInit, extra: Record<string, string> = {}) {
		const begin = Date.now();
		const r = await fetch(origin + path, { method, body, headers: { ...(token ? { Authorization: `Bearer ${token}` } : {}), ...extra } });
		const bytes = await r.arrayBuffer();
		return { status: r.status, tile: r.headers.get("x-tile"), ms: Date.now() - begin, bytes: bytes.byteLength, text: new TextDecoder().decode(bytes.slice(0, 200)).replace(/\.{5,}$/, "") };
	}

	/** Every route over the public address. Uses open-ocean tiles in the box's north-west corner, and makes 51. */
	private async test(origin: string) {
		const call = this.call.bind(this, origin);
		const write = this.env.EARTH_WRITE_TOKEN;
		// One run opens six connections at a time, so a crowd of 50 is ten runs of five, starting together.
		const together = async (tiles: Tile[]) => {
			const at = Date.now() + 8 * SECOND;
			const urls = tiles.map((t) => `/v1/${tileName(t)}`);
			const runs = await this.env.ADMIN.createBatch(
				Array.from({ length: 10 }, (_, i) => ({ params: { op: "crowd", origin, at, paths: urls.filter((_, j) => j % 10 === i) } satisfies Op })),
			);
			return (await Promise.all(runs.map(async (run) => {
				for (;;) {
					const s = await run.status();
					if (s.status === "complete") return JSON.parse(s.output as string) as Awaited<ReturnType<typeof call>>[];
					if (s.status === "errored" || s.status === "terminated") throw new Error(`crowd: ${JSON.stringify(s.error)}`);
					await new Promise((ok) => setTimeout(ok, SECOND));
				}
			}))).flat();
		};
		const slowest = (rs: { ms: number }[]) => Math.max(...rs.map((r) => r.ms));
		const results: Record<string, unknown>[] = [];
		const check = (name: string, got: unknown, want: unknown, more: object = {}) =>
			void results.push({ ok: got === want, name, got, ...(got === want ? {} : { want }), ...more });
		const fake = faking(this.env);
		const all = Array.from({ length: 50 }, (_, i): Tile => ({ level: 0, tx: -12_000 + (i % 10), tz: -12_000 + Math.floor(i / 10) * 8, ending: "elt" }));
		const lone: Tile = { level: 1, tx: -3000, tz: -3000, ending: "elt" };
		const wipe = () => this.env.FILES.delete([...all, lone].map((t) => tileKey(t, fake)));
		await wipe();
		await this.env.FILES.delete("data/selftest/ping.txt");
		const path = `/v1/${tileName(lone)}`;

		check("no token", (await call(path, "GET", null)).status, 401);
		check("wrong token", (await call(path, "GET", "x".repeat(43))).status, 401);
		check("unknown path, no token", (await call("/nothing", "GET", null)).status, 401);
		check("unknown path", (await call("/nothing")).status, 404);
		for (const bad of ["5/0_0.elt", "0/1.5_0.elt", "0/a_0.elt", "0/01_0.elt", "0/0_0.png", "-1/0_0.elt"]) check(`bad tile ${bad}`, (await call(`/v1/${bad}`)).status, 400);
		for (const out of ["0/9766_0.elt", "0/0_-12111.elt", "4/39_0.elt", "0/0_8204.elt"]) check(`outside ${out}`, (await call(`/v1/${out}`)).status, 404);
		check("version", /^{"version":\d+}$/.test((await call("/v1/version")).text), true);
		check("data absent", (await call("/data/selftest/ping.txt")).status, 404);
		check("data put, read token", (await call("/data/selftest/ping.txt", "PUT", undefined, "pong")).status, 401);
		check("data put", (await call("/data/selftest/ping.txt", "PUT", write, "pong")).status, 200);
		check("data get", (await call("/data/selftest/ping.txt")).text, "pong");
		const part = await call("/data/selftest/ping.txt", "GET", undefined, undefined, { Range: "bytes=1-2" });
		check("data range", `${part.status} ${part.text}`, "206 on");
		check("tile put, not a tile", (await call(path, "PUT", write, "junk")).status, 400);
		if (fake) {
			const v = new DataView(new ArrayBuffer(30));
			v.setUint32(0, 0x454c5431);
			v.setUint8(4, lone.level);
			v.setInt32(8, lone.tx, true);
			v.setInt32(12, lone.tz, true);
			check("tile put", (await call(path, "PUT", write, v.buffer as ArrayBuffer)).status, 200);
			check("purge, read token", (await call(`/purge?prefix=${tileKey(lone, false)}`, "POST")).status, 401);
			check("purge", (await call(`/purge?prefix=${tileKey(lone, false)}`, "POST", write)).text, '{"deleted":1}');
		}
		check("purge everything", (await call("/purge?prefix=", "POST", write)).status, 400);

		const first = await call(path);
		check("first request", `${first.status} ${first.tile}`, "200 made", { ms: first.ms, bytes: first.bytes, ...(first.status !== 200 || fake ? { text: first.text } : {}) });
		await new Promise((ok) => setTimeout(ok, 1500));
		const again = await call(path);
		check("second request", `${again.status} ${again.tile}`, "200 hit", { ms: again.ms });
		const times: number[] = [];
		for (let i = 0; i < 30; i++) times.push((await call(path)).ms);
		times.sort((a, b) => a - b);
		check("30 hits in a row", times.length, 30, { medianMs: times[15], p90Ms: times[27], maxMs: times[29] });

		const before = await stats(this.env);
		const same50 = await together(all.map(() => all[0]!));
		check("50 requests, one tile", same50.filter((r) => r.status === 200).length, 50, { slowestMs: slowest(same50) });
		const middle = await stats(this.env);
		check("  tiles made for them", middle.made - before.made, 1, { joined: middle.joined - before.joined });
		const each = await together(all);
		check("50 requests, 50 tiles", each.filter((r) => r.status === 200).length, 50, { slowestMs: slowest(each), failed: each.find((r) => r.status !== 200)?.text });
		const hits = await together(all);
		check("  the same again, all hits", hits.filter((r) => r.tile === "hit").length, 50, { slowestMs: slowest(hits) });
		const after = await call("/stats");
		check("stats", after.status, 200, { stats: await stats(this.env) });
		await wipe();
		await this.env.FILES.delete("data/selftest/ping.txt");
		const colo = /colo=(\w+)/.exec(await (await fetch("https://cloudflare.com/cdn-cgi/trace")).text())?.[1];
		return { failed: results.filter((r) => !r.ok).length, testedFrom: colo, results };
	}
}
