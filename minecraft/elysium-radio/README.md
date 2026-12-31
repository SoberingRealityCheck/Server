# elysium-radio: walkie-talkies and antenna towers

Talk over any distance with Simple Voice Chat, through towers built from Create parts or found as ruins. Needed on client and
server, with Create and Simple Voice Chat. Built jar: `../create-mods/elysium_radio.jar` (that folder holds our mods that need
Create; `experiments/playable/assemble.py --create` puts them in both sides of the 1:1 pack).

| Item | Made of | What it does |
|---|---|---|
| Walkie-Talkie (2) | lightning rod, electrum tube, copper sheets, amethyst, steel sheet | hold use to talk; sneak + use turns the dial, channels 1 to 8 and off. Heard from anywhere in the inventory. The needle shows the best tower signal, the tube glows while a voice comes or goes |
| Radio Transmitter | 3 electrum tubes, 2 copper sheets, steel casing, shaft | the foot of a tower. Takes a shaft in its back, 8 stress, any speed. Use it to read what it lacks, or its reach |
| Antenna Mast (8) | 6 steel sheets, shaft | stack it on the transmitter; using a segment on the mast fills the lowest gap. Climb it from inside |

- Two walkie-talkies reach each other within 2 km with no tower.
- A tower reaches 3.57 km times the square root of its height over the land around it, the real distance to a radio horizon.
  So hills beat tall masts. It needs 4 segments, and each segment carries at most 4 km. The most is 150 km.
- Towers whose circles meet pass voices on, as one chain. They work while nobody is near them. One dimension only.
- Voices get noisier toward the edge. Players within 24 blocks hear each other by ear, not over the radio.
- Old towers have a rusted mast with gaps and a transmitter with burnt tubes. Mend them with mast segments, an electrum tube
  and a shaft that turns. They are rare: on
  great peaks and cliff edges, at least 100 km apart. `experiments/earth` (`EarthMasts`, `OldTower`) places them, only on land
  nobody has visited.
- Numbers are at the top of `Signal`. `tools/gen_assets.py` writes textures, models, recipes, loot and names.
- `data/elysium_radio/engineering/radio.json` puts the recipes at the Engineering Bench when `elysium-crafting` is in the pack.

Build with `build.sh`. `test/run.sh NEW_FOLDER MOD.jar...` runs a server and a client: two towers, two players 31 km apart, and
a voice sent through the real voice server. About two minutes.
