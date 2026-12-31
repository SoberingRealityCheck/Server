# elysium-cloaks: a back slot and three pieces of cloth

Needed on client and server. Built jar: `../overrides/mods/elysium_cloaks.jar`.

**Back slot.** One slot, above the off hand, for one thing: elytra, a glider, or a cloak. Armor stays on.
It is the game's own `BODY` equipment slot, which every player already has, so worlds gain no new data and the item is
still there if the mod goes. Using an elytra or glider in the hand, or shift-clicking it, puts it on the back. Elytra also
still work in the chest slot, and gliders in the hand (so a cloak and a glider can be used together).

| Piece | Recipe | What it does |
|---|---|---|
| Traveler's Cape | 5 wool, string | walking or running with the wind behind you: up to 15% faster, never slower against it |
| Mended Cloak | 6 wool, 2 leather or rabbit hide, string | creatures, hunting or shy, notice you from 75% of the distance, 50% sneaking (on top of vanilla's), no change sprinting |
| Serape | 6 wool, 2 string | no freezing in powder snow; half a heart every 3 s within 5 blocks of a lit campfire, not within 5 s of a fight |

All take dye like leather armor and wash clean in a cauldron. No durability.

- The cloak's hood is up, over any helmet. Right-click the cloak in the inventory with an empty cursor to lower or raise it.
- Every piece has a random `weave` number: which shoulder, hem, folds, patches, stripes and diamonds follow from it (`client/Weave.java`).
- Everything is flat panels and boxes, tilted and overlapped, as in the game's own creatures (`client/Shape.java`). What hangs is
  strips of two to four panels hinged end to end, moved every tick on the client (`client/Cloth.java`) by Living Wind's wind
  (`LivingWind.java`; a light breeze without that mod), only for players drawn lately and within 64 blocks.
- Dyes are faded (`Weave.faded`); the armour's cloth uses the same colours.
- The tailwind is worked out on the client too, since only clients know the wind.
- Other mods' models: `client/CloakApi.java` (`worn`, `hoodUp`, `breeze`). Room for armor: 1.2 pixels (`Shape.ARMOR`), 2.5 at the chest. The hood is close to a bare head, and over a helmet leaves 2.3 at the sides and back and 3.4 on top.
- What fits the slot: item tag `elysium_cloaks:back`.
- Knobs: `Effects.java`, `Tailwind.java`, `LivingWind.SPEED`; cut and size in `Shape.java`.
- `tools/gen_data.py` writes recipes, tags, models and names; `../tools/item_sprites.py` draws the icons.
- For tests, `-Delysium.cloaks.wind=x,z` fixes the wind (blocks a second).
- Build with `build.sh`.
