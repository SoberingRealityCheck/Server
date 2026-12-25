# elysium-guide

The Field Guide: a book (craft: book + feather) that fills in as you play.

- **Ecoregions:** standing in one for 5 seconds opens its chapter.
- **Plants and animals:** hold a spyglass on one for 2 seconds to record it. A species recorded once counts in every
  chapter that lists it. Unrecorded species are never named; each list shows a count such as 2/4.
- **Pictures:** field photographs taken on the player's own computer, saved in `<game dir>/elysium-guide/`. On another
  computer the records are there but the photos are not until you look again.
- Records are saved with the player on the server and survive death. Recording does not require carrying the book.

## Adding content

Chapters come from `text/<ecoregion id>.yaml`. Plants must be in `elysium-atlas/variants/db/plants`; animals are
entity ids. `elysium_fauna`'s regional skins replace the plain animal automatically, with `text/animal_skins.yaml`
where the region's page does not describe them. Then:

    python3 tools/gen_guide.py   # --sync first copies new pages from the project folder
    ./build.sh                   # needs Java 25 and MC_CP, see the script

The generator lists species it left out because the plant database does not have them yet.
`--also <branch>` adds plants from region work that is not merged yet (the committed data includes PRs 73, 78 and
79 that way). Text was checked against web sources, mostly search summaries: see `sources/`.

## Known limits

- Plants are recognised by their blocks, so a player-built copy counts, and two species built from the same blocks in
  one region (bur and white oak; blue grama and buffalograss) are recorded one after the other.
- Trees without their wood in view range are matched by leaves alone.
