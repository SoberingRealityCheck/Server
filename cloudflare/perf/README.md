# Where does generation time go, and can a fast player outrun it?

A separate Worker, `elysium-perf`, so that tests never touch the game server or
the job runner. Two images:

| image | script | answers |
|---|---|---|
| `bench` | `container/perf.py` | chunks per second per variant, CPU by thread, stage by thread dump, and whether two variants build the same blocks (`COMPARE=1`) |
| `flight` | `container/flight.py` | how many chunks stay loaded ahead of a real client flying at a set speed (`FRESH=1` for new land) |

Run variants side by side in one job: Cloudflare hosts differ by up to 2x.

## Run

```bash
uv run container/assemble.py --pack PACK.mrpack --server-bundle SERVER.jar
python3 perf/prepare.py PACK.mrpack
python3 -c 'import sys; sys.path.insert(0, "render"); import render; render.build_base()'  # flight image only
npx wrangler deploy -c perf/wrangler.jsonc
```

Start a job through the `elysium-perf-job` workflow with parameters like:

```json
{"image": "flight", "vcpu": 8, "memoryMib": 24576, "diskMb": 30000, "maxMinutes": 30,
 "env": {"X0": "-682844", "Z0": "-289978",
         "VARIANTS": "[{\"name\": \"base\"}, {\"name\": \"c2me\", \"mods\": [\"c2me.jar\"]}]"}}
```

To compare a mod change on one machine, put each jar in `container/build/extra/`
under the file name the pack already uses, and list it in that variant's `mods`
(it overwrites the pack's copy). Set `FRESH=1` for new land. Also:

- `SETTLE=300` hovers first so the road planner can finish something.
- `SOAK=45` flies new land for that long, then restarts and re-reads the world.
- Every flight ends with `container/roadcheck.py`: were planned roads built.

The image holds Mojang's game files, so it must not be published.
