# elysium-thermal: the Unstable Core

Throw it at any surface and a column of rising air stands there for 2.5 to 3.5 seconds.

| | |
|---|---|
| Column | radius 2.5-3.5, height 20-29, drawn per throw on the server |
| Walls | the column stands just off the face, from the floor below |
| Ceilings | it starts on the floor underneath |
| Gliders | Reliable Gliders treats a column as an updraft; a carried glider moves into an empty off hand |
| Without a glider | you still rise; fall protection is the vanilla wind charge's |
| Mobs | not lifted |
| Drops | entities in `elysium:robot_enemies`, player kills only, 35% (+8% per Looting level), 1-2 (+0-1 with Looting) |

`elysium-sentry` adds its drone to the same tag. Put new robot enemies there.

Textures and the item model come from `tools/gen_assets.py`. Build with `build.sh`.
