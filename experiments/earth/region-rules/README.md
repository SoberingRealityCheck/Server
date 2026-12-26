# Region rules for the 1:1 world

Rock and slope rules for ecoregions 327, 343, 344, 377, 388, 392, 395, 402 and
426, for an AreaRule keyed by ecoregion. Real elevation gives the shape. These
rules say what the ground is made of. Soil and plants stay in
`minecraft/elysium-atlas/variants/db/ecoregions`.

A pair `[lo, hi]` is a range to draw from with seeded noise over about 100 m,
never one fixed value. Lengths are metres, which are blocks at 1:1.

| key | meaning |
|---|---|
| `rock.blocks` | block and weight |
| `rock.streak_m` | width of vertical streaks down a face |
| `rock.bed_m`, `rock.dip_deg` | thickness and tilt of beds across a face |
| `bare_deg` | slope where soil gives way to rock; draw the threshold per patch |
| `talus` | loose rock between these slopes, on this share of the ground |
| `cliff_scrub` | green patches on rock, thinning to none `fades_above_m` over the foot |
| `level_rock` | bare rock on near-level ground |
| `ledges` | beds that stand out as steps, at the same altitude round a hill |

What the 15 m per block work showed:

- Blocks on one face must be close in lightness. Diorite with calcite or
  granite rendered as hard stripes. Hue comes from the Illuminate grade.
- Vertical streaks plus broken beds look like rock. Unbroken level beds look
  like stripes, except where the real rock is level (392, 402).
- One painter per column. A second rock pass hid the first one's scrub.
- Fill caves that break through a cliff face, or they show as black holes.
- Scattered shrubs turn far terrain solid green. In deserts, gather plants in
  stands and leave the ground between them bare.
- Pale rock turns blue in shade if the region's grade is cool, so check the
  grade before changing the blocks.

The numbers are read from photos and general geology, not measured. `status`
says which mixes have been seen in game. Slopes need tuning on real tiles.
