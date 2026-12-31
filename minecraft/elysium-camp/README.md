# Surveyor's camp

A new player starts with empty hands. A small abandoned camp stands beside the world's spawn point, and the Lootr barrel
in its tent holds what an Atlas, a Field Guide and a spyglass are made of: two books, a compass, a feather, two copper
ingots and a block of glass. Each player gets their own, so a late arrival does not find it empty. Players craft all
three themselves (book + compass, book + feather, glass above two copper ingots at a crafting table). The recipe book shows each recipe once
its ingredients are picked up; Matcha teaches the spyglass to whoever holds glass. Nothing else in game explains any of it.

The barrel keeps the name of its loot table, not a list of items, and Lootr fills it when a player first opens it. A changed
`camp.json` therefore reaches a world that already has its camp, for everyone who has not opened the barrel yet.

- **Where** (`Camp.choose`): the flattest, most open site 8 to 26 blocks from the spawn point that can be seen from it.
- **What** (`Camp.pitch`): a ridge tent, wall tent or lean-to of wool stairs, each tall enough to walk into; canvas and bedroll colours, patches,
  missing pieces, seats, stake and leftovers are drawn from a seed made of the world seed and the spawn point.
- **Timber** (`Wood`): the wood of the commonest tree crowns nearby; failing those, of the commonest trunk at least three logs tall.
- **When** (`Camps`): once per spawn point, after the land about it has loaded. An operator moving the world spawn
  gets a camp there too. Works in the 1:1 world (Chunks3) and in ordinary chunk worlds.
- The barrel can only be broken in creative mode. It rolls `data/elysium_camp/loot_table/camp.json`.

## Sleeping bag

`elysium_camp:sleeping_bag`: three leather over three dry grass. Matcha's Tattered and Sturdy Leather both
do, and so does short or tall dry grass (grass dries over a campfire). It is laid out and slept in
like a bed, under the same rules (Matcha's, so also by day), but never sets the respawn point: a bed or bonfire used before stays the
one. Any mix of dyes colours it, as with leather armour, a cauldron washes it plain, and it keeps its colour when picked up.
Where a bed explodes it does nothing.

- `SleepingBag` is a vanilla bed with that one difference (Fabric's `ALLOW_SETTING_SPAWN`), so Matcha's sleeping works on it unchanged.
- `SleepingBagEntity` holds the dye, which the land's mesh takes as a tint. `LieLowMixin` puts the sleeper on the ground, not at bed height.
- The textures, models, recipes and loot table are written by `tools/gen_bag.py`: change them there.

## Building

Needs `woolshapes` for the stairs (in `pack.yaml`); without it the tent is whole wool blocks. `./build.sh` writes
`../overrides/mods/elysium_camp.jar`, which the pack build ships.
