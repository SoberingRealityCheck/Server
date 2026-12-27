# Surveyor's camp

A new player starts with empty hands. A small abandoned camp stands beside the world's spawn point, and the Lootr barrel
in its tent gives an Atlas and a Field Guide. Each player gets their own, so a late arrival does not find it empty.
Both items can be crafted again later (book + compass, book + feather). Nothing in game explains any of it.

- **Where** (`Camp.choose`): the flattest, most open site 8 to 26 blocks from the spawn point that can be seen from it.
- **What** (`Camp.pitch`): a ridge tent, wall tent or lean-to of wool stairs, each tall enough to walk into; canvas and bedroll colours, patches,
  missing pieces, seats, stake and leftovers are drawn from a seed made of the world seed and the spawn point.
- **Timber** (`Wood`): the wood of the commonest tree crowns nearby; failing those, of the commonest trunk at least three logs tall.
- **When** (`Camps`): once per spawn point, after the land about it has loaded. An operator moving the world spawn
  gets a camp there too. Works in the 1:1 world (Chunks3) and in ordinary chunk worlds.
- The barrel can only be broken in creative mode. It rolls `data/elysium_camp/loot_table/camp.json`.

Needs `woolshapes` for the stairs (in `pack.yaml`); without it the tent is whole wool blocks. `./build.sh` writes
`../overrides/mods/elysium_camp.jar`, which the pack build ships.
