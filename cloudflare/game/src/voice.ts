/**
 * Voice chat (Simple Voice Chat) is UDP. Spectrum hands each player's UDP flow
 * to the Worker, which cannot send UDP on to the container. So the datagrams
 * cross that hop on a TCP stream, each behind a two-byte length, and
 * container/voice_bridge.py turns them back into UDP.
 *
 *   player -UDP-> Spectrum -> Worker -> World -TCP-> voice_bridge.py -UDP-> Simple Voice Chat
 */

export const BRIDGE_PORT = 24455;
/** Simple Voice Chat sends at most about 1 KB. Spectrum drops fragmented packets anyway. */
const MAX_PACKET = 2048;

/** Puts a player's stream of framed packets through to the bridge. */
export async function openBridge(server: Socket, packets: ReadableStream<Uint8Array>): Promise<ReadableStream<Uint8Array>> {
	await server.opened;
	void packets
		.pipeTo(server.writable)
		.catch(() => {})
		.finally(() => server.close().catch(() => {}));
	return server.readable;
}

/**
 * Serves one player's UDP flow. `open` returns the bridge's answers, or null if
 * there is no server to talk to. A voice packet never wakes the server.
 */
export async function voiceFlow(
	player: Socket,
	open: (packets: ReadableStream<Uint8Array>) => Promise<ReadableStream<Uint8Array> | null>,
): Promise<void> {
	// Its readable end is a byte stream, the only kind that can cross to another object.
	const up = new IdentityTransformStream();
	const down = await open(up.readable);
	if (!down) return; // the client keeps trying, and each try is a new flow
	const toServer = up.writable.getWriter();
	const toPlayer = player.writable.getWriter();
	const send = async () => {
		for await (const packet of player.readable as ReadableStream<Uint8Array>) {
			if (packet.byteLength > MAX_PACKET) continue;
			const framed = new Uint8Array(packet.byteLength + 2);
			new DataView(framed.buffer).setUint16(0, packet.byteLength);
			framed.set(packet, 2);
			await toServer.write(framed);
		}
	};
	const receive = async () => {
		for await (const packet of unframe(down)) await toPlayer.write(packet);
	};
	try {
		await Promise.race([send(), receive()]);
	} finally {
		await Promise.allSettled([toServer.close(), player.close()]);
	}
}

/** Splits the bridge's byte stream back into packets, however it was cut up on the way. */
export async function* unframe(stream: ReadableStream<Uint8Array>): AsyncGenerator<Uint8Array> {
	let held = new Uint8Array(0);
	for await (const bytes of stream) {
		const joined = new Uint8Array(held.length + bytes.length);
		joined.set(held);
		joined.set(bytes, held.length);
		let at = 0;
		while (joined.length - at >= 2) {
			const size = (joined[at]! << 8) | joined[at + 1]!;
			if (joined.length - at - 2 < size) break;
			yield joined.slice(at + 2, at + 2 + size);
			at += 2 + size;
		}
		held = joined.slice(at);
	}
}
