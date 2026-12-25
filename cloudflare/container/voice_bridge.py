"""Carries Simple Voice Chat's UDP over TCP for the last hop into the container.

A Cloudflare Worker can receive UDP, but can reach its container only by TCP
(game/src/voice.ts). Each player's UDP flow arrives here as one TCP connection
with every datagram behind a two-byte length, and gets its own local UDP socket,
so the voice server sees one address per player, as it would without the bridge.
"""
import socket, struct, threading

LISTEN = 24455  # must match BRIDGE_PORT in game/src/voice.ts
VOICE = ("127.0.0.1", 24454)  # Simple Voice Chat's default port


def serve(listen: tuple[str, int] = ("0.0.0.0", LISTEN), voice: tuple[str, int] = VOICE) -> socket.socket:
    """Listen in the background. Returns the listening socket."""
    server = socket.create_server(listen)

    def accept() -> None:
        while True:
            try:
                conn, _ = server.accept()
            except OSError:
                return  # closed
            threading.Thread(target=flow, args=(conn, voice), daemon=True).start()

    threading.Thread(target=accept, daemon=True).start()
    return server


def flow(conn: socket.socket, voice: tuple[str, int]) -> None:
    """One player, until the Worker closes the connection."""
    closed = threading.Event()
    with conn, socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as udp:
        conn.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)  # voice cannot wait to be batched
        udp.connect(voice)
        udp.settimeout(1)  # so the thread notices that the flow has ended

        def answers() -> None:
            while not closed.is_set():
                try:
                    packet = udp.recv(65535)
                    conn.sendall(struct.pack(">H", len(packet)) + packet)
                except (TimeoutError, ConnectionRefusedError):
                    pass  # quiet, or the voice server is not up yet
                except OSError:
                    return

        back = threading.Thread(target=answers, daemon=True)
        back.start()
        try:
            with conn.makefile("rb") as stream:
                while len(head := stream.read(2)) == 2:
                    size = struct.unpack(">H", head)[0]
                    packet = stream.read(size)
                    if len(packet) < size:
                        break
                    try:
                        udp.send(packet)
                    except ConnectionRefusedError:
                        pass  # a lost packet, as on any UDP path
        except OSError:
            pass
        finally:
            closed.set()
            back.join()


if __name__ == "__main__":
    serve()
    threading.Event().wait()
