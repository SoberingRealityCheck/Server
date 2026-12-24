# Pre-generating chunks with Chunksmith

Chunksmith, a fork of Chunky, is installed and runs only when started. It
builds terrain data for distant views as it goes, which players download. Run it when
nobody is playing: world generation is CPU- and disk-intensive.

By default, Chunky uses the world's spawn as the center. On a new world,
run it before players arrive: RoadWeaver plans and builds roads as chunks
generate, so pregenerating pays that cost up front (about 6.5% extra). Choose a radius,
then start the job:

```bash
docker compose exec minecraft rcon-cli cs world minecraft:overworld
docker compose exec minecraft rcon-cli cs shape circle
docker compose exec minecraft rcon-cli cs radius 3000
docker compose exec minecraft rcon-cli cs start
```

To use a different center, set its X and Z coordinates in blocks before
starting, for example:

```bash
docker compose exec minecraft rcon-cli cs center 500 1200
```

The radius is in **blocks**, not chunks: a 3,000-block radius is about
188 chunks from the center in each direction. To convert a chunk radius
to blocks, multiply by 16. A circle avoids generating the corners
outside that radius; use `cs shape square` for a square footprint.

Check the job with:

```bash
docker compose exec minecraft rcon-cli cs progress
```

Use `cs pause` and `cs continue` to suspend and resume it. Its
progress survives server restarts. `cs cancel` discards the task.
Pre-generation can take hours and consume substantial disk space; check
available storage before choosing a large radius:

```bash
docker compose exec minecraft du -sh /data/world
df -h /
```

To target another dimension, change `cs world` before starting, for
example to `minecraft:the_nether` or `minecraft:the_end`.
