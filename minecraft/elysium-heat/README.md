# Elysium Lava Heat

Heat builds up over the open lava of the Nether. It is powder snow in reverse: hot air creeps in from the edges of the view first, then it burns.

| Where or what | Effect |
| --- | --- |
| Ground or ice under you or within 6 blocks | Cools: from full to none in 8 seconds |
| Open lava with nothing cool within 24 blocks | Full heat after 20 seconds; slower the nearer something is |
| Full heat | Half a heart every 2 seconds. Armor doesn't soften it; Fire Protection does |
| Gold armor | Each piece slows the heat by a quarter, all four stop it |
| Fire resistance | Stops it, and cools |

Anything solid counts as a cool place, however small, so rocks in the lava are stepping stones. Creative and spectator players don't heat up.
Heat isn't saved: rejoining starts cool.

- Numbers: the top of `ElysiumHeat.java` (times) and `OpenLava.java` (distances).
- Which armor counts: the item tag `elysium_heat:keeps_heat_out`.
- Haze texture: `tools/gen_assets.py`.
- Build: `build.sh`, into `../overrides/mods/elysium_heat.jar`. Needed on server and client.
- Test: `test/`, a client mod for `experiments/playable/look.py`, with `-Dheattest.at=x,z` in `EARTH_JVM` near open lava in a world that
  `run.py` made. It hangs a player over lava with and without gear and checks how hot they get.
- Practice shore: `demo/`, a small mod that is never in the pack. In a new world it finds a wide lava crossing near `-Dheatdemo.at=x,z`
  and puts a chest of gear, a ladder tower and a light on the far side there. On Clay's Mac: `chunks3-mac-test/heat-practice`.

A saddled strider covers about 4 blocks a second, so a ride of 160 blocks without gear took 5 health; one of 107 blocks past some ground only got half hot.
