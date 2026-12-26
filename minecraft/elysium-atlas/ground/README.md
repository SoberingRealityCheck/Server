# Ground rules for the 1:1 world

One JSON file per ecoregion (RESOLVE id). Heights, distances and sizes are real metres, angles are degrees.
At 1:1 the real elevation supplies the landforms, so these files only say what lies and grows on them.
`src/main/java/dev/elysium/atlas/GroundRules.java` reads them. It uses Gson and no Minecraft types.

Plants, their height ranges and everyday soil stay in `variants/db/ecoregions`. A rule that returns no block means:
use the ecoregion's own soil.

| key | meaning |
|---|---|
| `tree_line` | `at` is [latitude, metres]; trees thin out over `blend` metres; `north`/`south` shift it by facing |
| `scree`, `rock` | slope where soil gives way to loose stone, then to bare rock: [starts, complete] |
| `soil_holds` | where satellites see plants, slopes below this many degrees keep their soil. For soft hills only: maps also call granite walls grass |
| `trees_per_chunk` | trees planted per 16 x 16 blocks in a full wood, whatever the region's own layer says; without it, that layer (often 15 to 20) or 6.5, whichever is more. Giants 2 to 3, slim conifers and aspens 6 to 8: aim for 40 to 65% shade in the survey where satellites see closed forest. Do not write exactly 6.5, which counts as not given. May be a list of [metres above sea level, trees], for woods that close up with height |
| `rocks` | `patches`: rock bodies about `size` wide with cracks about `joint` apart; `beds`: layers of `thickness`, tilted by `dip`. `stains` (with `patches`): dark streaks about `width` wide running down walls, covering about `share` |
| `alpine` | ground above the tree line; `rock_share` is bare rock even on gentle slopes |
| `snow` | summer snow that lingers: none below `from`, all shady ground at `full`; `north` lowers it on north faces |
| `wet` | ground within `distance` of water and less than `rise` above it |
| `meadow`, `bald` | open patches on gentle ground above `above`, covering `share` of it, with their own `blocks` if given |
| `slabs` | bare rock on gentler ground: fades in over 400 m above `above`, and from `min_slope` to 18 degrees steeper, where it covers `share` |
| `playa` | blocks for dry lake beds; the caller says where they are, the 1:1 generator takes bare ground that is level over 500 m |
| `water` | what lakes and rivers look like: `"glacial"` milky turquoise (glaciers feed them), `"clear"` blue (granite mountains, limestone springs), `"muddy"` brown with silt (big lowland rivers), `"black"` dark tea (peat, swamp forest); without it they are green |
| `badlands` | soft banded sediment on low, gullied hills: `gullied` is degrees steeper close up than over 250 m [starts, complete], `max_slope` the fall to 125 m away, in degrees on the steeper sides, where hills become mountains; `below` (optional) the height in metres above which there are none; layers as in `beds` |
| `facing` | tree and shrub multipliers on north and south faces steeper than `min_slope` |
| `sources`, `guesses` | where numbers come from, and which are estimated from photos |

Give the slope and facing measured over about 8 m; over one block every step is a cliff. Facing is degrees clockwise
from true north, which is up to 17 degrees off the game's north (`WorldFrame.trueNorth`).

`python3 ground/preview.py 366 37.745 -119.55 yosemite.jpg` draws the rules on real elevation, without the game.
