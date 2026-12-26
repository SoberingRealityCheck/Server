# elysium-guide

The Field Guide: a book (craft: book + feather) that fills in as you play.

- **Ecoregions:** standing in one for 5 seconds opens its chapter.
- **Titles:** the first time a player ever settles in an ecoregion (or a Nether biome), its name comes up on screen, once.
  The server keeps the list with the player (`elysium_guide:welcomed`). Liminalia draws the title: `client/Titles.java` and
  the `Title*Mixin`s replace its own per-biome timing, and our words for the dimensions are in the lang file.
- **Plants and animals:** hold a spyglass on one for 1.5 seconds to record it. A species recorded once counts in every
  chapter that lists it. Unrecorded species are never named; each list shows a count such as 2/4.
- **Aiming** is forgiving: an animal counts within about 2 degrees of the crosshair beyond its own size, a plant if any
  of a bundle of rays passes through it. Grass, flowers and leaves are looked through; solid blocks hide things.
  Brackets mark what is being observed. A slip off the target, or lowering the glass for a moment, keeps the progress.
- **Any animal of any mod** can be recorded. One with no page is listed under "Also seen" where it was first observed.
- Vanilla "observe X" advancements also accept an animal observed this way.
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
