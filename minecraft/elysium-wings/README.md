# elysium-wings: elytra with four wings

Needed on client and server. Built jar: `../overrides/mods/elysium_wings.jar`. Needs `elysium-cloaks` (the back slot) and `elysium-gear` (materials).

**Dragonfly Elytra** (`hover_elytra`). Recipe: two elytra, a thinking machine, five carbon fiber. No durability and no fuel.
They go in the back slot, or the chest slot like other elytra.

| Key | What it does |
|---|---|
| Jump twice | hover: the game's own creative flight, slower |
| Jump, sneak | rise and sink, 6.75 blocks a second |
| Move keys, sprint | 9.8 blocks a second, 14.7 sprinting (creative: 10.9 and 21.8) |
| Jump twice while hovering | into a glide, as any elytra. Hold sneak as well to drop instead |
| Jump twice while gliding | brake into a hover |
| Jump once in the air | glide, as any elytra |

- Falls with the wings closed still hurt. Hovering ends on the ground and under water.
- Sprinting stays under a horse's gallop and under the 20 blocks a second that new land is made at. Gliding is the game's own.
- Whoever leaves the server in the air comes back hovering.
- Carbon Boots: one press of jump kicks off a wall or hovers, not both.

How it works: `Hover.java` lends the wearer the game's `mayfly` ability; the lent flying speed is also the mark of the loan, so nothing
new is saved about a player. Other players learn who hovers from a synced attachment. `client/Flight.java` works out the
beat, lean and bank from real movement; `client/FourWingsLayer.java` draws it. The pairs beat against each other when holding still and
close up at speed, as a dragonfly's do. Beats are slowed to 4 to 8 a second so they can be seen. Wings are lit as if at rest, or they flicker.

- Knobs: `SPEED`, `SPRINT` in `Hover.java`; `BEATS` in `Flight.java`; `FRONT`, `HIND` in `FourWingsLayer.java`; `QUIET`, `LOUD` in `Hum.java`.
- `tools/gen.py` writes the recipe, tags, names, worn texture and sound; `../tools/item_sprites.py` draws the icon.
- Trap: `/item replace entity ... armor.body` refuses players, for anything. In tests, use the item from the hand.
- Build with `build.sh`.
