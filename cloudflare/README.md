# Cloudflare

Several Workers live here:

- **`elysium-game`** (`game/`, `game.py`): the game server players join.
- **`elysium-jobs`** (`src/`, `job.py`, `bake.py`): one-off jobs, such as atlas and city
  bakes and the speed test.
- **`elysium-pack`** (`pack/`, `publish.py`): the page where friends download the
  client pack with a password.

All use the key described under "Set up once".

## Game server

```
player -> Spectrum -> Worker -> Durable Object -> Container -> R2
```

`game/src/index.ts` explains the layers, `container/supervisor.py` the saves.

```bash
uv run container/assemble.py --pack PLAY_PACK.mrpack --server-bundle SERVER.jar
uv run game.py deploy
uv run game.py allow PLAYER_NAME
uv run game.py            # lists every command
```

- **Sleep and wake.** It saves and stops after 10 empty minutes. A join by a name
  on the allowlist wakes it; others are turned away without starting anything.
- **Generating chunks ahead.** An operator types `/function pregen:here` (512
  blocks around them), `/function pregen:radius {r:1000}` or
  `/function pregen:stop`. The server stays awake until the run ends.
- **Saves.** Every 5 minutes and on every stop, to the R2 bucket
  `elysium-game-saves`. All saves of the last 24 hours are kept, then one a day for
  30 days. `game.py saves` lists them and `game.py rollback KEY` goes back to one. A save changed by hand goes in
  with `put_save.py BASE DIR --send` and `game.py adopt KEY BASE`, which refuses if anybody has played since BASE; both saves are kept for good.
  After a crash the last finished save is used.
- **Worlds.** `WORLD_NAME` in `game/wrangler.jsonc` picks the live world. A new
  name starts an empty one with its own saves and allowlist.
- **Location.** Cloudflare fixes a world's data centre when its name is first used,
  and takes a region only as a hint. `game.py place NAME wnam` creates a name and
  shows where it landed; repeat with new names until one lands close to the
  players, then deploy with that name. `game.py where` shows the live one.
- **Not saved:** datapacks, which come with the image. The Distant Horizons database
  is saved only on a clean stop, because a copy of it in use may be broken. After a
  crash the server has the copy from the stop before.
- **Updates.** A deploy does not stop a running server, but it can disconnect
  players. A new image is used from the next start. `game.py deploy` asks for the new
  code at once: by default Cloudflare lets a busy object keep its old code for up to
  5 minutes.
- **Spending.** It will not wake after `MAX_HOURS_PER_MONTH`
  (`game/wrangler.jsonc`).
- **Public address.** A Spectrum application on a Pro zone: type Workers, TCP, port
  25565, origin `elysium-game`. An old `_minecraft._tcp` SRV record for the same
  name must go, because the client follows it first.
- **Voice chat** (Simple Voice Chat) is UDP. It needs a second Spectrum application on
  the *same* hostname: type Workers, UDP, port 24454, origin `elysium-game`. The mod
  needs no settings, because clients send voice to the address they joined. Spectrum
  gives each player's datagrams to the Worker, which carries them over TCP to
  `container/voice_bridge.py`, which puts them back into UDP (`game/src/voice.ts`).
  Voice never wakes a sleeping server. Worker UDP is in public beta.

## Pack download page

```
browser -> Worker -> Gate (Durable Object: counts and limits) -> private R2 bucket
```

```bash
uv run game.py deploy                                       # the server first
uv run publish.py pack CLIENT.mrpack --version WORLD_NAME   # then the pack that matches it
uv run publish.py status
```

- **Matches the server.** `pack` refuses unless the live world is the one named by
  `--version`. It checks the stored file's hash before friends see it.
- **Private.** The file has no address of its own. The right password gives a signed
  link that starts or resumes a download for 2 hours. The pack before stays, so running
  downloads can finish; older ones are deleted.
- **Updates.** A pack made by `release.py` and signed by Clay also puts its files in the bucket one by one, only
  the new ones each time. Installed packs read them from `/update/head` and `/update/file/SHA256`
  with a key that is in every pack and opens nothing else. After a change of that key the one before
  works for 90 more days. See `../minecraft/elysium-update`.
- **Limits**, in `pack/wrangler.jsonc`: 10 wrong passwords an hour for one address, 5
  packs a day for one address, 25 packs a day for everyone together. Bytes are taken off
  the limit before they are sent, so broken-off downloads count in full.
- **Cost.** R2 doesn't charge for download traffic. At the daily limit a month is under
  a million R2 reads, $0.36 at most. Requests that are refused still run the Worker, at
  $0.30 a million after the 10 million a month that are included.
- **Requests to join.** After the password, friends can ask to join with their Minecraft
  name and real name. `/requests` lists them behind the owner's own password, for Approve
  and Decline. Approve adds the name to the live world's allowlist without waking the
  server. A new world gets all approved names again from `game.py deploy` and
  `publish.py pack`, or by hand from `publish.py allow`. Real names are only in the
  Durable Object and on that page. The browser that sent a request holds a key to correct
  it. A changed Minecraft name waits for approval again, and the old one comes off the
  allowlist.
- **Password.** `publish.py password` sets it and ends every link already given out.
  Friends who had it need the new one. `owner-password` does the same for
  `/requests`. Neither is ever in this repo.
- **Address.** `publish.py address NAME`. A Worker's web address can't share a hostname
  with Spectrum applications, so it can't be the name the game server is on.

## Atlas and city bakes

```bash
python3 bake.py atlas window-na2-all --out DIR       # DIR/atlas: terrain, water, regions, detail
python3 bake.py city "Austin" "Chicago" --out DIR    # one machine each, at the same time
python3 compare_atlas.py ATLAS_A ATLAS_B             # needs numpy; are two atlases the same?
```

- It sends `minecraft/elysium-atlas/bake` and `variants` as they are on disk, so a
  change needs no commit and no deploy. Another checkout: `--code PATH`.
- **Only what changed is baked.** Each terrain level, the water and the regions are
  stored on R2 under a hash of everything they are made from, and any thread's bake
  reuses them (`bake/pieces.py`; the table is in the elysium-atlas README). The end
  of a bake lists what it had to bake. `--fresh` bakes everything and stores nothing.
  Pieces expire after 30 days.
- An atlas bake does not include its cities. Copy a city's `atlas/city` folder into
  the atlas, as with a bake by hand.
- Results stay on R2 for a week: `bake.py fetch JOB_ID --out DIR`.
- An atlas reserves 360 core-minutes of the daily limit when it starts, a city 160.
  When it ends, only the time it ran still counts.
- After changing `container/bake_job.py`, `requirements-bake.txt` or the input data:
  `python3 bake.py data`, then `job.py deploy` (it also needs the speed test's
  files, see "Use" below).

## Jobs

Runs one-off jobs in Cloudflare Containers. The first job is a speed test: can a
container run this pack's server fast enough? The hosting design it belongs to is
in the project's "Elysium on Cloudflare" document.

```
job.py -> Cloudflare API -> Workflow -> Durable Object -> Container
```

`src/index.ts` explains why each layer is there. There is no public URL.

## Set up once

1. Workers Paid plan. The game server also needs R2 and a Pro zone.
2. An API token with **Workers Scripts: Edit**, **Containers: Edit** and
   **Account Settings: Read** (and **Workers R2 Storage: Edit** for the game
   server), limited to one account, with an expiry. It can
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
the answer to `/job/result.json` (under 1 MiB). Jobs have no R2 access yet, so
larger files cannot come back.
