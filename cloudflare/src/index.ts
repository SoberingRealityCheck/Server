/**
 * Runs one-off jobs in Cloudflare Containers.
 *
 *   job.py -> Cloudflare API -> RunJob (Workflow) -> Job (Durable Object) -> Container
 *
 * Why each layer exists:
 * - The Workflow can be started and read through Cloudflare's API with the
 *   account token, so there is no public URL to protect. It also remembers where
 *   it was if Cloudflare restarts it.
 * - Only a Durable Object can start a container. One job id is one object, so a
 *   retry finds the running container and does not start a second one.
 * - Files gives a container one folder of R2 to read inputs from and one to put
 *   its results in. The Durable Object ties it to the job, so the container needs
 *   no key and cannot reach another job's results.
 * - Budget is a single object that every job must ask first. One object handles
 *   one request at a time, so two jobs cannot both spend the last minutes.
 */
import { DurableObject, WorkerEntrypoint, WorkflowEntrypoint } from "cloudflare:workers";
import type { WorkflowEvent, WorkflowStep } from "cloudflare:workers";

type Params = {
	image?: string;
	/** Command to run in the container. Default: the image's own job. */
	cmd?: string[];
	env?: Record<string, string>;
	vcpu?: number;
	memoryMib?: number;
	diskMb?: number;
	/** Hard stop. The container is destroyed then, whatever it is doing. */
	maxMinutes?: number;
};

type Spec = Required<Omit<Params, "cmd">> & Pick<Params, "cmd">;

type Status =
	| { state: "running"; log: string }
	| { state: "done"; exitCode: number; seconds: number; log: string; result: string | null }
	| { state: "lost"; reason: string };

const MINUTE = 60_000;
const POLL_SECONDS = 20;

function parse(p: Params | undefined): Spec {
	const spec: Spec = {
		image: p?.image ?? "bench",
		cmd: p?.cmd,
		env: p?.env ?? {},
		vcpu: p?.vcpu ?? 4,
		memoryMib: p?.memoryMib ?? 16_384,
		diskMb: p?.diskMb ?? 20_000,
		maxMinutes: p?.maxMinutes ?? 45,
	};
	const inRange = (n: number, max: number) => Number.isFinite(n) && n > 0 && n <= max;
	if (!inRange(spec.vcpu, 8) || !inRange(spec.memoryMib, 24_576) || !inRange(spec.diskMb, 40_000) || !inRange(spec.maxMinutes, 180)) {
		throw new Error("Out of range: at most 8 vcpu, 24576 memoryMib, 40000 diskMb, 180 maxMinutes");
	}
	return spec;
}

/** What a job may cost, in core-minutes. Memory counts too: 4 GiB is one core. */
const cost = (s: Spec, minutes = s.maxMinutes) => Math.ceil(Math.max(s.vcpu, s.memoryMib / 4096) * minutes);

export class Budget extends DurableObject<Env> {
	/** Reserve the job's worst case for today. Repeating a job id is free. */
	async reserve(jobId: string, amount: number): Promise<{ ok: boolean; used: number; limit: number }> {
		const limit = Number(this.env.DAILY_CORE_MINUTES);
		const day = new Date().toISOString().slice(0, 10);
		const saved = await this.ctx.storage.get<{ day: string; jobs: Record<string, number> }>("today");
		const jobs = saved?.day === day ? saved.jobs : {};
		const used = Object.values(jobs).reduce((a, b) => a + b, 0);
		if (jobId in jobs) return { ok: true, used, limit };
		if (used + amount > limit) return { ok: false, used, limit };
		jobs[jobId] = amount;
		await this.ctx.storage.put("today", { day, jobs });
		return { ok: true, used: used + amount, limit };
	}

	/** The job is over: count what it used instead of its worst case. */
	async settle(jobId: string, amount: number): Promise<void> {
		const saved = await this.ctx.storage.get<{ day: string; jobs: Record<string, number> }>("today");
		const reserved = saved?.jobs[jobId];
		if (!saved || reserved === undefined || amount >= reserved) return;
		saved.jobs[jobId] = amount;
		await this.ctx.storage.put("today", saved);
	}
}

export class Job extends DurableObject<Env> {
	private get container(): Container {
		if (!this.ctx.container) throw new Error("No container is configured for Job");
		return this.ctx.container;
	}

	constructor(ctx: DurableObjectState, env: Env) {
		super(ctx, env);
		// A restarted object forgets both settings. Without the timeout the
		// container stops as soon as the object goes idle between polls.
		if (ctx.container?.running) void ctx.blockConcurrencyWhile(() => this.keepAlive());
	}

	private async keepAlive(): Promise<void> {
		const job = await this.ctx.storage.get<string>("job");
		if (job) await this.container.interceptOutboundHttp("files.internal", this.ctx.exports.Files({ props: { job } }));
		await this.container.setInactivityTimeout(10 * MINUTE);
	}

	async start(job: string, spec: Spec): Promise<void> {
		// Checked in storage, not with `running`: a job that already ended must
		// not start again when the Workflow retries this step.
		if (await this.ctx.storage.get("startedAt")) return;
		const image = this.container.images[spec.image];
		if (!image) throw new Error(`No image "${spec.image}"`);
		await this.ctx.storage.put({ startedAt: Date.now(), job });
		await this.ctx.storage.setAlarm(Date.now() + spec.maxMinutes * MINUTE);
		this.container.start({
			image,
			instance: { vcpu: spec.vcpu, memoryMib: spec.memoryMib, diskMb: spec.diskMb },
			enableInternet: true,
			env: spec.cmd ? { ...spec.env, JOB_CMD: JSON.stringify(spec.cmd) } : spec.env,
		});
		await this.keepAlive();
	}

	private async read(cmd: string[]): Promise<string | null> {
		const out = await (await this.container.exec(cmd, { stderr: "ignore" })).output();
		return out.exitCode === 0 ? new TextDecoder().decode(out.stdout) : null;
	}

	async status(): Promise<Status> {
		if (!this.container.running) return { state: "lost", reason: "The container stopped before the job finished" };
		const ended = await this.read(["cat", "/job/status.json"]);
		const log = (await this.read(["tail", "-c", "4000", "/job/log.txt"])) ?? "";
		if (ended === null) return { state: "running", log };
		const { exitCode, seconds } = JSON.parse(ended) as { exitCode: number; seconds: number };
		return { state: "done", exitCode, seconds, log, result: await this.read(["cat", "/job/result.json"]) };
	}

	/** Stop the container. Returns the minutes since it was started. */
	async stop(): Promise<number> {
		if (this.container.running) await this.container.destroy();
		await this.ctx.storage.deleteAlarm();
		return (Date.now() - ((await this.ctx.storage.get<number>("startedAt")) ?? Date.now())) / MINUTE;
	}

	/** The hard stop. It runs even if the Workflow has died. */
	override async alarm(): Promise<void> {
		if (this.container.running) await this.container.destroy();
	}
}

export class RunJob extends WorkflowEntrypoint<Env, Params> {
	override async run(event: Readonly<WorkflowEvent<Params>>, step: WorkflowStep) {
		const spec = parse(event.payload);
		const id = event.instanceId;
		const job = () => this.env.JOB.getByName(id);

		const budget = await step.do("reserve budget", () => this.env.BUDGET.getByName("all").reserve(id, cost(spec)));
		if (!budget.ok) {
			return { state: "refused", reason: `Needs ${cost(spec)} core-minutes; ${budget.used} of ${budget.limit} used today (UTC)` };
		}

		await step.do("start container", async () => {
			await job().start(id, spec);
		});

		let last: Status = { state: "lost", reason: "Ran out of time" };
		const polls = Math.ceil((spec.maxMinutes * 60) / POLL_SECONDS);
		for (let i = 0; i < polls; i++) {
			await step.sleep(`wait ${i}`, `${POLL_SECONDS} seconds`);
			const now = await step.do(`poll ${i}`, async (): Promise<Status> => job().status());
			if (now.state !== "running") {
				last = now;
				break;
			}
		}
		const minutes = await step.do("stop container", async () => job().stop());
		await step.do("settle budget", async () => {
			await this.env.BUDGET.getByName("all").settle(id, cost(spec, minutes));
		});
		return last;
	}
}

export class Files extends WorkerEntrypoint<Env, { job: string }> {
	override async fetch(request: Request): Promise<Response> {
		const [, folder, name = ""] = new URL(request.url).pathname.split("/");
		if (!/^[\w-][\w.-]*$/.test(name)) return new Response("bad name", { status: 400 });
		if (request.method === "GET" && folder === "in") {
			const found = await this.env.FILES.get(`in/${name}`);
			return found ? new Response(found.body) : new Response("not found", { status: 404 });
		}
		// Finished pieces of earlier bakes, shared by all jobs. The name is a hash of
		// what the piece was made from (see bake/pieces.py), so it never goes stale.
		if (folder === "pieces" && /^[0-9a-f]{64}$/.test(name)) {
			if (request.method === "PUT" && request.body) {
				await this.env.FILES.put(`pieces/${name}`, request.body);
				return new Response("ok");
			}
			const found = request.method === "GET" ? await this.env.FILES.get(`pieces/${name}`) : null;
			return found ? new Response(found.body) : new Response("not found", { status: 404 });
		}
		if (request.method === "PUT" && folder === "out" && request.body) {
			await this.env.FILES.put(`out/${this.ctx.props.job}/${name}`, request.body);
			return new Response("ok");
		}
		return new Response("not found", { status: 404 });
	}
}

/** A Worker needs a default export. It has no routes, so nothing calls this. */
export default class extends WorkerEntrypoint<Env> {
	override fetch(): Response {
		return new Response("Not found", { status: 404 });
	}
}
