# elysium-armor: our own shapes for Matcha's armor

Built jar: `../overrides/mods/elysium_armor.jar`, on client and server. The client draws the shapes; the server needs the
dye recipes and the cauldron tag. Items, stats and ids are Matcha's, untouched.

- **Which shape**: `assets/elysium_armor/armor_sets.json` maps an equipment asset (the `asset_id` in an item's
  `equippable`) to a shape. By asset and not by item, since Hepatizon and Shakudo are both copper items. All twelve sets have
  a line; Adamant is `minecraft:netherite`. Anything without one, and armor on babies, looks as before.
- **Dye**: every armor set takes dye like leather and washes clean in a cauldron. Only cloth changes: `<set>_cloth.png` marks
  its pixels, and the red channel is the shade (0 to 7, times 32). Undyed cloth keeps its designed colour. `Dye.java`
  fades a dye exactly as `elysium-cloaks` does, so change both together.
- **Mixing**: the belt belongs to the leggings and covers the chest's hem, collars stop below the jaw, boots stop at 4 px.
- **Room under cloth**, in px from the bare body: helmet 2.2 at the sides and back, 3.2 on top; arms 2.1 outward and 1.4
  above the shoulder; chest 2.5 in front, 1.2 behind; upper legs 1.4 behind.
- **Trims** colour the edges of plates and hems (green in `<set>_cloth.png`) with the trim material's own palette. The pattern
  picks one of four stitches, since the game's pattern pictures only fit its own body-hugging shell.
- **Long robes** (Electrum): the skirt hangs from the belt as overlapping panels that go with the legs (`ArmorDraw.skirt`), and
  `stride` in the model shortens how far the legs swing. Only the look; speed is unchanged.
- **Icons**: Matcha's pack comes from the server and lies above all others, so `ItemLooks` swaps icons in code: `items/worn/`
  replaces one (Hepatizon and Shakudo in our metal colours), `items/dyed/` is laid over it once the item is dyed.
- `tools/` holds the drawings: flat boxes and thin panels, tilted and overlapped, one texture pixel to a model pixel.
  `python3 tools/game.py src/main/resources/assets/elysium_armor` writes models and textures. Then `build.sh`.
  It prints where a set leaves the room above. `v11.py` has Steel, Hepatizon and Shakudo, `v12.py` the other nine.
  `icons.py` writes the icons, `coplanar.py` finds faces that would flicker.
