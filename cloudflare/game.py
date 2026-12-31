#!/usr/bin/env -S uv run --script
# /// script
# requires-python = ">=3.11"
# ///
"""Deploy and control the game server on Cloudflare.

    uv run game.py deploy                 build the image and deploy the Worker
    uv run game.py status                 asleep or awake, hours used, last save
    uv run game.py allow NAME...          let players in (disallow NAME... removes)
    uv run game.py wake | sleep           start it, or save and stop it
    uv run game.py console COMMAND        type at the server's console
    uv run game.py console stay-awake 120 do not sleep for 120 minutes
    uv run game.py console threads        what the server is busy with, when it does not answer
    uv run game.py log [LINES [PATTERN]]  the server's own log since it started; with a pattern, only lines that match
    uv run game.py crashes [KEY]          reports of past crashes, newest first, or one of them
    uv run game.py probe [NAME]           what a player sees in the list, or on joining
    uv run game.py where                  which data centre it runs in
    uv run game.py place NAME REGION      create a world name and show where it landed
    uv run game.py saves                  every save, newest first
    uv run game.py keep KEY               never thin out this save
    uv run game.py rollback KEY           use an older save at the next start
    uv run game.py adopt KEY BASE [WHY]   use a save made with put_save.py, if BASE is still the newest

Uses the same key as job.py.
"""
import json, os, re, subprocess, sys, time, uuid

from job import ENDED, HERE, TOKEN, account, api

OPS = {"status", "allow", "disallow", "wake", "sleep", "console", "log", "probe", "saves", "rollback", "where", "place", "crashes", "keep", "adopt"}


def call(acct: str, op: str, args: list[str]):
    path = f"/accounts/{acct}/workflows/elysium-game-admin/instances"
    run = f"{op}-{uuid.uuid4().hex[:12]}"
    api(path, {"instance_id": run, "params": {"op": op, "args": args}})
    while (r := api(f"{path}/{run}"))["status"] not in ENDED:
        time.sleep(1.5)
    if r["status"] != "complete":
        raise SystemExit(f"{op} failed: {json.dumps(r.get('error'))}")
    out = r["output"]
    return json.loads(out) if isinstance(out, str) else out


def main() -> int:
    op, args = (sys.argv[1] if len(sys.argv) > 1 else "help"), sys.argv[2:]
    if op not in OPS | {"deploy"}:
        print(__doc__)
        return 2
    acct = account()
    if op == "deploy":
        env = {**os.environ, "CLOUDFLARE_API_TOKEN": TOKEN, "CLOUDFLARE_ACCOUNT_ID": acct, "WRANGLER_SEND_METRICS": "false"}
        build = time.strftime("%Y%m%dT%H%M%S", time.gmtime())
        # Without "immediate" the world's object may keep its old code for 5 minutes, and the questions below keep it busy.
        code = subprocess.run(["npx", "wrangler", "deploy", "--var", f"BUILD:{build}", "--durable-objects-code-update-mode", "immediate"], cwd=HERE / "game", env=env).returncode
        world = re.search(r'"WORLD_NAME": "([^"]+)"', (HERE / "game" / "wrangler.jsonc").read_text())[1]
        # Until the new version answers, a command could still reach the old one. It would wake the old world, or the old mods.
        until = time.time() + 600
        while code == 0:
            now = call(acct, "status", [])
            if now.get("world") == world and now.get("build") == build:
                break
            if time.time() > until:
                raise SystemExit("deployed, but the old version still answers: do not wake it yet")
            time.sleep(5)
        if code == 0:
            # A new world has an empty allowlist. This also works before the pack is published.
            subprocess.run([sys.executable, HERE / "publish.py", "allow"], check=False)
        return code
    out = call(acct, op, args)
    print(out if isinstance(out, str) else json.dumps(out, indent=2))
    return 0


if __name__ == "__main__":
    sys.exit(main())
