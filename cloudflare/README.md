# Cloudflare jobs

Runs one-off jobs in Cloudflare Containers. The first job is a speed test: can a
container run this pack's server fast enough? The hosting design it belongs to is
in the project's "Elysium on Cloudflare" document.

```
job.py -> Cloudflare API -> Workflow -> Durable Object -> Container
```

`src/index.ts` explains why each layer is there. There is no public URL.

## Set up once

1. Workers Paid plan. No domain needed.
2. An API token with **Workers Scripts: Edit**, **Containers: Edit** and
   **Account Settings: Read**, limited to one account, with an expiry. It can
   change every Worker in that account, so an account of its own is safest.
3. Cloud threads: save it in the cloud environment as a network secret for
   `api.cloudflare.com`, header `Authorization`, value `Bearer <token>`. On your
   own machine: `export CLOUDFLARE_API_TOKEN=...`.

This repo is public. Tokens, account ids and hostnames never go in it.

## Use

```bash
npm install
uv run container/assemble.py --pack PLAY_PACK.mrpack --server-bundle SERVER.jar
uv run job.py check
uv run job.py deploy
uv run job.py run
uv run job.py run --param vcpu=8 --param 'env={"RADIUS":"512"}'
```

Deploying needs Docker, which builds the image. `PLAY_PACK.mrpack` comes from
`minecraft/tools/play_pack.py`; the server jar is Mojang's.

The same image runs without Cloudflare, to compare machines:

```bash
docker build -t elysium-bench container
docker run --rm elysium-bench sh -c 'python3 /job/run_job.py --once; cat /job/log.txt'
```

## Spending

Cloudflare's spending limits cover Workers and Durable Objects, not Containers,
so the guards are in the code:

- Each job is destroyed after `maxMinutes` (default 45, at most 180), even if the
  Workflow has died.
- All jobs together get `DAILY_CORE_MINUTES` per UTC day (`wrangler.jsonc`). Each
  job reserves its worst case first and is refused if that does not fit.

Anyone with the token can deploy different code, so these stop accidents, not a
stolen key. Set a budget alert in the dashboard as well.

## Adding a job

Add an image under `containers[].images` in `wrangler.jsonc`, ending in
`CMD ["python3", "/job/run_job.py"]`, and start it with `--param image=NAME`. Write
the answer to `/job/result.json` (under 1 MiB). Files larger than that need R2,
which is not set up yet.
