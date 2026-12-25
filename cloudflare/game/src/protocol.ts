/**
 * The few Minecraft packets needed to answer for a sleeping server.
 *
 * Every packet is: length (varint), packet id (varint), body. A varint stores 7
 * bits per byte, lowest first; the top bit says "another byte follows".
 */
const MAX_PACKET = 4096;
const text = { encode: new TextEncoder(), decode: new TextDecoder() };

export type Hello = {
	/** What the client wants: the server-list entry, or to join. */
	wants: "status" | "login";
	/** The name it claims. Not verified: Mojang's check happens in the real server. */
	name?: string;
	/** The client's protocol version, echoed so the server list shows no mismatch. */
	protocol: number;
};

function varint(value: number): number[] {
	const out: number[] = [];
	do {
		const rest = value >>> 7;
		out.push((value & 0x7f) | (rest ? 0x80 : 0));
		value = rest;
	} while (value);
	return out;
}

function packet(id: number, body: Uint8Array): Uint8Array {
	const inner = [...varint(id), ...body];
	return Uint8Array.from([...varint(inner.length), ...inner]);
}

function string(value: string): Uint8Array {
	const bytes = text.encode.encode(value);
	return Uint8Array.from([...varint(bytes.length), ...bytes]);
}

/** Reads fields in order. Throws RangeError when the bytes run out. */
class Fields {
	at = 0;
	constructor(readonly bytes: Uint8Array) {}
	varint(): number {
		let value = 0;
		for (let i = 0; i < 5; i++) {
			const b = this.take(1)[0]!;
			value |= (b & 0x7f) << (7 * i);
			if (!(b & 0x80)) return value;
		}
		throw new Error("varint is too long");
	}
	take(n: number): Uint8Array {
		if (n < 0 || this.at + n > this.bytes.length) throw new RangeError("ran out of bytes");
		return this.bytes.subarray(this.at, (this.at += n));
	}
	string(): string {
		return text.decode.decode(this.take(this.varint()));
	}
}

/**
 * Reads whole packets and keeps every byte it has seen, because TCP splits data
 * wherever it likes and the real server must later receive the same bytes.
 */
export class PacketReader {
	seen = new Uint8Array();
	private at = 0;
	constructor(private readonly source: ReadableStreamDefaultReader<Uint8Array>) {}

	async next(): Promise<{ id: number; body: Fields; raw: Uint8Array }> {
		for (;;) {
			try {
				const f = new Fields(this.seen.subarray(this.at));
				const length = f.varint();
				if (length > MAX_PACKET) throw new Error("packet is too long");
				const body = new Fields(f.take(length));
				const raw = this.seen.subarray(this.at, this.at + f.at);
				this.at += f.at;
				return { id: body.varint(), body, raw };
			} catch (e) {
				if (!(e instanceof RangeError)) throw e;
			}
			const { done, value } = await this.source.read();
			if (done) throw new Error("the client left");
			const joined = new Uint8Array(this.seen.length + value.length);
			joined.set(this.seen);
			joined.set(value, this.seen.length);
			this.seen = joined;
		}
	}

	async hello(): Promise<Hello> {
		const { id, body } = await this.next();
		if (id !== 0) throw new Error("not a Minecraft handshake");
		const protocol = body.varint();
		body.string(); // the address the player typed
		body.take(2); // the port
		const intent = body.varint();
		if (intent === 1) return { wants: "status", protocol };
		if (intent !== 2 && intent !== 3) throw new Error("not a Minecraft handshake");
		const login = await this.next();
		return { wants: "login", protocol, name: login.body.string() };
	}
}

export function statusReply(message: string, protocol: number): Uint8Array {
	return packet(
		0,
		string(
			JSON.stringify({
				version: { name: "Elysium", protocol },
				players: { max: 0, online: 0 },
				description: { text: message },
			}),
		),
	);
}

export const kick = (message: string) => packet(0, string(JSON.stringify({ text: message })));

/** The client's half of a server-list check, used by the probe. */
export function askStatus(): Uint8Array {
	const handshake = packet(0, Uint8Array.from([...varint(0), ...string("probe"), 0, 0, ...varint(1)]));
	return Uint8Array.from([...handshake, ...packet(0, new Uint8Array())]);
}

/** The client's half of a join, up to the point where the server asks for proof. */
export function askLogin(name: string, protocol: number): Uint8Array {
	const handshake = packet(0, Uint8Array.from([...varint(protocol), ...string("probe"), 0, 0, ...varint(2)]));
	return Uint8Array.from([...handshake, ...packet(0, Uint8Array.from([...string(name), ...new Uint8Array(16)]))]);
}
