# Elysium Timber

Cutting one log of a tree with an axe (Matcha's dolabras are axes) brings the whole tree down. Fabric, MC 26.2. The work is done on the server; clients don't need the mod.

- Any log of the tree will do. Sneaking cuts only that log, and so does any other tool.
- The wood goes within a second and drops at the cut. The leaves wither in the next few seconds with their usual drops.
- The axe takes one point of wear for every four logs besides the cut itself, and a tree never breaks it.
- In creative the tree comes down without drops.
- It works on every tree already standing. It changes no block until somebody cuts one, and adds no blocks or items.

## What counts as one tree (`TreeShape`)

1. **Joined wood.** Two thin logs belong together only where both have an arm to the other: the arms are the path the limb grew along, so two crowns that touch stay apart. Full logs have no such mark.
2. **One trunk.** Stems standing on the ground are trunks. Every other limb goes to the trunk it is fewest touches from.
3. **Is it a tree?** It needs natural leaves of its own (at least 4, and 0.3 for each log). Dead and burnt trees have none, so their wood is compared with our dead models (`bare_trees.txt`).
4. **Not a building.** Wood that touches planks, bricks, stairs, fences, glass and the like in several places stays, and so does a tree that carries a tree house. Logs that did not grow are remembered with the world (`PlacedLogs`) and never fall: put down by a player, moved by a piston, set by a command, landed with an airship, or stripped. It makes no difference if a tree's own log stood there before. They are saved every five seconds.

### Logs from before the mod

In the 1:1 world, the first start with this mod looks for places where people lived (`OldLogs` in `experiments/playable`): cubes that play has changed and that have planks, torches, beds, doors, chests and the like where the generator makes none. Every log in changed cubes within 48 blocks of one counts as placed, also where a tree's own log would stand. No tree falls until that is done: about 1.5 minutes in the background for 43,761 visited columns, once in a world. If it fails, for want of map tiles say, the next start tries again.

- Trees that close to an older build have to be cut log by log, as do some beside ruins that an earlier version of the generator made.
- A build of bare logs, with none of those things within 48 blocks, is only found if `build_sites.json` in the world's folder names it. That list of places players changed comes from `experiments/earth/tools/sites.py`, which reads what `audit.py --changes` found with the live build; make it before `retree.py` changes any trees. Put a fresh one there before the first start. It is private: never commit it.
- Other worlds have no such search: there older logs are only protected by rules 3 and 4.

Known limits: a clump whose stems don't join comes down stem by stem; trunks side by side count as one tree; where two big crowns grow through each other, some of the neighbour's limbs can come down too.

## Tests

Need `/opt/mc` and `/opt/jdk25` (render-loop `mc-cache/setup.sh`).

| Command | Time | What |
|---|---|---|
| `test/shapes.sh` | 20 s | the rules on every tree model without the game: alone, on a slope, crowns meeting, beside log cabins |
| `test/run.sh WORK` | 1 min | a stand-in player on a flat world: drops, wear, sneaking, cabins, neighbours, restart |
| `experiments/playable/run.py` with `EARTH_JVM=-Dtimbertest=true` | 2-3 min | generated woods in the 1:1 world with the whole pack, and above Y 2047; `-Dtimber.cabin=true` for cabins from before the mod (see `TimberTest`) |

After tree models change in elysium-flora, run `tools/models.py src/main/resources/elysium_timber/bare_trees.txt` and `build.sh`; `test/shapes.sh` says when this is due.
