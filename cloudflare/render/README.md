# Render service

Send a job, get screenshots of the pack back. Every job runs in its own fresh
Cloudflare container, so jobs cannot affect each other.

```
render.py -> R2 -> Workflow (queue) -> one container per job -> R2 -> render.py
```

## Take a picture

No setup is needed in a cloud thread. No Docker, no deploy.

```bash
R=cloudflare/render/render.py   # threads can also use /mnt/project-files/render-service/render.py
cat > job.json <<'E'
{"shader": true,
 "shots": [{"name": "eye", "x": -654541, "z": -260495, "dy": 1, "pitch": 4, "pick": 48, "open": true}]}
E
python3 $R run job.json --out shots
```

Look at `shots/contact.jpg`, then `shots/screenshots/*.png`. If a job fails,
`result.json` says why, with `server.log` and `client.log` beside it. Run long
jobs with `--no-wait` and fetch them later with `render.py get JOB_ID`.

## Job fields

| field | meaning | default |
|---|---|---|
| `shots` | list of cameras, see below | |
| `survey` | `{"x":, "z":, "radius": 96}`: 4 aerials, top-down, 4 eye-level views | |
| `pack` | name of a published base pack (`render.py packs`) | `standard` |
| `files` | `{"mods/x.jar": "path/to/x.jar", ...}` added to or replacing the pack's files. Destinations start with `mods/`, `config/`, `datapacks/`, `shaderpacks/` or `resourcepacks/`; a source can be a folder; sources are relative to the job file | |
| `remove` | mods to drop, by part of the file name | |
| `seed`, `level_type` | the world | `elysium`, the pack's atlas |
| `shader` | `true` for the pack's Illuminate, or the name of a zip in `shaderpacks/` | off |
| `shader_options` | `{"OPTION": "value"}` for the shader | |
| `dh` | Distant Horizons on (see Limits: no far terrain yet) | off |
| `commands` | server commands run when the world opens, e.g. a season | |
| `time` | time of day in ticks. Matcha's days are three times longer than vanilla's, so 17000 is late morning | 17000 |
| `size` | picture size | `1280x720` |
| `max_minutes` | the job is stopped here (at most 60) | 18, or 22 with shader or DH (a typical job takes 7 minutes) |
| `fresh_world` | generate terrain again even if a saved world matches | false |
| `label` | your place in the queue, first to last: `server-check`, `landforms`, `speed`, `gaps`, `variation`, `ships`, `gunbot`, then anything else | |

Shot fields: `name`, `x`, `z`, then `y` (absolute) or `dy` (above the ground);
`yaw` and `pitch` (yaw 180 is north, pitch 90 is straight down) or `look`
`[x, y, z]` with optional `look_dy`; `fov`. `pick: 48` searches that many blocks
around x,z for an open viewpoint, `open: true` prefers long views.

## Saved worlds

Most of a job is generating terrain. After a job, its world is kept for a week
under a hash of everything that shapes it (pack, seed, `level_type`, `remove`,
and the `files` under `mods/`, `config/`, `datapacks/`). A later job with the
same hash starts from those chunks, so changing only cameras, shader, time or
commands is much faster. Any change to a mod jar generates a new world.

## Keep jobs cheap

- Put many shots in one job. Every job pays about 2.5 minutes to start.
- Leave `dh` off.
- Set `max_minutes` close to what the job needs: it is reserved while the job runs.
- Don't terminate a running job. It keeps its slot and is charged the full
  `max_minutes`.
- Change only cameras, shader, time or commands where you can, so the saved world
  is reused.

## Limits

- 8 jobs run at once; more wait in a queue.
- 12000 core-minutes per UTC day (`wrangler.jsonc`), about $18 at most.
  2026-12-25 only: 24000. A job
  reserves 8 x `max_minutes` while it runs and pays for the minutes it used. A
  refused job is not queued: submit it again after 00:00 UTC.
- There is no GPU. Shaders run on the CPU.
- Distant Horizons does not give a far horizon here. With Sodium and Iris (so
  with any shader) it asks for no terrain at all. Without them it asks, but CPU
  generation had not reached the picture after 10 minutes. Leave `dh` off.
- Results are deleted after 14 days. They are private: the pack holds files that
  must not be published.

## Base packs

`python3 render.py pack NAME FILE.mrpack` publishes a pack (at most 300 MB) that
jobs can name. `standard` is the play pack most work is tested against; replace
it when a new one is built. No deploy is needed.

## Changing the service

Only needed for changes in this folder. A deploy can restart running containers,
so check that no jobs are running.

```bash
bash /mnt/project-files/render-loop/mc-cache/setup.sh      # game files for the image
(dockerd > /tmp/dockerd.log 2>&1 &)
python3 render.py deploy --prefetch PACK.mrpack            # bakes that pack's mods into the image
```

The image holds Mojang's game files: never push it to a public registry.

To run the image without Cloudflare, put `in/test/job.json` and
`packs/standard.mrpack` in a folder and run
`docker run -e STORE_DIR=/store -e JOB_ID=test -v FOLDER:/store elysium-render python3 /render/runner.py`.
