#!/usr/bin/env -S uv run --script
# /// script
# requires-python = ">=3.11"
# ///
"""Deploy and run container jobs on Cloudflare.

    uv run job.py check                      is the API key working?
    uv run job.py deploy                     build the images and deploy the Worker
    uv run job.py run [--param k=v ...]      start a job, wait, print its result
    uv run job.py get JOB_ID                 look at a job again

In a cloud thread the key is never visible here: the environment's network adds
the Authorization header to requests for api.cloudflare.com. Elsewhere, set
CLOUDFLARE_API_TOKEN. Several accounts on one key: set CLOUDFLARE_ACCOUNT_ID.
"""
import argparse, json, os, subprocess, sys, time, urllib.error, urllib.request, uuid
from pathlib import Path

API = "https://api.cloudflare.com/client/v4"
HERE = Path(__file__).resolve().parent
# Wrangler refuses to start without a token, so it gets a stand-in, which the
# environment's network replaces with the real one.
TOKEN = os.environ.get("CLOUDFLARE_API_TOKEN") or "cfut_placeholder"
ENDED = {"complete", "errored", "terminated"}


def api(path: str, body: dict | None = None):
    req = urllib.request.Request(API + path, data=json.dumps(body).encode() if body is not None else None,
                                 headers={"Authorization": f"Bearer {TOKEN}", "Content-Type": "application/json"})
    try:
        for wait in (5, 20, 60, 120, 0):
            try:
                with urllib.request.urlopen(req, timeout=60) as r:
                    return json.load(r)["result"]
            except urllib.error.HTTPError as e:
                # Every thread shares one key, and Cloudflare limits calls per key.
                if e.code != 429 or not wait:
                    raise
                time.sleep(wait)
    except urllib.error.HTTPError as e:
        raise SystemExit(f"Cloudflare answered {e.code} for {path.split('?')[0]}: {e.read().decode(errors='replace')[:500]}")


def account() -> str:
    if a := os.environ.get("CLOUDFLARE_ACCOUNT_ID"):
        return a
    found = api("/accounts")
    if len(found) != 1:
        raise SystemExit(f"The key reaches {len(found)} accounts; set CLOUDFLARE_ACCOUNT_ID")
    return found[0]["id"]


def show(acct: str, job: str, wait: bool) -> int:
    path = f"/accounts/{acct}/workflows/elysium-job/instances/{job}"
    while True:
        r = api(path)
        if r["status"] in ENDED or not wait:
            break
        print(f"{time.strftime('%H:%M:%S')} {r['status']}", file=sys.stderr, flush=True)
        time.sleep(20)
    out = r.get("output")
    if isinstance(out, str):
        out = json.loads(out)
    if not out:
        print(json.dumps({"status": r["status"], "error": r.get("error")}, indent=2))
        return 1 if r["status"] in ENDED else 0
    print(out.pop("log", ""), file=sys.stderr)
    if out.get("result"):
        out["result"] = json.loads(out["result"])
    print(json.dumps(out, indent=2))
    return 0 if out.get("exitCode") == 0 else 1


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = ap.add_subparsers(dest="do", required=True)
    sub.add_parser("check")
    sub.add_parser("deploy")
    run = sub.add_parser("run")
    run.add_argument("--param", action="append", default=[], metavar="K=V", help="a field of Params in src/index.ts; V is JSON or text")
    run.add_argument("--no-wait", action="store_true")
    sub.add_parser("get").add_argument("job")
    a = ap.parse_args()

    acct = account()
    if a.do == "check":
        scripts = api(f"/accounts/{acct}/workers/scripts")
        print(f"Key works. Workers in the account: {len(scripts)}")
        return 0
    if a.do == "deploy":
        env = {**os.environ, "CLOUDFLARE_API_TOKEN": TOKEN, "CLOUDFLARE_ACCOUNT_ID": acct, "WRANGLER_SEND_METRICS": "false"}
        return subprocess.run(["npx", "wrangler", "deploy"], cwd=HERE, env=env).returncode
    if a.do == "get":
        return show(acct, a.job, wait=False)

    params = {}
    for p in a.param:
        k, _, v = p.partition("=")
        try:
            params[k] = json.loads(v)
        except json.JSONDecodeError:
            params[k] = v
    job = f"job-{uuid.uuid4().hex[:12]}"
    api(f"/accounts/{acct}/workflows/elysium-job/instances", {"instance_id": job, "params": params})
    print(f"started {job}", file=sys.stderr)
    return 0 if a.no_wait else show(acct, job, wait=True)


if __name__ == "__main__":
    sys.exit(main())
