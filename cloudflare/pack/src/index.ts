/**
 * The client pack download page.
 *
 *   browser -> GET /         the page (page/)
 *           -> GET /guide    how to update an installed pack, open to anyone
 *           -> POST /unlock  the password; answers with a signed link
 *           -> GET /get/...  the file, streamed from a private R2 bucket
 *           -> POST /ask     a request to join the server
 *   game    -> GET /update/head, /update/file/SHA256   what an installed pack needs to update
 *                            itself (minecraft/elysium-update); the key is in every pack
 *   owner   -> /requests     lists the requests; Approve puts the name on the game
 *                            server's allowlist through elysium-game-admin
 *   publish.py -> Cloudflare API -> Admin (Workflow) -> R2 and Gate
 *
 * - Gate, one Durable Object, holds everything that must be counted exactly:
 *   wrong passwords, bytes handed out today, and which pack is current. It also
 *   keeps the requests, with real names, which only /requests ever shows. A request
 *   that is over a limit never reaches R2.
 * - Publishing has no web address. Only the account's API key can start Admin.
 */
import { DurableObject, WorkerEntrypoint, WorkflowEntrypoint, type WorkflowEvent, type WorkflowStep } from "cloudflare:workers";
import guide from "../page/guide.html";
import guideInstallation from "../page/guide-installation.jpg";
import guideInstance from "../page/guide-instance.jpg";
import guideTitle from "../page/guide-title.jpg";
import guideUpdate from "../page/guide-update.jpg";
import icon from "../page/icon.png";
import html from "../page/index.html";
import mesa from "../page/mesa.jpg";
import css from "../page/page.css";
import script from "../page/page.js.txt";
import requestsHtml from "../page/requests.html";
import requestsScript from "../page/requests.js.txt";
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
	/** For packs that update themselves. */
	update?: Update;
}

interface Update {
	serial: number;
	/** SHA-256 of the packed list of files, which is one of the files below. */
	list: string;
	/** Of the unpacked list, made with a key that isn't on Cloudflare. */
	signature: string;
	/** SHA-256 of the key that is in this pack. */
	key: string;
	/** Files Modrinth doesn't have, SHA-256 to size, each at files/SHA-256 in the bucket. */
	files: Record<string, number>;
}

type Grant = { ok: true; pack: Pack } | { ok: false; why: "gone" | "address" | "everyone" };

type Answer = "waiting" | "approved" | "declined";

interface Person {
	/** As Minecraft spells it. */
	name: string;
	real: string;
	/** Whether the name was found; 0 means the lookup didn't answer. */
	checked: number;
	answer: Answer;
	asked: string;
	/** The name asked for before, if this request replaces another. */
	was: string | null;
	/** 1 if that was proven, 0 if the browser only said so. */
	proven: number;
	[column: string]: SqlStorageValue;
}

/** Names also go to the game server's console, so nothing else may pass. */
const NAME = /^[A-Za-z0-9_]{3,16}$/;
/** Small pieces count as this much, so a flood of tiny ranges also uses up the limit. */
const LEAST = 1_000_000;

export class Gate extends DurableObject<Env> {
	constructor(ctx: DurableObjectState, env: Env) {
		super(ctx, env);
		ctx.storage.sql.exec("CREATE TABLE IF NOT EXISTS count (day TEXT, what TEXT, n REAL, PRIMARY KEY (day, what))");
		ctx.storage.sql.exec("CREATE TABLE IF NOT EXISTS person (id TEXT PRIMARY KEY, name TEXT, real TEXT, checked INTEGER, answer TEXT, asked TEXT)");
		if (!ctx.storage.sql.exec("SELECT 1 FROM pragma_table_info('person') WHERE name = 'was'").toArray().length) {
			ctx.storage.sql.exec("ALTER TABLE person ADD COLUMN was TEXT");
			ctx.storage.sql.exec("ALTER TABLE person ADD COLUMN proven INTEGER DEFAULT 0");
		}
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

	/** What an installed pack compares itself with. */
	head(): { serial: number; version: string; list: string; signature: string } | null {
		const pack = this.packs()[0];
		return pack?.update ? { serial: pack.update.serial, version: pack.version, list: pack.update.list, signature: pack.update.signature } : null;
	}

	/** Size of a file for updates, or null. The release before stays, so running updates can finish. */
	part(sha256: string): number | null {
		return this.packs().map((p) => p.update?.files[sha256]).find((size) => size !== undefined) ?? null;
	}

	/** Takes bytes off today's allowance before they are sent. Without a pack's hash they count as parts of the current one. */
	spend(who: string, sha256: string | null, bytes: number): Grant {
		const pack = sha256 ? this.find(sha256) : this.packs()[0];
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

	/** Hashes of the update keys that open something, and until when. The current pack's has no end. */
	private keys(): Record<string, number | null> {
		return this.ctx.storage.kv.get<Record<string, number | null>>("keys") ?? {};
	}

	opens(key: string): boolean {
		const keys = this.keys();
		const until = Object.hasOwn(keys, key) ? keys[key] : 0;
		return until === null || until! > Date.now();
	}

	/** A key that isn't in the new pack goes on for a while, so that packs with it can still update to the new one. */
	private renew(key: string): void {
		const end = Date.now() + Number(this.env.OLD_KEY_DAYS) * 86_400_000;
		const old = Object.entries(this.keys()).map(([k, until]) => [k, until ?? end] as const);
		this.ctx.storage.kv.put("keys", Object.fromEntries([...old.filter(([k, until]) => k !== key && until > Date.now()), [key, null]]));
	}

	dropOldKeys(): void {
		this.ctx.storage.kv.put("keys", Object.fromEntries(Object.entries(this.keys()).filter(([, until]) => until === null)));
	}

	/** Makes a pack current. The one before stays, so running downloads can finish. */
	publish(pack: Pack): Pack[] {
		if (pack.update) this.renew(pack.update.key);
		const packs = [pack, ...this.packs().filter((p) => p.sha256 !== pack.sha256)].slice(0, 2);
		this.ctx.storage.kv.put("packs", packs);
		return packs;
	}

	withdraw(): void {
		this.ctx.storage.kv.delete("packs");
	}

	person(name: string): { name: string; answer: Answer; asked: string } | null {
		return this.ctx.storage.sql.exec<{ name: string; answer: Answer; asked: string }>("SELECT name, answer, asked FROM person WHERE id = ?", name.toLowerCase()).toArray()[0] ?? null;
	}

	/** One more request or correction from this address today, if it may. */
	private another(who: string): boolean {
		const day = this.today();
		if (this.count(day, `ask ${who}`) >= Number(this.env.REQUESTS_PER_ADDRESS)) return false;
		this.add(day, `ask ${who}`, 1);
		return true;
	}

	private insert(name: string, real: string, checked: boolean, was: string | null, proven: boolean): string {
		const asked = new Date().toISOString();
		this.ctx.storage.sql.exec(
			"INSERT INTO person (id, name, real, checked, answer, asked, was, proven) VALUES (?, ?, ?, ?, 'waiting', ?, ?, ?)",
			name.toLowerCase(), name, real, checked ? 1 : 0, asked, was, proven ? 1 : 0,
		);
		return asked;
	}

	/** Keeps the first request for a name, so nobody can rewrite someone else's. */
	ask(who: string, name: string, real: string, checked: boolean, was: string | null): { answer: Answer; asked?: string } | "full" {
		const known = this.person(name);
		if (known) return { answer: known.answer };
		const waiting = this.ctx.storage.sql.exec<{ n: number }>("SELECT COUNT(*) AS n FROM person WHERE answer = 'waiting'").one().n;
		if (waiting >= Number(this.env.MOST_WAITING) || !this.another(who)) return "full";
		return { answer: "waiting", asked: this.insert(name, real, checked, was, false) };
	}

	/**
	 * Corrects a request; the caller has checked that it is the asker's own. Another
	 * Minecraft name has to be approved again. Says what the answer was before.
	 */
	change(who: string, old: string, since: string, name: string, real: string, checked: boolean): { answer: Answer; asked: string; before: Answer } | "gone" | "taken" | "full" {
		const mine = this.person(old);
		if (!mine || mine.asked !== since) return "gone";
		const renamed = mine.name.toLowerCase() !== name.toLowerCase();
		if (renamed && this.person(name)) return "taken";
		if (!this.another(who)) return "full";
		if (!renamed) {
			const answer = mine.answer === "approved" ? "approved" : "waiting";
			this.ctx.storage.sql.exec("UPDATE person SET real = ?, answer = ? WHERE id = ?", real, answer, name.toLowerCase());
			return { answer, asked: mine.asked, before: mine.answer };
		}
		this.ctx.storage.sql.exec("DELETE FROM person WHERE id = ?", mine.name.toLowerCase());
		return { answer: "waiting", asked: this.insert(name, real, checked, mine.name, true), before: mine.answer };
	}

	people(): Person[] {
		return this.ctx.storage.sql.exec<Person>("SELECT name, real, checked, answer, asked, was, proven FROM person ORDER BY asked DESC").toArray();
	}

	/** False if the request is gone, because its asker has just changed the name. */
	decide(name: string, answer: Answer | "deleted"): boolean {
		if (!this.person(name)) return false;
		if (answer === "deleted") {
			this.ctx.storage.sql.exec("DELETE FROM person WHERE id = ?", name.toLowerCase());
			return true;
		}
		this.ctx.storage.sql.exec("UPDATE person SET answer = ? WHERE id = ?", answer, name.toLowerCase());
		return true;
	}

	status() {
		const day = this.today();
		const wrong = this.ctx.storage.sql.exec<{ n: number }>("SELECT COALESCE(SUM(n), 0) AS n FROM count WHERE what LIKE 'wrong %'").one().n;
		const requests = Object.fromEntries(
			this.ctx.storage.sql.exec<{ answer: string; n: number }>("SELECT answer, COUNT(*) AS n FROM person GROUP BY answer").toArray().map((row) => [row.answer, row.n]),
		);
		const packs = this.packs().map(({ update, ...pack }) => ({ ...pack, release: update?.serial ?? null }));
		const updateKeys = Object.values(this.keys()).map((until) => (until === null ? "current" : new Date(until).toISOString()));
		return { packs, updateKeys, requests, packsSentToday: Number(this.count(day, "sent").toFixed(2)), wrongPasswordsToday: wrong };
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

/** Tied to a password too, so changing it ends everything signed with it. */
async function sign(env: Env, message: string, password = env.PASSWORD): Promise<ArrayBuffer> {
	const key = await crypto.subtle.importKey("raw", text.encode(`${env.LINK_KEY}\n${password}`), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
	return crypto.subtle.sign("HMAC", key, text.encode(message));
}

const hex = (bytes: ArrayBuffer) => [...new Uint8Array(bytes)].map((b) => b.toString(16).padStart(2, "0")).join("");

/** Compares signatures of both sides, so timing says nothing about the text. */
async function same(env: Env, a: string, b: string): Promise<boolean> {
	return crypto.subtle.timingSafeEqual(await sign(env, `compare ${a}`), await sign(env, `compare ${b}`));
}

/** Puts names on the game server's allowlist or takes them off. It doesn't wake the server. */
async function tellServer(env: Env, op: "allow" | "disallow", names: string[]): Promise<void> {
	const run = await env.GAME.create({ id: `${op}-${crypto.randomUUID().slice(0, 13)}`, params: { op, args: names.filter((n) => NAME.test(n)) } });
	for (let tries = 0; tries < 40; tries++) {
		const { status } = await run.status();
		if (status === "complete") return;
		if (status === "errored" || status === "terminated") break;
		await scheduler.wait(500);
	}
	throw new Error("the game server didn't confirm the change");
}

/**
 * Minecraft's own spelling of a name, null if nobody has it, undefined without an answer.
 * Mojang's own service refuses requests from Workers, so this asks playerdb.co, a public
 * lookup that passes them on. It gets the Minecraft name and nothing else.
 */
async function minecraftName(name: string): Promise<string | null | undefined> {
	try {
		const found = await fetch(`https://playerdb.co/api/player/minecraft/${name}`, { signal: AbortSignal.timeout(5000) });
		const { code, data } = (await found.json()) as { code?: string; data?: { player?: { username?: unknown } } };
		if (code === "minecraft.invalid_username") return null;
		const spelled = data?.player?.username;
		if (typeof spelled === "string" && spelled.toLowerCase() === name.toLowerCase()) return spelled;
	} catch {
		// Clay sees that the name wasn't checked.
	}
	return undefined;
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
	"/guide": ["text/html; charset=utf-8", guide],
	"/guide-installation.jpg": ["image/jpeg", guideInstallation],
	"/guide-instance.jpg": ["image/jpeg", guideInstance],
	"/guide-title.jpg": ["image/jpeg", guideTitle],
	"/guide-update.jpg": ["image/jpeg", guideUpdate],
	"/page.css": ["text/css; charset=utf-8", css],
	"/page.js": ["text/javascript; charset=utf-8", script],
	"/requests": ["text/html; charset=utf-8", requestsHtml],
	"/requests.js": ["text/javascript; charset=utf-8", requestsScript],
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

/** The text fields of a JSON object; anything else counts as empty. */
function parse(body: string): Record<string, string | undefined> {
	try {
		const given: unknown = JSON.parse(body);
		return Object.fromEntries(Object.entries(given ?? {}).filter(([, value]) => typeof value === "string"));
	} catch {
		return {};
	}
}

/** The part of the file asked for, or null if there is no such part. */
function wanted(request: Request, pack: { size: number; etag: string }): { start: number; end: number; partial: boolean } | null {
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
		const update = /^\/update\/(?:(head)|file\/([0-9a-f]{64}))$/.exec(url.pathname);
		if (update && request.method === "GET") return this.update(request, update[2] ?? null);
		const file = read && Object.hasOwn(PAGE, url.pathname) ? PAGE[url.pathname] : undefined;
		if (file) {
			const cache = file[0].startsWith("image/") ? "public, max-age=86400" : "public, max-age=300";
			return new Response(request.method === "HEAD" ? null : file[1], { headers: { ...PAGE_HEADERS, "content-type": file[0], "cache-control": cache } });
		}
		const unlock = url.pathname === "/unlock" && request.method === "POST";
		const ask = url.pathname === "/ask" && request.method === "POST";
		const owner = /^\/requests\/(open|list|decide)$/.exec(url.pathname)?.[1];
		const link = /^\/get\/(\d{10})\/([0-9a-f]{64})\/([0-9a-f]{64})$/.exec(url.pathname);
		if (!unlock && !ask && !(owner && request.method === "POST") && !(link && read)) return plain("Not found", 404);
		if (!this.env.PASSWORD || !this.env.LINK_KEY || !this.env.OWNER_PASSWORD) return plain("Not set up yet", 503);
		const who = address(request);
		if (!(await this.env.BRAKE.limit({ key: who })).success) {
			return !link ? json({ error: "slow" }, 429) : plain("Too many requests. Wait a minute and try again.", 429, { "retry-after": "60" });
		}
		if (link) return this.send(request, link, who);

		// Only these pages may post, so another site can't act for a visitor.
		if (request.headers.get("origin") !== url.origin) return json({ error: "origin" }, 403);
		const length = Number(request.headers.get("content-length") ?? NaN);
		if (!(length >= 0 && length <= 1000)) return json({ error: "size" }, 413);
		const body = await request.text();
		if (unlock) return this.unlock(body.trim(), who);
		if (ask) return this.ask(body, who);
		return this.owner(owner!, body, request, who);
	}

	private async unlock(given: string, who: string): Promise<Response> {
		const { ok, blocked, pack } = await gate(this.env).attempt(who, await same(this.env, given, this.env.PASSWORD));
		if (blocked) return json({ error: "blocked" }, 429);
		if (!ok) return json({ error: "wrong" }, 403);
		const minutes = Number(this.env.LINK_MINUTES);
		const until = Math.floor(Date.now() / 1000) + minutes * 60;
		const ticket = `${until}.${hex(await sign(this.env, `ask ${until}`))}`;
		if (!pack) return json({ minutes, ticket, pack: null });
		const signature = hex(await sign(this.env, `get ${until} ${pack.sha256}`));
		return json({
			link: `/get/${until}/${pack.sha256}/${signature}`,
			minutes,
			ticket,
			pack: { version: pack.version, size: pack.size, published: pack.published, file: pack.file, sha256: pack.sha256 },
		});
	}

	/** Is this "expiry.signature" one we made, and still good? */
	private async valid(token: string, purpose: string, password: string): Promise<boolean> {
		const [, until = "", signature = ""] = /^(\d{10})\.([0-9a-f]{64})$/.exec(token) ?? [];
		return (await same(this.env, signature, hex(await sign(this.env, `${purpose} ${until}`, password)))) && Number(until) * 1000 > Date.now();
	}

	/** Proves to a later visit that a request is its own. It outlives the friends' password. */
	private async own(name: string, asked: string): Promise<string> {
		return `${asked}.${hex(await sign(this.env, `own ${name.toLowerCase()} ${asked}`, ""))}`;
	}

	/**
	 * A request to join. Without a real name it only looks up the answer so far. With
	 * "old" it corrects an earlier request: "key" shows that it is the asker's own. Without
	 * the key it is a new request, and the owner sees which one it says it replaces.
	 */
	private async ask(body: string, who: string): Promise<Response> {
		const given = parse(body);
		if (!(await this.valid(given.ticket ?? "", "ask", this.env.PASSWORD))) return json({ error: "expired" }, 403);
		const name = (given.name ?? "").trim();
		if (!NAME.test(name)) return json({ error: "name" }, 400);
		const door = gate(this.env);
		const old = NAME.test(given.old ?? "") ? given.old! : null;
		const since = (given.key ?? "").slice(0, -65);
		const mine = old !== null && since !== "" && (await same(this.env, given.key!, await this.own(old, since)));
		if (given.real === undefined || !mine) {
			const known = await door.person(name);
			if (known && old && given.real !== undefined) return json({ error: "locked" }, 409);
			if (known) return json({ name: known.name, answer: known.answer });
			if (given.real === undefined) return json({ name, answer: null });
		}
		// Control and direction characters could make a name look like something else in the list.
		const real = given.real.replace(/[\p{C}\p{Zl}\p{Zp}]/gu, "").trim().slice(0, 60);
		if (!real) return json({ error: "real" }, 400);
		const spelled = await minecraftName(name);
		if (spelled === null) return json({ error: "nobody" }, 404);
		const right = spelled ?? name;
		if (!mine) {
			const made = await door.ask(who, right, real, spelled !== undefined, old);
			if (made === "full") return json({ error: "full" }, 429);
			return json({ name: right, answer: made.answer, key: made.asked && (await this.own(right, made.asked)) });
		}
		const made = await door.change(who, old, since, right, real, spelled !== undefined);
		if (typeof made === "string") return json({ error: made }, made === "full" ? 429 : 409);
		if (made.before === "approved" && right.toLowerCase() !== old.toLowerCase()) {
			// The old name may be a stranger's, so it must not stay on the server. If this
			// fails, the workflow is already queued there and still takes the name off.
			await tellServer(this.env, "disallow", [old]).catch((e) => console.log("taking a changed name off:", String(e)));
		}
		return json({ name: right, answer: made.answer, key: await this.own(right, made.asked) });
	}

	/** Everything behind the owner's own password. */
	private async owner(what: string, body: string, request: Request, who: string): Promise<Response> {
		const secret = this.env.OWNER_PASSWORD;
		if (what === "open") {
			const { ok, blocked } = await gate(this.env).attempt(who, await same(this.env, body.trim(), secret));
			if (!ok) return json({ error: blocked ? "blocked" : "wrong" }, blocked ? 429 : 403);
			const age = 30 * 86_400;
			const until = Math.floor(Date.now() / 1000) + age;
			const response = json({ ok: true });
			response.headers.set("set-cookie", `owner=${until}.${hex(await sign(this.env, `owner ${until}`, secret))}; Path=/requests; Max-Age=${age}; HttpOnly; Secure; SameSite=Strict`);
			return response;
		}
		const cookie = /(?:^|; )owner=([^;]*)/.exec(request.headers.get("cookie") ?? "")?.[1] ?? "";
		if (!(await this.valid(cookie, "owner", secret))) return json({ error: "closed" }, 401);
		if (what === "decide") {
			const { name = "", answer } = parse(body);
			if (answer !== "approved" && answer !== "declined" && answer !== "deleted") return json({ error: "answer" }, 400);
			const before = NAME.test(name) ? await gate(this.env).person(name) : null;
			if (!before) return json({ error: "nobody" }, 404);
			try {
				// The server first, so the list never says more than what is true there.
				if (answer === "approved") await tellServer(this.env, "allow", [name]);
				else if (before.answer === "approved") await tellServer(this.env, "disallow", [name]);
			} catch {
				return json({ error: "server" }, 502);
			}
			if (!(await gate(this.env).decide(name, answer)) && answer === "approved") {
				await tellServer(this.env, "disallow", [name]).catch((e) => console.log("taking a changed name off:", String(e)));
				return json({ error: "changed" }, 409);
			}
		}
		return json({ people: await gate(this.env).people() });
	}

	/** For the updater in the game. Its key only opens these two addresses; what it fetches is checked against a signature there. */
	private async update(request: Request, sha256: string | null): Promise<Response> {
		const who = address(request);
		if (!(await this.env.UPDATES.limit({ key: who })).success) return plain("Too many requests", 429, { "retry-after": "60" });
		const given = /^Bearer ([0-9a-f]{64})$/.exec(request.headers.get("authorization") ?? "")?.[1] ?? "";
		if (!given || !(await gate(this.env).opens(hex(await crypto.subtle.digest("SHA-256", text.encode(given)))))) return plain("Not allowed", 403);
		if (!sha256) return json((await gate(this.env).head()) ?? {});
		const size = await gate(this.env).part(sha256);
		if (size === null) return plain("Not found", 404);
		const part = wanted(request, { size, etag: `"${sha256}"` });
		if (!part) return plain("No such part of the file", 416, { "content-range": `bytes */${size}` });
		const length = part.end - part.start + 1;
		if (!(await gate(this.env).spend(who, null, length)).ok) return plain("Today's download limit is reached", 429);
		const object = await this.env.PACKS.get(`files/${sha256}`, { range: { offset: part.start, length } });
		if (!object) return plain("The file is missing", 500);
		const headers = new Headers({ ...PRIVATE, "content-type": "application/octet-stream", "content-length": String(length), "accept-ranges": "bytes" });
		if (part.partial) headers.set("content-range", `bytes ${part.start}-${part.end}/${size}`);
		return new Response(object.body.pipeThrough(new FixedLengthStream(length)), { status: part.partial ? 206 : 200, headers });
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
	| { op: "allow" }
	| { op: "withdraw" }
	| { op: "drop-old-update-keys" }
	| { op: "publish"; upload: string; pieces: number; version: string; world: string; file: string; size: number; sha256: string; update?: Update };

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
					return { version: order.version, world: order.world, file: order.file, key, size: made.size, sha256: order.sha256, etag: made.httpEtag, published: new Date().toISOString(), update: order.update };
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
			await step.do("check the files for updates", async () => {
				for (const [sha256, size] of Object.entries(order.update?.files ?? {})) {
					if ((await bucket.head(`files/${sha256}`))?.size !== size) throw new Error(`files/${sha256} is missing or has the wrong size`);
				}
			});
			await step.do("make current", async () => {
				const keep = (await gate(this.env).publish(pack)).flatMap((p) => [p.key, ...Object.keys(p.update?.files ?? {}).map((f) => `files/${f}`)]);
				await this.clear(keep);
			});
		}
		if (order.op === "publish" || order.op === "allow") {
			// A new world starts with an empty allowlist.
			await step.do("allow approved players", { retries: { limit: 3, delay: "5 seconds" }, timeout: "2 minutes" }, async () => {
				const names = (await gate(this.env).people()).filter((p) => p.answer === "approved").map((p) => p.name);
				if (names.length) await tellServer(this.env, "allow", names);
			});
		}
		if (order.op === "drop-old-update-keys") {
			await step.do("drop old update keys", async () => gate(this.env).dropOldKeys());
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
