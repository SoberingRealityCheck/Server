# elysium-screens

Matcha's resource pack paints most of the game's screens brown and leaves the rest, and every mod's, light grey. This makes
them match.

- `make.py` moves the greys of the leftover pictures onto the browns Matcha uses for the same greys, and touches no other
  colour. It writes the resource pack `client-overrides/global_packs/required_resources/elysium-screens` (horse, nautilus,
  beacon, enchanting table, crafter, advancements, recipe viewer and its text colours, mail, voice chat, elephant, roly poly,
  "New Recipe(s) Unlocked!" and a few small parts).
- Create's and the airships' screens may not be published, so `create-matcha/build.sh` runs `make.py --create` and puts them
  in its private `create-matcha-art.zip`. **Build that zip again for a release**, or Create stays grey.
- The mod (`build.sh`, `client-overrides/mods/elysium_screens.jar`, client only) draws dark grey titles in black, as Matcha
  does for the chest and the loom. Dark grey can't be read on brown. The colours are listed in `LabelMixin`.

Run `make.py` again after adding a mod with its own screens (add its pictures to `MODS`) or updating one in the list.

Left as they are: Matcha's own grey tops on the stone tables (stonecutter, grindstone, anvil, smithing, dispenser, hopper),
papers and letters, Create's coloured title bars and panels, Create's stock keeper counter and the map's parchment.

`test/run.py LAYOUT test/screens.txt OUT [--without]` opens every screen in a flat world with the whole pack and photographs
it, about 5 minutes. `ScreenTour.java` lists what a line of the script can do.
