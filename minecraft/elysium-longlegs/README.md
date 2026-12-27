# Sculk longlegs

A blind creature of the buried computers: a knot of sculk on 7 to 10 long legs, each animal with its own.

- It hears what a sculk sensor hears (24 blocks). Sneaking, wool and a thrown snowball work on it as on the Warden.
- It climbs to the noise over floor, wall and ceiling, draws a feeler back, and strikes the spot it heard, not
  whoever made it. Step away quietly during the windup and it misses.
- What it catches it drags in and bites. 7 damage makes it let go.
- 40 health. Drops sculk, sometimes an echo shard. Gone on Peaceful.
- It spawns only out of sight of the sky, among blackstone, tuff or deepslate plate with sculk on it, at most one within 80 blocks of a player.

The legs are not animated by keyframes: the client finds each a hold and steps it as the body moves (`Legs.java`).

Build with `build.sh`, test with `test/run.py`. Both sides need the jar. `/summon elysium_longlegs:longlegs`.
