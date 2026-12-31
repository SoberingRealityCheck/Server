#!/usr/bin/env python3
"""The tile service on this machine, for cloud threads that cannot reach the public address: passes tiles and town files on from
R2 through Cloudflare's API and keeps them in a folder. Only for tests of the game; it answers to 127.0.0.1 alone.

usage: nearby.py FOLDER [--port 8095]
Then use {"url": "http://127.0.0.1:8095", "token": "any"} as config/earth_tiles.json. It asks at most twice a second, as all
threads share one limit on API calls, and has the service make tiles that nobody asked for before.
"""
import argparse, http.server, json, os, pathlib, threading, time, urllib.error

import earth

p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
p.add_argument("folder", type=pathlib.Path)
p.add_argument("--port", type=int, default=8095)
a = p.parse_args()
VERSION = os.environ.get("MAP_VERSION", "nearby")
locks, guard, turn = {}, threading.Lock(), [0.0]


def fetch(key: str) -> bytes | None:
    """An object of the bucket, or None if there is none."""
    kept = a.folder / key
    with guard:
        lock = locks.setdefault(key, threading.Lock())
    with lock:
        if kept.exists():
            return kept.read_bytes()
        for wait in (5, 20, 60, 0):
            with guard:
                turn[0] = at = max(time.time(), turn[0] + 0.5)
            time.sleep(max(0, at - time.time()))
            try:
                data = earth.send(earth.object_url(key), earth.TOKEN)
                break
            except urllib.error.HTTPError as e:
                if e.code == 404:
                    return None
                if not wait:
                    raise
            time.sleep(wait)
        kept.parent.mkdir(parents=True, exist_ok=True)
        part = kept.with_name(kept.name + ".part")
        part.write_bytes(data)
        part.rename(kept)
        return data


class Handler(http.server.BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, *_):
        pass

    def answer(self, code: int, data: bytes = b""):
        self.send_response(code)
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def do_GET(self):
        path = self.path.split("?")[0].lstrip("/")
        if ".." in path:
            return self.answer(400)
        if path == "v1/version":
            return self.answer(200, json.dumps({"version": VERSION}).encode())
        try:
            if path.startswith("v1/"):
                data = fetch("tiles/" + path)
                if data is None:
                    made = earth.admin("tile", path=path[3:])
                    if made["status"] != 200:
                        return self.answer(made["status"], str(made["message"]).encode())
                    data = fetch(made["key"])
            else:
                data = fetch(path)
        except (Exception, SystemExit) as failure:
            print(path, repr(failure)[:200], flush=True)
            return self.answer(503)
        if data is None:
            return self.answer(404)
        span = self.headers.get("Range")
        if not span:
            return self.answer(200, data)
        first, last = span.removeprefix("bytes=").split("-")
        self.answer(206, data[int(first):int(last) + 1])


http.server.ThreadingHTTPServer(("127.0.0.1", a.port), Handler).serve_forever()
