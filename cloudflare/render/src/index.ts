/**
 * The render service: one job, one fresh container, pictures into R2.
 *
 *   render.py -> R2 (job.json, overlay) -> Workflow -> Durable Object -> Container
 *
 * Separate from ../../src (the speed test and hosting jobs), so deploying one
 * cannot restart the other's containers.
 *
 * - Gate is the queue and the spending guard: at most MAX_RUNNING containers,
 *   and DAILY_CORE_MINUTES per UTC day.
 * - Renderer owns one container. The container has no key; its requests to
 *   http://store.local are answered here (Store), limited to reading the packs
 *   and its own inputs and writing its own results.
 * - The Workflow waits for a slot, runs the job and gives the slot back.
 */
import { DurableObject, WorkerEntrypoint, WorkflowEntrypoint } from "cloudflare:workers";
import type { WorkflowEvent, WorkflowStep } from "cloudflare:workers";

type Params = {
	vcpu?: number;
	memoryMib?: number;
	diskMb?: number;
	/** Hard stop, counted from the container's start. */
	maxMinutes?: number;
	/** Lower goes first when jobs are waiting for a machine. */
	priority?: number;
};
type Spec = Required<Params>;

type Status = { state: "running" } | { state: "done"; exitCode: number; seconds: number } | { state: "lost"; reason: string };

const MINUTE = 60_000;
const POLL_SECONDS = 15;
const QUEUE_SECONDS = 30;
const MAX_QUEUE_MINUTES = 180;

function parse(p: Params | undefined): Spec {
	const spec: Spec = {
		vcpu: p?.vcpu ?? 8,
		memoryMib: p?.memoryMib ?? 16_384,
		diskMb: p?.diskMb ?? 16_000,
		maxMinutes: p?.maxMinutes ?? 20,
		priority: p?.priority ?? 8,
	};
	const inRange = (n: number, max: number) => Number.isFinite(n) && n > 0 && n <= max;
	if (!inRange(spec.vcpu, 8) || !inRange(spec.memoryMib, 24_576) || !inRange(spec.diskMb, 40_000) || !inRange(spec.maxMinutes, 60)) {
		throw new Error("Out of range: at most 8 vcpu, 24576 memoryMib, 40000 diskMb, 60 maxMinutes");
	}
	return spec;
}

/** Core-minutes per minute. 4 GiB of memory counts as one core. */
const cores = (s: Spec) => Math.max(s.vcpu, s.memoryMib / 4096);

type Day = {
	day: string;
	spent: number;
	running: Record<string, { reserved: number; until: number }>;
	waiting?: Record<string, { priority: number; seen: number }>;
};

export class Gate extends DurableObject<Env> {
	private async load(): Promise<Day> {
		const today = new Date().toISOString().slice(0, 10);
		const saved = (await this.ctx.storage.get<Day>("gate")) ?? { day: today, spent: 0, running: {} };
		if (saved.day !== today) Object.assign(saved, { day: today, spent: 0 });
		// A job whose Workflow died keeps its worst case on the bill and frees its slot.
		for (const [id, r] of Object.entries(saved.running)) {
			if (r.until < Date.now()) {
				saved.spent += r.reserved;
				delete saved.running[id];
			}
		}
		return saved;
	}

	async acquire(id: string, spec: Spec): Promise<{ state: "ok" | "wait" | "refused"; why?: string }> {
		const g = await this.load();
		if (id in g.running) return { state: "ok" };
		// A one-day raise ends by itself at 00:00 UTC.
		const limit = Number(g.day === this.env.BOOST_DAY ? this.env.BOOST_CORE_MINUTES : this.env.DAILY_CORE_MINUTES);
		// Waiting jobs ask every 30 s, so one not heard from is paused or gone.
		const waiting = Object.fromEntries(Object.entries(g.waiting ?? {}).filter(([k, w]) => k !== id && w.seen > Date.now() - 3 * QUEUE_SECONDS * 1000));
		const outranked = Object.values(waiting).some((w) => w.priority < spec.priority);
		const need = Math.ceil(cores(spec) * spec.maxMinutes);
		const held = Object.values(g.running).reduce((a, r) => a + r.reserved, 0);
		let out: { state: "ok" | "wait" | "refused"; why?: string };
		if (g.spent + need > limit) {
			out = { state: "refused", why: `needs ${need} core-minutes; ${Math.round(g.spent)} of ${limit} spent today (UTC)` };
		} else if (outranked || g.spent + held + need > limit || Object.keys(g.running).length >= Number(this.env.MAX_RUNNING)) {
			waiting[id] = { priority: spec.priority, seen: Date.now() };
			out = { state: "wait" };
		} else {
			g.running[id] = { reserved: need, until: Date.now() + (spec.maxMinutes + 3) * MINUTE };
			out = { state: "ok" };
		}
		g.waiting = waiting;
		await this.ctx.storage.put("gate", g);
		return out;
	}

	/** Give the slot back and pay for the time used, not the time reserved. */
	async release(id: string, coreMinutes: number): Promise<void> {
		const g = await this.load();
		const r = g.running[id];
		if (!r) return;
		g.spent += Math.min(coreMinutes, r.reserved);
		delete g.running[id];
		await this.ctx.storage.put("gate", g);
	}
}

export class Store extends WorkerEntrypoint<Env, { job: string }> {
	override async fetch(request: Request): Promise<Response> {
		const path = decodeURIComponent(new URL(request.url).pathname.slice(1));
		const { job } = this.ctx.props;
		if (request.method === "GET" && (path.startsWith("packs/") || path.startsWith("cache/") || path.startsWith(`in/${job}/`))) {
			const object = await this.env.BUCKET.get(path);
			return object ? new Response(object.body, { headers: { "content-length": String(object.size) } }) : new Response("Not found", { status: 404 });
		}
		if (request.method === "PUT" && path.startsWith("out/") && !path.includes("..")) {
			const body = await request.arrayBuffer();
			await this.env.BUCKET.put(`out/${job}/${path.slice(4)}`, body);
			return new Response("ok");
		}
		// Saved worlds are shared: named by a hash of what shaped them.
		if (request.method === "PUT" && /^cache\/[0-9a-f]{24}\.tar\.gz$/.test(path)) {
			await this.env.BUCKET.put(path, await request.arrayBuffer());
			return new Response("ok");
		}
		return new Response("Forbidden", { status: 403 });
	}
}

export class Renderer extends DurableObject<Env> {
	private get container(): Container {
		if (!this.ctx.container) throw new Error("No container is configured for Renderer");
		return this.ctx.container;
	}

	constructor(ctx: DurableObjectState, env: Env) {
		super(ctx, env);
		if (ctx.container?.running) void ctx.blockConcurrencyWhile(() => this.keepAlive());
	}

	private keepAlive(): Promise<void> {
		return this.container.setInactivityTimeout(10 * MINUTE);
	}

	private async intercept(job: string): Promise<void> {
		const exports = this.ctx.exports as unknown as { Store(o: { props: { job: string } }): Fetcher };
		await this.container.interceptOutboundHttp("store.local", exports.Store({ props: { job } }));
	}

	async start(job: string, spec: Spec): Promise<void> {
		if (await this.ctx.storage.get("startedAt")) return;
		const image = this.container.images.render;
		if (!image) throw new Error('No image "render"');
		await this.ctx.storage.put("startedAt", Date.now());
		await this.ctx.storage.setAlarm(Date.now() + spec.maxMinutes * MINUTE);
		await this.intercept(job);
		this.container.start({
			image,
			instance: { vcpu: spec.vcpu, memoryMib: spec.memoryMib, diskMb: spec.diskMb },
			enableInternet: true, // mods the image does not have are fetched from Modrinth
			env: { JOB_ID: job },
		});
		await this.keepAlive();
	}

	async status(): Promise<Status> {
		if (!this.container.running) return { state: "lost", reason: "The container stopped before the job finished" };
		const p = await this.container.exec(["cat", "/job/status.json"], { stderr: "ignore" });
		const out = await p.output();
		if (out.exitCode !== 0) return { state: "running" };
		const { exitCode, seconds } = JSON.parse(new TextDecoder().decode(out.stdout)) as { exitCode: number; seconds: number };
		return { state: "done", exitCode, seconds };
	}

	async stop(): Promise<void> {
		if (this.container.running) await this.container.destroy();
		await this.ctx.storage.deleteAlarm();
	}

	override async alarm(): Promise<void> {
		if (this.container.running) await this.container.destroy();
	}
}

export class RunRender extends WorkflowEntrypoint<Env, Params> {
	override async run(event: Readonly<WorkflowEvent<Params>>, step: WorkflowStep) {
		const spec = parse(event.payload);
		const id = event.instanceId;
		const gate = () => this.env.GATE.getByName("all");
		const renderer = () => this.env.RENDERER.getByName(id);

		let slot = false;
		for (let i = 0; i < (MAX_QUEUE_MINUTES * 60) / QUEUE_SECONDS && !slot; i++) {
			const got = await step.do(`queue ${i}`, async () => gate().acquire(id, spec));
			if (got.state === "refused") return { state: "refused", reason: got.why };
			slot = got.state === "ok";
			if (!slot) await step.sleep(`queued ${i}`, `${QUEUE_SECONDS} seconds`);
		}
		if (!slot) return { state: "refused", reason: "No machine came free in three hours" };

		const started = await step.do("clock", async () => Date.now());
		let last: Status = { state: "lost", reason: "Ran out of time" };
		let minutes = spec.maxMinutes;
		try {
			await step.do("start container", async () => {
				await renderer().start(id, spec);
			});
			for (let i = 0; i < Math.ceil((spec.maxMinutes * 60) / POLL_SECONDS); i++) {
				await step.sleep(`wait ${i}`, `${POLL_SECONDS} seconds`);
				const now = await step.do(`poll ${i}`, async (): Promise<Status> => renderer().status());
				if (now.state !== "running") {
					last = now;
					break;
				}
			}
		} finally {
			await step.do("stop container", async () => {
				await renderer().stop();
			});
			minutes = await step.do("release slot", async () => {
				const used = (Date.now() - started) / MINUTE;
				await gate().release(id, cores(spec) * used);
				return used;
			});
		}
		// Upper bound: list prices with every core busy, ignoring what the plan includes.
		const usd = minutes * 60 * (spec.vcpu * 0.00002 + (spec.memoryMib / 1024) * 0.0000025);
		return { ...last, minutes: Math.round(minutes * 10) / 10, usdAtMost: Math.round(usd * 1000) / 1000 };
	}
}

export default class extends WorkerEntrypoint<Env> {
	override fetch(): Response {
		return new Response("Not found", { status: 404 });
	}
}
