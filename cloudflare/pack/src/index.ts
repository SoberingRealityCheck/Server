/**
 * The client pack download page.
 *
 *   browser -> GET /         the page (page/)
 *           -> POST /unlock  the password; answers with a signed link
 *           -> GET /get/...  the file, streamed from a private R2 bucket
 *   publish.py -> Cloudflare API -> Admin (Workflow) -> R2 and Gate
 *
 * - Gate, one Durable Object, holds everything that must be counted exactly:
 *   wrong passwords, bytes handed out today, and which pack is current. A request
 *   that is over a limit never reaches R2.
 * - Publishing has no web address. Only the account's API key can start Admin.
 */
import { DurableObject, WorkerEntrypoint, WorkflowEntrypoint, type WorkflowEvent, type WorkflowStep } from "cloudflare:workers";
import icon from "../page/icon.png";
import html from "../page/index.html";
import mesa from "../page/mesa.jpg";
import css from "../page/page.css";
import script from "../page/page.js.txt";
import title from "../page/title.png";

interface Pack {
	version: string;
	world: string;
	/** Name the browser saves it under. */
	file: string;
	key: string;
	size: number;
	sha256: string;
	etag: string;
	published: string;
}

type Grant = { ok: true; pack: Pack } | { ok: false; why: "gone" | "address" | "everyone" };

const HOUR = 3_600_000;
/** Small pieces count as this much, so a flood of tiny ranges also uses up the limit. */
const LEAST = 1_000_000;

export class Gate extends DurableObject<Env> {
	constructor(ctx: DurableObjectState, env: Env) {
		super(ctx, env);
		ctx.storage.sql.exec("CREATE TABLE IF NOT EXISTS count (day TEXT, what TEXT, n REAL, PRIMARY KEY (day, what))");
	}

	private count(period: string, what: string): number {
		return this.ctx.storage.sql.exec<{ n: number }>("SELECT n FROM count WHERE day = ? AND what = ?", period, what).toArray()[0]?.n ?? 0;
	}

	private add(period: string, what: string, n: number): void {
		this.ctx.storage.sql.exec("INSERT INTO count VALUES (?1, ?2, ?3) ON CONFLICT DO UPDATE SET n = n + ?3", period, what, n);
	}

	private today(): string {
		const day = new Date().toISOString().slice(0, 10);
		// Hour rows start with their day, so this clears them too.
		this.ctx.storage.sql.exec("DELETE FROM count WHERE day < ?", day);
		return day;
	}

	private packs(): Pack[] {
		return this.ctx.storage.kv.get<Pack[]>("packs") ?? [];
	}

	/** One try at the password. A blocked address is refused even when it is right. */
	attempt(who: string, right: boolean): { ok: boolean; blocked: boolean; pack: Pack | null } {
		this.today();
		const hour = new Date().toISOString().slice(0, 13);
		const blocked = this.count(hour, `wrong ${who}`) >= Number(this.env.WRONG_PER_HOUR);
		if (!blocked && !right) this.add(hour, `wrong ${who}`, 1);
		const ok = right && !blocked;
		return { ok, blocked, pack: ok ? (this.packs()[0] ?? null) : null };
	}

	find(sha256: string): Pack | null {
		return this.packs().find((p) => p.sha256 === sha256) ?? null;
	}

	/** Takes bytes off today's allowance before they are sent. */
	spend(who: string, sha256: string, bytes: number): Grant {
		const pack = this.find(sha256);
		if (!pack) return { ok: false, why: "gone" };
		const day = this.today();
		const share = Math.max(bytes, Math.min(LEAST, pack.size)) / pack.size;
		// A hair of tolerance, because the shares are fractions.
		if (this.count(day, `sent ${who}`) + share > Number(this.env.PACKS_PER_ADDRESS) + 1e-6) return { ok: false, why: "address" };
		if (this.count(day, "sent") + share > Number(this.env.PACKS_PER_DAY) + 1e-6) return { ok: false, why: "everyone" };
		this.add(day, `sent ${who}`, share);
		this.add(day, "sent", share);
		return { ok: true, pack };
	}

	/** Makes a pack current. The one before stays, so running downloads can finish. */
	publish(pack: Pack): Pack[] {
		const packs = [pack, ...this.packs().filter((p) => p.sha256 !== pack.sha256)].slice(0, 2);
		this.ctx.storage.kv.put("packs", packs);
		return packs;
	}

	withdraw(): void {
		this.ctx.storage.kv.delete("packs");
	}

	status() {
		const day = this.today();
		const wrong = this.ctx.storage.sql.exec<{ n: number }>("SELECT COALESCE(SUM(n), 0) AS n FROM count WHERE what LIKE 'wrong %'").one().n;
		return { packs: this.packs(), packsSentToday: Number(this.count(day, "sent").toFixed(2)), wrongPasswordsToday: wrong };
	}
}

const gate = (env: Env) => env.GATE.get(env.GATE.idFromName("gate"));

/** An IPv6 home has a whole /64, so that counts as one address. */
function address(request: Request): string {
	const ip = request.headers.get("cf-connecting-ip") ?? "unknown";
	if (!ip.includes(":") || ip.includes(".")) return ip;
	const [head = "", tail = ""] = ip.split("::");
	const left = head.split(":").filter(Boolean);
	const right = tail.split(":").filter(Boolean);
	const all = ip.includes("::") ? [...left, ...Array<string>(Math.max(0, 8 - left.length - right.length)).fill("0"), ...right] : left;
	return all.slice(0, 4).map((part) => part.toLowerCase().replace(/^0+(?=.)/, "")).join(":");
}

const text = new TextEncoder();

/** Tied to the password too, so changing it ends every link already given out. */
async function sign(env: Env, message: string): Promise<ArrayBuffer> {
	const key = await crypto.subtle.importKey("raw", text.encode(`${env.LINK_KEY}\n${env.PASSWORD}`), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
	return crypto.subtle.sign("HMAC", key, text.encode(message));
}

const hex = (bytes: ArrayBuffer) => [...new Uint8Array(bytes)].map((b) => b.toString(16).padStart(2, "0")).join("");

/** Compares signatures of both sides, so timing says nothing about the text. */
async function same(env: Env, a: string, b: string): Promise<boolean> {
	return crypto.subtle.timingSafeEqual(await sign(env, `compare ${a}`), await sign(env, `compare ${b}`));
}

const PRIVATE = {
	"cache-control": "private, no-store",
	"referrer-policy": "no-referrer",
	"x-content-type-options": "nosniff",
	"x-robots-tag": "noindex",
};

const json = (body: unknown, status = 200) => Response.json(body, { status, headers: PRIVATE });
const plain = (body: string, status: number, headers = {}) => new Response(`${body}\n`, { status, headers: { ...PRIVATE, ...headers } });

const PAGE: Record<string, [type: string, body: string | ArrayBuffer]> = {
	"/": ["text/html; charset=utf-8", html],
	"/page.css": ["text/css; charset=utf-8", css],
	"/page.js": ["text/javascript; charset=utf-8", script],
	"/icon.png": ["image/png", icon],
	"/title.png": ["image/png", title],
	"/mesa.jpg": ["image/jpeg", mesa],
	"/robots.txt": ["text/plain", "User-agent: *\nDisallow: /\n"],
};

const PAGE_HEADERS = {
	"content-security-policy":
		"default-src 'none'; img-src 'self'; style-src 'self'; script-src 'self'; connect-src 'self'; form-action 'none'; base-uri 'none'; frame-ancestors 'none'",
	"referrer-policy": "no-referrer",
	"strict-transport-security": "max-age=31536000",
	"x-content-type-options": "nosniff",
	"x-robots-tag": "noindex, nofollow",
};

/** The part of the file asked for, or null if there is no such part. */
function wanted(request: Request, pack: Pack): { start: number; end: number; partial: boolean } | null {
	const whole = { start: 0, end: pack.size - 1, partial: false };
	const match = /^bytes=(\d*)-(\d*)$/.exec(request.headers.get("range") ?? "");
	const ifRange = request.headers.get("if-range");
	if (!match || (!match[1] && !match[2]) || (ifRange && ifRange !== pack.etag)) return whole;
	const start = match[1] ? Number(match[1]) : Math.max(0, pack.size - Number(match[2]));
	const end = match[1] && match[2] ? Math.min(Number(match[2]), pack.size - 1) : pack.size - 1;
	return start > end ? null : { start, end, partial: true };
}

export default class extends WorkerEntrypoint<Env> {
	async fetch(request: Request): Promise<Response> {
		const url = new URL(request.url);
		// The password must never travel unencrypted.
		if (url.protocol === "http:" && url.hostname !== "localhost") {
			url.protocol = "https:";
			return Response.redirect(url.href, 301);
		}
		const read = request.method === "GET" || request.method === "HEAD";
		const file = read && Object.hasOwn(PAGE, url.pathname) ? PAGE[url.pathname] : undefined;
		if (file) {
			const cache = file[0].startsWith("image/") ? "public, max-age=86400" : "public, max-age=300";
			return new Response(request.method === "HEAD" ? null : file[1], { headers: { ...PAGE_HEADERS, "content-type": file[0], "cache-control": cache } });
		}
		const unlock = url.pathname === "/unlock" && request.method === "POST";
		const link = /^\/get\/(\d{10})\/([0-9a-f]{64})\/([0-9a-f]{64})$/.exec(url.pathname);
		if (!unlock && !(link && read)) return plain("Not found", 404);
		if (!this.env.PASSWORD || !this.env.LINK_KEY) return plain("Not set up yet", 503);
		const who = address(request);
		if (!(await this.env.BRAKE.limit({ key: who })).success) {
			return unlock ? json({ error: "slow" }, 429) : plain("Too many requests. Wait a minute and try again.", 429, { "retry-after": "60" });
		}
		return unlock ? this.unlock(request, url, who) : this.send(request, link!, who);
	}

	private async unlock(request: Request, url: URL, who: string): Promise<Response> {
		// Only this page may ask, so another site can't use up a visitor's tries.
		if (request.headers.get("origin") !== url.origin) return json({ error: "origin" }, 403);
		const length = Number(request.headers.get("content-length") ?? NaN);
		if (!(length > 0 && length <= 1000)) return json({ error: "size" }, 413);
		const given = (await request.text()).trim();
		const { ok, blocked, pack } = await gate(this.env).attempt(who, await same(this.env, given, this.env.PASSWORD));
		if (blocked) return json({ error: "blocked" }, 429);
		if (!ok) return json({ error: "wrong" }, 403);
		if (!pack) return json({ pack: null });
		const minutes = Number(this.env.LINK_MINUTES);
		const until = Math.floor(Date.now() / 1000) + minutes * 60;
		const signature = hex(await sign(this.env, `get ${until} ${pack.sha256}`));
		return json({
			link: `/get/${until}/${pack.sha256}/${signature}`,
			minutes,
			pack: { version: pack.version, size: pack.size, published: pack.published, file: pack.file, sha256: pack.sha256 },
		});
	}

	private async send(request: Request, link: RegExpExecArray, who: string): Promise<Response> {
		const [, until = "", sha256 = "", signature = ""] = link;
		if (!(await same(this.env, signature, hex(await sign(this.env, `get ${until} ${sha256}`))))) return plain("This link isn't valid. Open the page again for a new one.", 403);
		if (Number(until) * 1000 < Date.now()) return plain("This link has expired. Open the page again for a new one.", 403);
		const found = await gate(this.env).find(sha256);
		if (!found) return plain("A newer pack is out. Open the page again.", 410);
		const part = wanted(request, found);
		if (!part) return plain("No such part of the file", 416, { "content-range": `bytes */${found.size}` });
		const { start, end, partial } = part;
		const length = end - start + 1;
		const headers = new Headers({
			...PRIVATE,
			"accept-ranges": "bytes",
			"content-type": "application/octet-stream",
			"content-disposition": `attachment; filename="${found.file}"`,
			"content-length": String(length),
			etag: found.etag,
		});
		if (partial) headers.set("content-range", `bytes ${start}-${end}/${found.size}`);
		const status = partial ? 206 : 200;
		if (request.method === "HEAD") return new Response(null, { status, headers });

		const grant = await gate(this.env).spend(who, sha256, length);
		if (!grant.ok) {
			if (grant.why === "gone") return plain("A newer pack is out. Open the page again.", 410);
			const whose = grant.why === "address" ? "Your internet connection has" : "Everyone together has";
			return plain(`${whose} reached today's download limit. It starts again at midnight UTC.`, 429);
		}
		const object = await this.env.PACKS.get(found.key, { range: { offset: start, length } });
		if (!object) return plain("The file is missing. Tell whoever sent you here.", 500);
		return new Response(object.body.pipeThrough(new FixedLengthStream(length)), { status, headers });
	}
}

type Order =
	| { op: "status" }
	| { op: "withdraw" }
	| { op: "publish"; upload: string; pieces: number; version: string; world: string; file: string; size: number; sha256: string };

/** What publish.py asks for. The API takes at most 300 MB at once, so a pack arrives in pieces. */
export class Admin extends WorkflowEntrypoint<Env, Order> {
	async run(event: Readonly<WorkflowEvent<Order>>, step: WorkflowStep) {
		const order = event.payload;
		const bucket = this.env.PACKS;
		if (order.op === "publish") {
			const pieces = Array.from({ length: order.pieces }, (_, i) => `upload/${order.upload}/${i}`);
			const key = `packs/${order.sha256}.mrpack`;
			const pack = await step.do("join", { retries: { limit: 2, delay: "5 seconds" }, timeout: "15 minutes" }, async () => {
				const joined = await bucket.createMultipartUpload(key);
				try {
					const parts: R2UploadedPart[] = [];
					for (const [i, piece] of pieces.entries()) {
						const object = await bucket.get(piece);
						if (!object) throw new Error(`piece ${i} is missing`);
						parts.push(await joined.uploadPart(i + 1, object.body));
					}
					const made = await joined.complete(parts);
					return { version: order.version, world: order.world, file: order.file, key, size: made.size, sha256: order.sha256, etag: made.httpEtag, published: new Date().toISOString() };
				} catch (e) {
					await joined.abort().catch(() => {});
					throw e;
				}
			});
			await step.do("check", { retries: { limit: 1, delay: "5 seconds" }, timeout: "15 minutes" }, async () => {
				const object = await bucket.get(key);
				const digest = new crypto.DigestStream("SHA-256");
				await object!.body.pipeTo(digest);
				const found = hex(await digest.digest);
				if (found !== order.sha256 || pack.size !== order.size) throw new Error(`the stored file is not the one sent: ${found}`);
			});
			await step.do("make current", async () => {
				const keep = (await gate(this.env).publish(pack)).map((p) => p.key);
				await this.clear(keep);
			});
		}
		if (order.op === "withdraw") {
			await step.do("withdraw", async () => {
				await gate(this.env).withdraw();
				await this.clear([]);
			});
		}
		return step.do("status", async () => JSON.stringify(await gate(this.env).status()));
	}

	/** Deletes everything in the bucket except these. */
	private async clear(keep: string[]): Promise<void> {
		const { objects } = await this.env.PACKS.list();
		const old = objects.map((o) => o.key).filter((k) => !keep.includes(k));
		if (old.length) await this.env.PACKS.delete(old);
	}
}
