# elysium-cloaks: a back slot and three pieces of cloth

Needed on client and server. Built jar: `../overrides/mods/elysium_cloaks.jar`.

**Back slot.** One slot, above the off hand, for one thing: elytra, a glider, or a cloak. Armor stays on.
It is the game's own `BODY` equipment slot, which every player already has, so worlds gain no new data and the item is
still there if the mod goes. Using an elytra or glider in the hand, or shift-clicking it, puts it on the back. Elytra also
still work in the chest slot, and gliders in the hand (so a cloak and a glider can be used together).

| Piece | Recipe | What it does |
|---|---|---|
| Wind Cape (`cape`) | 4 wind charges, feather, 3 wool | sprinting 10% faster, jumps 1.44 blocks high instead of 1.25, and Feather Falling I that adds to the boots' |
| Stealth Cloak (`cloak`) | 2 carbon fiber, 2 leather or rabbit hide, 4 wool | creatures, hunting or shy, notice you from 75% of the distance, 50% sneaking (on top of vanilla's), no change sprinting |
| Hearth Serape (`serape`) | Stabilized Estus, 2 Estus Ash, 6 wool | no freezing in powder snow; half a heart every 3 s within 5 blocks of a lit campfire, not within 5 s of a fight |

Wind charges come from breezes and chests in trial chambers, carbon fiber from old robots and city stashes. The recipe book
shows each recipe to whoever first holds its wind charge, carbon fiber or Estus Ash. Not used, since Matcha turns them into
something else: phantom membrane (Hepatizon ingots; phantoms don't spawn), blaze powder (Raw Estus), breeze rods, magma cream
and rabbit's feet (food). Sculk and echo shards lie only under a few of the largest cities.

All take dye like leather armor and wash clean in a cauldron. No durability.

Each power is named by a built-in enchantment, as on Matcha's gear, and explained nowhere: Tailwind (cape), Umbra (cloak), Emberheart (serape). The enchantment does nothing itself; `Intrinsic.java` keeps it on.

- The cloak's hood is up, over any helmet. A small button on the cloak in the back slot lowers and raises it (`client/HoodButton.java`).
- There is one shape of each piece, low on the left so the right arm is free. The dye picks the pattern as well as the colour:
  one for each of the 16 dyes and one for undyed (`client/Pattern.java`). A mixed colour takes the pattern of the nearest dye.
- To change or add a figure, edit its rows of `a`, `b` and `.` in `Pattern.java`; `client/Weave.java` places it on each piece.
- Everything is flat panels and boxes, tilted and overlapped, as in the game's own creatures (`client/Shape.java`). What hangs is
  strips of two to four panels hinged end to end, moved every tick on the client (`client/Cloth.java`) by Living Wind's wind
  (`LivingWind.java`; a light breeze without that mod), only for players drawn lately and within 64 blocks.
- Dyes are faded (`Weave.faded`); the armour's cloth uses the same colours.
- Other mods' models: `client/CloakApi.java` (`worn`, `hoodUp`, `breeze`). Room for armor: 1.2 pixels (`Shape.ARMOR`), 2.5 at the chest, 3 behind.
- A raised hood takes its size from the shape of the helmet under it (`client/HoodFit.java`), read from Elysium Armor: the smallest that
  covers all of it but the face, with a peaked roof over a crest. New sets need no work here. Other helmets count as the game's own size.
- On a mask or a visor, the scarf of the cape and the serape and the band of the cloak sit below its chin (`HoodFit.masked`, `Shape.scarf`).
- Icons: one drawing for each piece, tinted by `client/ClothTint.java`, and one of each pattern over it, picked by `client/WeaveProperty.java`.
- On a ship (Sable) the wearer's real speed through the air counts, and the cloth hangs calm in a closed cabin (`client/Ships.java`, `Body.java`).
- What fits the slot: item tag `elysium_cloaks:back`.
- Knobs: `Effects.java`, `LivingWind.SPEED`; cut and size in `Shape.java`.
- `tools/gen_data.py` writes recipes, tags, models and names; `../tools/item_sprites.py` draws the icons.
- For tests, `-Delysium.cloaks.wind=x,z` fixes the wind (blocks a second).
- Build with `build.sh`.
