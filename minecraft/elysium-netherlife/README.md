# Elysium Netherlife

The Nether's own wildlife and monsters. Both sides need it. Models, skins and sounds are other people's (see `tools/art.py`), fetched
while the jar is built and never committed; behavior is ours.

| Where | Creature | What it does | Counterplay or gift |
|---|---|---|---|
| Great roots | Lantern toad | eats mosquitoes, moths and the smallest magma cubes with its tongue | magma cream befriends it; then it keeps mosquitoes off you. A cube it eats comes back as a shroomlight |
| | Glowsilk moth | goes to light: glowing blocks, lit bark, a light in a hand | a brush takes 1 or 2 glowstone dust, every 5 to 10 minutes |
| | Dropbear | creeps along the roof till it is over you, growls for a second, drops | bits fall first; step aside and it lies stunned. It leaves striders and their riders alone. Stamp on a root below and it twitches |
| | Crimson mosquito | lands on you, takes four sips, makes off slowly | swat it while it is full and you get the blood back; over a root, the root drinks it |
| | Rootling | a lump of root until somebody stops beside it | bone meal: it leads you to the nearest amber or shroomlight |
| | Root guard | sleeps as a knot with a flower; wakes when root near it is cut or a rootling is hurt | lifts both fists long before they fall; sleeps again once it is calm |
| Soul sand valley | Soul vulture | comes only for the wounded: screams, hangs, dives | a miss leaves it floundering; a swollen heart holds a ghast tear |
| | Vessel | a jar until somebody is near | blades glance off; a pickaxe or a blast breaks it |
| Slag terraces | Voline | small, quick, always hungry | throw gold or magma cream: it eats and sleeps it off |
| | Pyrno | a furnace on legs | raw metal in, ingot out, now and then two |
| | Blackstone dwarf | two heavy fists, a slow swing | can't turn once they are up: get behind it |
| | Basalt giant | minds nobody who leaves it be | its kick sends you a long way up |
| Crimson, warped forest | Cerobeetle | smells what is under the ground | a crimson fungus: it digs and leaves you the find |
| | Warpbeetle | | a warped fungus: it comes along, and no enderman near it takes offence |
| | Whisperer | raises an arm, and a vine comes up where you stand | the ground stirs first: keep moving |
| Crystalline chasm | Glowsquito | darts through; whoever it stings glows, for everyone to see | |
| | Blindsight | blind; leaps to where it last heard a step | sneak |
| Frozen rivers | Froststalker | packs ring their prey, one comes in at a time | none comes near a light held in the hand |
| Hanging cities | Banshee | rods race, then it screams | get behind something, or hit it first |
| | Carcass | falls in a heap and gets up again | see to the heap |
| | Embody | sinks away, comes up behind you | blue smoke shows where |
| Open lava | Bone serpent | swims under the lava and leaps at those over it or at its edge | leaves striders, and anyone on or near one, alone |
| Folded ground | Stampede | | climb on with an empty hand and the herd runs where you look |
| | Roller | curls up when struck | dripstone befriends it; it bowls over whoever fights you |
| Spore fields | Shroomloin | | becomes the mushroom it is given, and sheds more of them |
| | Warphopper | springs over your head | share a mushroom and so can you, for a while |
| Star caverns | Spectre | sails under the roof | a lead on it, and it tows you |

## Living roots

`Pulse` runs along connected blocks of `#elysium_netherlife:roots`, lighting the bark, and tells every mob near that is a `Pulse.Feels`.
Steps, stamps, cuts, drinks and hurt rootlings start one, each with its own reach. Sneaking starts none. What anybody does about it is their own affair.

A water bottle on a root (or on a feeler) makes it grow (`Reach`) the way you face, one of eight, until it meets something solid or runs out:
16 to 32 blocks. After one or two minutes it curls back from the tip, a little later if somebody stands on it, and puts back what was there.
It has 3 block states; direction and length live in the block entity.

For another biome: add its blocks to `roots` and what rootlings should find to `root_treasures`, and give the creatures a role in `Cast`.
What toads and dropbears eat: entity tags `toad_food` and `dropbear_prey`. A new creature joins in by implementing `Feels`.

## Who lives where

`Cast.java` says who lives in which biome. It does its own spawning, because vanilla's knows only floors. Numbers go by place and hour:
each 96-block cell draws its own plenty for each kind and draws again every 15 minutes.

- Build: `JAVA_HOME=/path/to/jdk-25 MC_CP="$(cat /opt/mc/compile-client.cp)" ./build.sh`
- What each does (flat server, 1 to 3 minutes each): `test/run.py Trial`, `Regions`, `Living`. In the whole pack: `--server DIR --jvm=-Dregions.nether=true` with the folder of a server that has its mods, settings and datapacks (its overworld is the real Earth, so the tests clear some ground in the Nether)
- Who spawns in the real Nether: `test/run.py Census --server DIR --jvm=...` (see its head; `-Dcensus.none=true` runs without them, for the cost)
- Pictures: `test/film.py test/dropbear.film OUT`; `test/roots.film` needs a 1:1 world and its mods (`--world`, `--files`, `--with`)
- New creature: add its model and skin to `tools/art.py` (`javageo.py` reads the original Java model), a pose to `Poses`, a role to `Cast`
