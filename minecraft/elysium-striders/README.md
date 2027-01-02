# elysium-striders: striders as gentle giants

Built jar: `../overrides/mods/elysium_striders.jar`, on client and server. It changes the game's own strider and keeps its id, so
every strider already in a world grows up with it. 1.8 blocks wide, 6.5 tall, a calf a little under half.

- **Wild** (`MOLTEN`): its skin boils, it takes no saddle, and it harms nobody. The Stilling Charm (four silver bullion round a lapis)
  or a warped fungus draws it over from 24 blocks; giving it the charm cools it for good (`CHARMED`). One that is saddled already, by a player
  before this mod or under a piglin, counts as `CALM`, as does the calf of two calm ones.
- **Cooled**: saddle, then up to ten lanterns and four ribbons on the horns (`Finery`). Shears take them off one by one, the last first. Everything drops when it dies.
- **Up the chains**: a rider gets on at the foot of the chains, on the side they stand at, and climbs for 1.6 seconds. The seat moves, not the rider's own body,
  so the game's riding is untouched. The climb starts above any lava the animal stands in, and the
  animal holds still for it, then comes round to where the rider looks. Steering is the game's: a warped fungus on a stick.
- **Steps** clear 3.6 blocks, so it climbs a bank 3 high straight out of the lava. Banks in the Nether are that steep; 4 high stops it.
- **Low places**: it folds its legs to fit, down to 2.6 blocks and with room for the rider's head, looking 4 blocks ahead (`Giant.room`).
- **Stepping off**: the rider is set down on the nearest safe ground within reach of the legs, before the game looks for a place.
- **Legs** (`client/Gait`) are planted and lifted one by one and dip 1.15 blocks into lava. The server knows nothing of them. Lower legs stay molten.
- **Look**: `python3 tools/make.py` writes the model and every texture. Each animal has one of three shells and its own build, from its UUID.
- **Sounds**: `tools/sounds.py`, from public domain recordings (`CREDITS.md`).

`test/run.py SCRIPT OUT [--size 1280x720]` plays directions in a new world with this mod alone, about 40 seconds (`causeway` needs the whole pack): see the top of `test/Trial.java`.
Build: `MC_CP=... JAVA_HOME=... ./build.sh`.
