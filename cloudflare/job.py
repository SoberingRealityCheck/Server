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
FILES_BUCKET = "elysium-jobs-files"      # as in wrangler.jsonc
ENDED = {"complete", "errored", "terminated"}


def api(path: str, body: dict | None = None, method: str | None = None):
    req = urllib.request.Request(API + path, data=json.dumps(body).encode() if body is not None else None, method=method,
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


def make_bucket(acct: str) -> None:
    """Create the bucket for job files if it is missing, and let its objects expire."""
    buckets = f"/accounts/{acct}/r2/buckets"
    if FILES_BUCKET not in {b["name"] for b in api(f"{buckets}?name_contains={FILES_BUCKET}")["buckets"]}:
        api(buckets, {"name": FILES_BUCKET})
    keep = {"in/": 7, "out/": 7, "pieces/": 30}      # days
    api(f"{buckets}/{FILES_BUCKET}/lifecycle", {"rules": [
        {"id": f"expire {p}", "enabled": True, "conditions": {"prefix": p},
         "deleteObjectsTransition": {"condition": {"type": "Age", "maxAge": days * 86400}}} for p, days in keep.items()]}, "PUT")


def start(acct: str, params: dict) -> str:
    job = f"job-{uuid.uuid4().hex[:12]}"
    api(f"/accounts/{acct}/workflows/elysium-job/instances", {"instance_id": job, "params": params})
    return job


def look(acct: str, job: str) -> dict:
    """The job's status and, once it has ended, its output."""
    r = api(f"/accounts/{acct}/workflows/elysium-job/instances/{job}")
    out = r.get("output")
    if isinstance(out, str):
        out = json.loads(out)
    if out and isinstance(out.get("result"), str):
        out["result"] = json.loads(out["result"])
    return {"status": r["status"], "error": r.get("error"), **(out or {})}


def wait(acct: str, job: str, tell=lambda status: None) -> dict:
    while (r := look(acct, job))["status"] not in ENDED:
        tell(r["status"])
        time.sleep(20)
    return r


def show(r: dict) -> int:
    print(r.pop("log", ""), file=sys.stderr)
    print(json.dumps({k: v for k, v in r.items() if v is not None}, indent=2))
    return 0 if r["status"] not in ENDED or r.get("exitCode") == 0 else 1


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
        make_bucket(acct)
        env = {**os.environ, "CLOUDFLARE_API_TOKEN": TOKEN, "CLOUDFLARE_ACCOUNT_ID": acct, "WRANGLER_SEND_METRICS": "false"}
        return subprocess.run(["npx", "wrangler", "deploy"], cwd=HERE, env=env).returncode
    if a.do == "get":
        return show(look(acct, a.job))

    params = {}
    for p in a.param:
        k, _, v = p.partition("=")
        try:
            params[k] = json.loads(v)
        except json.JSONDecodeError:
            params[k] = v
    job = start(acct, params)
    print(f"started {job}", file=sys.stderr)
    if a.no_wait:
        return 0
    return show(wait(acct, job, lambda s: print(f"{time.strftime('%H:%M:%S')} {s}", file=sys.stderr, flush=True)))


if __name__ == "__main__":
    sys.exit(main())
