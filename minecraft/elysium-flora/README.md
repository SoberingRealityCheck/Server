# Elysium Flora

Thin logs and thin-trunk trees. Fabric, MC 26.2. Needed on server and client (it adds blocks).

Status (2026-11-05): leaf tones compile and run on a headless 26.2 server; all 9 test trees place and toned leaves are counted in each demo tree (e.g. toned_oak about 75 sun, 54 shade, 86 plain). Tone colours not yet seen in a client. Before that (2026-10-28): compiles against 26.2 + Fabric API 0.161.0 and runs on a headless 26.2 server. All four test trees place; leaves next to thin logs did not decay over 150 s of ticking. Not yet looked at in a client (models, textures) or with Distant Horizons.

## Blocks

`elysium_flora:thin_<log>` for oak, spruce, birch, jungle, acacia, dark oak, mangrove, cherry and their stripped logs (16 blocks). No pale oak.

The same for the flora mods' natural woods (22 blocks), each only where its mod is loaded: pine, fir, willow, mahogany, palm and dead wood of Biomes O' Plenty, maple and cypress of Wilder Wild, redwood, hemlock and yucca palm of Terrestria. To add one: `MOD_WOODS` in `ElysiumFlora.java` and in `tools/gen_assets.py`.

## Our own woods

For trees the pack has no wood for. Each is drawn from the real tree, and its worked blocks from one building tradition the other woods don't cover. `OwnWood.java` registers a wood, `tools/wood_art.py` draws it (`python3 tools/wood_art.py aspen SHEET.png` to look at it), `tools/own_woods.py` writes its models, drops and recipes from vanilla birch's. No block may be renamed or removed once it is live.

Style: vanilla's. Few close tones, soft clusters, one simple shape a block; the tradition shows in shapes and colors, not in fine detail. Set a new wood beside birch, oak and cherry in game before calling it done. The shader bleaches pale woods, so keep them greyer than they should look.

- **Aspen** (quaking aspen; northern New Mexico): cream-green bark with an eye or scar where a branch fell, mixed at random on each side of a log; planks of peeled poles (latillas) and a herringbone of them; a sun-faded blue door and shutter with plain bars; a coyote fence of uneven poles.
- **Larch** (Siberian log houses): rust-brown bark flaking to cinnamon; planks are squared logs with moss in the seams; white sawn lace (fretwork); a green door and shutter with white trim; a fence of sawn pickets.
- **Elm** (joinery of Shanxi and Beijing): bark in crossing ridges, chestnut wood; a paper-backed lattice; a worn red door, shutter and balustrade of straight bars.
- **Beech** (carved chests of the Carpathians): smooth pewter bark, rosy wood; stained boards, door and shutter with a cut diamond; a woven wattle fence.

Trapdoors are drawn from one quarter (`mirrored`), so they match whichever side they hinge on and in pairs. Signs, shelves and boats are vanilla birch's, recolored as the build runs (`own_woods.recolored`); the shelf takes the color of the door.

`elysium_flora:maple_leaves` and `red_maple_leaves` (for *Acer rubrum*, so it can turn red beside gold sugar maples): maple leaves the atlas can color by region and season. Both mods' own maple leaves are red, orange or yellow all year. They drop Wilder Wild's maple saplings.

- 6 px core with arms to any of the six faces. A face joins, without anyone placing it, another thin log, any `#minecraft:logs` block, sturdy ground below, and whatever is fixed to that face.
- Holds what a fence post would not: lanterns, chains, bells and hanging signs below; lanterns, torches, candles, pots, signs, banners and carpets on top; torches, signs, banners, buttons, levers, ladders and tripwire hooks on the sides. The log grows a stub to them and takes it back when they go. Mod blocks: add them to the block tags `stands_on_thin_logs` or `hangs_from_thin_logs`.
- Planks, stone, fences, walls, panes, bars and gates join on all sides when a **player** places the log or the block. Fences, walls and panes join back, on their straight sides. Soil, sand, snow and leaves (`not_joined_by_thin_logs`) join only where the player clicked.
- Blocks that no player placed (worldgen, a falling tree, leaf decay) never make a log reach out sideways, so trees keep their shape. Keep it so: trees stand against cliffs and ruins.
- 128 states per block (6 faces x waterlogged), about 2k in total. No block entity, no ticking.
- Textures are the full log's own side and top, cropped by UV. A free face shows end grain where the log runs through it (pole tips), bark otherwise.
- Axe strips it. Burns like a log. In `#minecraft:logs` (leaves next to it do not decay; fuel; charcoal), not in `#oak_logs` etc.

Recipes, 1:1 both ways:

| In | Out |
|---|---|
| 2 logs side by side | 2 thin logs |
| 2 thin logs side by side | 2 logs |
| 1 thin log | 4 planks |

Thin logs are not in `#oak_logs` etc., so those recipes don't double up. A lone log already makes planks, and Matcha turns two stacked logs into sticks, so the swap takes two side by side. Fits the 2x2 grid.

## Tree pieces

| Id | Kind | What it does |
|---|---|---|
| `elysium_flora:multi_stem` | trunk placer | 1-8 stems from one root or a small stool (`spread`), each leaning (`lean`), optional one-off side fork (`fork_chance`). Every stem ends in a crown. Sets the thin logs' faces along the path each stem grew, so stems side by side stay separate. |
| `elysium_flora:connect_thin_logs` | tree decorator | For thin logs placed by other trunk placers (vanilla ones): joins each to every log neighbour. Side-by-side stems fuse into a ladder, so multi_stem trees do not use it. List it last. |
| `elysium_flora:branch_stubs` | tree decorator | Thin side branches on any trunk (thin or full) into air, upper part only. |

Test trees in `data/elysium_flora/worldgen/configured_feature/`: `honey_mesquite`, `quaking_aspen`, `alder_clump`, `oak_with_branches`. In game: `/place feature elysium_flora:honey_mesquite`.

Worldgen use: atlas profiles reference these configured features by id like any other tree. Placed features and per-region species come later, through the atlas profile yaml.

## Signature trees

Regional species modelled offline and placed as structure templates, at about real size (up to about 30 blocks tall).

| Id | Kind | What it does |
|---|---|---|
| `elysium_flora:template_tree` | feature | Picks one template from a weighted list and turns it at random. Needs a free trunk column. Wood and leaves replace only what trees may replace, leaves never overwrite other leaves, and root blocks run down to the ground on slopes. The trunk is the centre of the template, so footprints are odd. Optional `soil` and `litter` (`{block, chance}`) dress the ground under the crown, so the forest floor stops at the wood's edge. |

Species so far (Geneva): `european_beech`, `silver_fir`, `sessile_oak`. Each has young, mature and old forms, three models each. `<species>` mixes the forms 1 : 4 : 1 (per model), `<species>_<form>` is one form. In game: `/place feature elysium_flora:european_beech`.

To add a species, also give it shapes (below). Write one function in `tools/build_trees.py`, with the wood and leaves `variants/db/woods.yaml` in the atlas names for its genus (the atlas build stops at any other), run it (needs numpy), then `build.sh`. The script removes leaves that would decay, floating parts, and anything beyond 15 blocks from the trunk or 34 high. `gen_assets.py` prints each species' mean crown area, which goes in the atlas plant database as `crown_area`.

## Shape variants and accents

Every species is a pool of models that the generator picks from by weight, like vanilla's oak, fancy oak and leaning forms. Plain forms stay the most common: about two trees in three are plain, one in four another shape, one in twelve an accent.

- **Shapes:** list the species in `SHAPES` in `tools/build_trees.py` with three of `tall`, `broad`, `leaning`, `crooked`, `forked`, `clump`. Pick what the real tree does (conifers: tall, leaning, forked; oaks: broad, crooked, forked; shrubs: broad, leaning, clump). They reuse the species function with coordinates bent, so no new modelling.
- **Accents:** add it to `ACCENTS`: the form to start from and one or two edits.

Then run `build_trees.py --species <it>`, `gen_assets.py`, `build.sh`, and look at the models. `/place feature elysium_flora:<species>_<habit>` (or `_rare`) places one.

| Edit | What it does | Real cases |
|---|---|---|
| `depth_tone` | sunlit tops, shaded interior | any big broad crown |
| `flower_clumps` | clumps of a second leaf block over the outside | huisache, anything in yellow bloom; pass another `block` for other colours |
| `hanging_moss` | strands under the crown | bald cypress, live oak, only where Spanish moss grows |
| `dead_limbs` | the tree's own upper limbs on one side go bare and grey, ending in forked twigs | post oak, live oak, old juniper, after drought or lightning |

Also available without the accent system: thin logs for stems and branches (`Tree.path(a, b, "thin")`), a second leaf block (blossom, berries, snow, twigs: set it in a new edit and palette that block for the region), and the `leaf_tones` decorator for plain `minecraft:tree` features (below).

Rules: match the real species and region; no fantasy blocks; at most two leaf blocks per tree; two leaf colours must be clearly distinct; one or two accented species per region is plenty, and not every region needs one. Under the shader a tone on its own is faint: use a second leaf block when the accent should be noticed. Its colour may be fixed all year. Tones only show on tinted leaves (not cherry, azalea or fixed-colour mod leaves).

## Leaf tones

Every leaf block, vanilla and modded, gets a `tone` property: `0` none, `1` sun, `2` shade, `3` pale (mixin on `LeavesBlock`; 28 -> 112 states per leaf block, default 0, so existing worlds and blockstate files are unchanged). The client shifts the leaf's tint, whatever set it (vanilla, the atlas's region palettes, the season mod), so toned leaves follow seasons and regions. One leaf block with tones counts as one leaf type.

| Tone | Shift (CIE Lab) | Use |
|---|---|---|
| sun | L +14, b +22 (warmer) | sun-facing tops, outer tips, early-turning clumps |
| shade | L -22 | crown interior, north side |
| pale | L +26, chroma x0.3 | undersides (white poplar, whitebeam), frost, snow load |

Contrast floor: each tone is at least dE76 24 from the base on a leaf face (tint x 0.62, the leaf textures' mean grey); where the sRGB gamut clips, the shift grows in steps until it is. Worst case over vanilla, autumn and winter bases is about 20; a base near black can't get a darker shade. Tuning script: `tree-studies/tone.py` in the project files (same numbers as `client/ToneColors`).

Untinted leaves (cherry, azalea, fixed-colour mod leaves such as BOP maples) carry the property but show no change. For those use the decorator's `block` swap.

`elysium_flora:leaf_tones` (tree decorator) picks leaves by rule in one pass over the tree's leaves and sets a tone, swaps the block (a second leaf block for blossom, berries, snow or bare twigs; distance, persistent and waterlogged are kept), or both. Layers apply in order; a later one wins.

```json
{"type": "elysium_flora:leaf_tones", "layers": [
  {"rule": "sun_cap", "tone": "sun", "chance": 0.9},
  {"rule": "shade", "tone": "shade"},
  {"rule": "tips", "chance": 0.6, "block": {"type": "minecraft:simple_state_provider", "state": {"Name": "minecraft:flowering_azalea_leaves"}}}]}
```

| Rule | Picks | `param` |
|---|---|---|
| `sun_cap` | top of each leaf column | layers down from the top (1) |
| `underside` | bottom of each leaf column | layers up from the bottom (1) |
| `shade` | interior: all six neighbours leaves or wood | |
| `rim` | silhouette: a horizontal neighbour open | |
| `tips` | farthest from wood, in steps through leaves | outer layers (1) |
| `gradient` | dithered (4x4 Bayer) by height, top heavy | 1 = bottom heavy |
| `sunny_side` | half of the crown facing `direction` (south) | |
| `patches` | whole cells, so tones come in clumps; `chance` is per cell | cell size (3) |
| `random` | any leaf | |

`chance` (default 1) is per leaf except for `patches`. At most two leaf blocks per tree (pack rule).

Demo trees: `toned_oak` (sun cap + shade interior), `toned_aspen` (sun patches), `pale_underside_birch`, `snow_load_spruce` (pale cap), `blossom_tips_oak` (dithered sun + flowering azalea tips).

## Files

- `src/main/java/dev/elysium/flora/`: `ElysiumFlora` (registration), `ThinLogBlock`, `LeafTone`, `worldgen/`, `client/` (tone colours), `mixin/` (`LeavesBlockMixin`; `client/BlockColorsMixin`, a `@WrapMethod` on `getTintSources` so the tone lands on top of the atlas's leaf tints).
- `tools/gen_assets.py`: writes every JSON under `src/main/resources/assets` and `data` (blockstates, models, items, lang, loot, recipes, tags, test trees). Edit it, not the JSON.
- `tools/build_trees.py`: writes the signature tree templates (`data/elysium_flora/structure/tree/`) and `tools/tree_models.json`.
- `test/run.sh OLD_JAR WORK`: grows trees with an earlier jar, checks that they load and react the same with the new one, then places about 60 kinds of block on thin logs. About 35 s.
- `build.sh`: plain javac like `elysium-atlas/build.sh`; writes `../overrides/mods/elysium_flora.jar`.

## To check in game

- Signature trees: seen in a client on flat ground and on a 1:2 slope (2026-12-23). Not yet checked in natural worldgen, in Distant Horizons, for leaf decay over time, or for frame rate.
- Models and textures in a client (bark grain on horizontal arms, end grain on tips).

- Leaf tones: demo trees in a client, with the atlas tints and Ecliptic Seasons on, with Sodium, and in Distant Horizons LODs.
- Distant Horizons SeedGen draws the test trees (it runs the same feature code).
- F3 frame time in a dense stand of `alder_clump` versus vanilla oak.
