# Elysium Crafting

Two things about crafting by hand. Both sides need it.

**Three stations.** Create's and the airships' recipes (over 700) are made at these and no longer at the crafting table or in the player's 2x2 grid.
Each has its own recipe book pages; a page with no recipes stays hidden. Colours and copper ages share one button.

| Station | Pages | Made at |
| --- | --- | --- |
| Engineering Bench (block id `engineering_table`) | machines, logistics, building, parts, gadgets | the crafting table: Steel, copper ingot, Steel over planks, crafting table, planks |
| Aviation Station | airships, flight | the bench: 3 wool over the bench's own recipe |
| Mech Workshop | mechs, mech_gear, vehicles | the bench: 4 Steel, 2 copper ingots and a piston round a crafting table |

What only flying needs is at the Aviation Station. Parts that any moving machine shares (physics assembler, bearings, ropes, handles) are on the bench's
machines page. Technical things that fit no other page (radios, old world gear, the pet drone) go on gadgets. Offroad's wheels and drills are at the Mech Workshop.
The bench's recipe unlocks with the first Steel, the other two with the bench.

- The recipes stay ordinary crafting recipes, so mechanical crafters and the vanilla crafter still make them, and datapacks change them as before.
- Create's other ways to make vanilla things (book, item frame, name tag, slime ball, cake, minecart coupling) and dough stay at the crafting table.
- JEI (operators only) shows each under its own station.

**Recipe book.** Once you can make any variant of a recipe, its button flips through only those, also with the "craftable" filter off,
and so does the right-click list. Hold Shift while right-clicking for all variants. Long lists use more columns.

## Add a mod's recipes to a station

Put a file in the mod's jar, `data/<any namespace>/engineering/<any name>.json`:

```json
{"machines": ["mymod:radio_", "mymod:antenna"], "crafting": ["mymod:radio_manual"]}
```

The names are the pages above; a page belongs to one station (`Station.java`; `../tools/recipe_check.py` has the same list). Each entry is the start of a recipe id; the longest that fits decides. `crafting` leaves a recipe at the crafting table.
Read once at startup from mod jars, not from datapacks.

## Build

`tools/gen_assets.py` draws the stations and writes the data files, then `build.sh` (see its top).
`../tools/recipe_check.py` lists recipes that hide each other; run it after adding a mod or a recipe.
