# Terrain tile service

Serves the 1:1 world's terrain tiles (`minecraft/elysium-tiles/FORMAT.md`). A tile is
made on its first request and kept on R2.

```
client -> Worker -> R2
                \-> Maker (Durable Object) -> Container (elysium-tiles http) -> R2
```

`src/index.ts` explains the layers. Every request needs `Authorization: Bearer TOKEN`.

| request | answer |
|---|---|
| `GET /v1/{level}/{tx}_{tz}.elt` | the tile, with `x-tile: hit` or `made`. 400 bad name, 404 outside the box, 429 daily limit, 502 with the reason if it could not be made |
| `GET /v1/version` | `{"version":N}`. N goes up when all tiles are purged: a client that saved tiles under another number drops them |
| `GET /data/PATH` | one of our own files; `Range` works. 404 if absent |
| `PUT /data/PATH`, `PUT /v1/...` | upload (write token). At most 100 MB; `earth.py` sends larger files through Cloudflare's API |
| `POST /purge?prefix=tiles/v1/0/` | delete by prefix (write token). A tile being made at that moment can still land afterwards |
| `GET /stats` | counts since the first deploy, and the containers |

## Use

```bash
(dockerd > /tmp/dockerd.log 2>&1 &)      # cloud threads, before a deploy
python3 earth.py deploy                  # builds minecraft/elysium-tiles as it is on disk
python3 earth.py test                    # every route, live; makes 51 ocean tiles and deletes them
python3 earth.py purge tiles/v1/         # after a change that alters tiles
python3 earth.py                         # lists every command
```

- The tokens and the address are in a private folder outside the repo (`EARTH_PRIVATE`
  in `earth.py`). The first deploy makes the tokens.
- Cloud threads cannot reach the public address. `earth.py` notices and goes through
  Cloudflare's API instead, where uploads run at about 2.5 files a second.
- A deploy stops the containers, so tiles being made at that moment fail with 502 or 503.

## The tile program

The image runs `elysium-tiles http --port 8080 --cache /tmp/cache` and must answer
`GET /health` and `GET /{level}/{tx}_{tz}.elt`. It gets `EARTH_DATA_URL` (this service's
`/data`) and `EARTH_TOKEN`, and has `curl`. Only the crate's `Cargo.toml`, `Cargo.lock`
and `src` are in the build.

Only bytes whose ELT1 header names the requested tile are stored as a tile.
`deploy --placeholder` runs `container/placeholder.rs` instead; its fakes are stored under
`tiles/placeholder/`, are never served by a real deploy, and are deleted by the next one.

## Spending

Set in `wrangler.jsonc`: at most 3 containers (2 vCPU, 6 GiB each), stopped after 5
minutes without a new tile, and 60000 new tiles per UTC day. Failed tries count too.
Running costs about $0.06 per container-hour idle and $0.20 with both cores busy, so
three that never rest cost about $14 a day.
