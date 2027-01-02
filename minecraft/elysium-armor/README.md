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
- **Trims** use the pattern's own drawing from whichever pack brings it. `<set>_trim.png` says where each pixel of a shape lies on
  the game's armor (red u, green v, blue the piece) and whether a trim may go there: on a piece's metal, or all over a piece that has
  next to none. A pattern that would hardly show on a piece runs along its edges instead (green in `<set>_cloth.png`).
- **Icons**: Matcha's pack comes from the server and lies above all others, so `ItemLooks` swaps icons in code: `items/worn/`
  replaces one, `items/dyed/` is laid over it once the item is dyed. `tools/armor_icons.py src/main/resources/assets/elysium_armor`
  draws all twelve sets after the worn shapes, with a line in the trim's colour on trimmed pieces. Change a worn shape, change its icon.
- `tools/` holds the drawings: flat boxes and thin panels, tilted and overlapped, one texture pixel to a model pixel.
  `python3 tools/game.py src/main/resources/assets/elysium_armor` writes models and textures. Then `build.sh`.
  It prints where a set leaves the room above. `v11.py` has Steel, Hepatizon and Shakudo, `v12.py` the other nine, `v13.py` Carbon Leather
  (from `elysium-gear`; its carbon is drawn over v12's Leather, so change both).
  `coplanar.py` finds faces that would flicker.
- **Weapons and tools** follow their set too, pictures only: `tools/weapons.py src/main/resources/assets/elysium_armor` draws them in the
  armor's own metal and cloth colours into `items/worn/`. Names, numbers and swings stay Matcha's. A spear keeps the game's hand model, its
  point at the top left and its full length: `elysium-combat` counts on that. A one-sided blade has its edge on the upper left, which is
  the side that faces a foe.
  `tools/more.py` does the ones outside a full set (claymores, shears, bows, crossbow, mace and the odd tools), from Matcha's own shapes where it says so.
  Tridents and shields are left alone: the game shows them as solid models.
