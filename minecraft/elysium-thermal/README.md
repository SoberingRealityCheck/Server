# elysium-thermal: the Unstable Core

Throw it at any surface and a column of rising air stands there for 5 to 6 seconds.

| | |
|---|---|
| Column | radius 2.5-3.5, height 42-56, drawn per throw on the server |
| Walls | the column stands just off the face, from the floor below |
| Ceilings | it starts on the floor underneath |
| Gliders | Reliable Gliders treats a column as an updraft; a carried glider moves into an empty off hand |
| Without a glider | you still rise; fall protection is the vanilla wind charge's |
| Mobs | not lifted |
| Stack | 64 |
| Drops | entities in `elysium:robot_enemies`, player kills only, 35% (+8% per Looting level), 1-2 (+0-1 with Looting) |

`elysium-sentry` adds its drone to the same tag. Put new robot enemies there.

## Finding out

The core and the glider carry two tooltip lines each. The first three glides show the dive controls above the
hotbar (`hintsLeft` in `config/elysium_glide.json`). A column chokes 1.5 s before it dies. Fast gliders trail
wingtip streaks that other players see too. Flying into a wall at speed thumps, with no damage.

## Dive and swoop (prototype)

While gliding, look down to trade height for speed, level out to keep it, look up to trade it back. Drag takes a
share of every trade, so no sequence of moves gains height. Cruise follows Reliable Gliders' `horizontal_speed`
(2.45 in this pack, about 11 blocks/s); a dive tops out near 20 blocks/s. Settings and the off switch are in
`config/elysium_glide.json` (`"enabled": false`), written on first start. Client side only.

**Carbon fiber glider** (from `elysium-gear`): level speed x2 (`carbonSpeed`), dive and climb acceleration x1.6
(`carbonDive`), and it answers a smaller view tilt (`carbonDeadZone` 6 degrees instead of 12). All are multiples
of the plain glider, so retuning that moves both.

The core is a flat animated charge in the blues of its column, lit at block light 11 so it glows without Illuminate and stays blue with it. Texture and item model come from `tools/gen_assets.py`. Build with `build.sh`.
