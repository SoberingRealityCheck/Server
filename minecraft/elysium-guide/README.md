# elysium-guide

The Field Guide: a book (craft: book + feather) that fills in as you play.

- **The spyglass:** one press of the use button raises it and the next lowers it; Options > Controls has "Spyglass: Hold" for the
  game's own way. The wheel (two fingers on a trackpad) or `=` and `-` zoom between 3x and 20x; the game's own is 10x. The last
  zoom is kept (`config/elysium_guide.properties`). `client/Scope.java`; all on the player's side.
- **Ecoregions:** standing in one for 5 seconds opens its chapter.
- **Titles:** the first time a player ever settles in an ecoregion (or a Nether biome), its name comes up on screen, once.
  The server keeps the list with the player (`elysium_guide:welcomed`). Liminalia draws the title: `client/Titles.java` and
  the `Title*Mixin`s replace its own per-biome timing, and our words for the dimensions are in the lang file.
- **Plants and animals:** hold a spyglass on one for 1.5 seconds to record it. A species recorded once counts in every
  chapter that lists it. Unrecorded species are never named; a list ends with how many of the region's own are still to be found.
- **Aiming** is forgiving: an animal counts within about 2 degrees of the crosshair beyond its own size, a plant if any
  of a bundle of rays passes through it. Grass, flowers and leaves are looked through; solid blocks hide things.
  Brackets mark what is being observed. A slip off the target, or lowering the glass for a moment, keeps the progress.
- **Any creature of any mod** can be recorded, monsters too, and so can any plant block that is no region's species: crops,
  garden flowers, water weeds, corals. They are listed with the other plants or animals of the region they were first observed in, or in the chapter
  "Everywhere" for monsters and others of no country (`Locals.everywhere`), which no region lists or counts, or "Elsewhere" for the
  sea, the End and other places without one. `unseen` in `text/creatures.yaml` names what is passed over.
- **World Alive's flat birds**, butterflies, cicadas, moths and geckos are particles that only the player's own game draws.
  `client/Critters.java` finds the one in the glass and tells the server, which checks that it could be there. World Alive
  has no interface for this, so it is read by name; if that fails, one warning is logged and the birds are passed over.
- **Hints:** below the text, a creature's page may have one line in soft italics that points at an item to give it. It never says what
  to do or what happens then; that is for the player to find out. Item names have to be the pack's, since Matcha renames many.
- Vanilla "observe X" advancements also accept an animal observed this way.
- **Pictures:** with the spyglass up, the photo key (Enter; Controls, under "Field Guide") photographs what is being observed: an animal as the ring shows it (or
  whole, if it is too near to fit), a plant framed whole. A new picture replaces the old one, and an animal's page keeps an empty frame until the first. A
  plant is also photographed by itself when first recorded. Pictures are saved on the player's own computer in
  `<game dir>/elysium-guide/`; on another one the records are there but the frames are empty.
- **Region pictures** are the guide's own, the same for everybody: `assets/elysium_guide/regions/<ecoregion id>.jpg`, taken in the 1:1 world
  with the whole pack. The viewpoints and how to replace one are in `tools/region_pictures`. A chapter without one has no frame.
- **An animal's bio** starts with one line and grows as the player keeps watching: where it lives once seen in such a
  place, when it is about once seen at that hour and season. `studies.json` has the conditions and the sentences. Small
  drawings beside the photograph are faint for what is still missing. The last part is watching the
  animal feed on its plant, which `../elysium-forage` supplies through `Study.feeds` and `Study.onLearned`.
  Plants under `also` are extras: a sentence and a drawing once seen, never counted as missing. The sentence says what the
  animal eats, and stops short of what a player can make of it.
- Records are saved with the player on the server and survive death. Recording does not require carrying the book.

## The book on screen

It uses the map's own cover, paper, bookmarks and arrows (`../elysium-map`, a dependency), so the two look like a pair, and it is sized
to the window as the map is. Everything drawn on the paper besides text is pencil: `tools/draw_lines.py` draws the lines and dots
(`lines.png`), `tools/draw_hints.py` the small drawings (`hints.png`). Each line is picked by a seed, so no two headings match.

- **Bookmarks** on the right edge: contents, all records, the workshop once it has a page, and the chapter for where the player stands.
- **Getting about:** the corner arrows, Left/Right or Page Up/Down turn to the next chapter, species, machine or recipe. The line at the
  foot, a right click or Backspace go one step up. Lists have a scroll line that can be dragged. The book reopens where it was left.
- **All records** lists every species recorded anywhere. Typing narrows it, there and in the workshop; typing on the contents starts it.
- **A red dot** marks a species recorded since its page was last looked at (`client/Unread.java`, kept beside the pictures). The dots
  behind an animal's name are the parts of its bio, dark once learned.
- **What is missing:** under a chapter's list, one faint mark for each species still to find: the shape of its kind
  (`kinds.json`), after a darker drawing of where to look (cattails for the water's edge, waves, a cave, the moon, or a far herd
  for a rare scene; trees, grass, a cactus or rocks for an animal of one kind of ground; none for other dry land). No words, on purpose.
- **The line under a heading or chapter** is dark as far as that part of the guide is filled in.
- **A chapter's percentage** (`Guide.Chapter.percent`) is the share of its entries recorded. 100% is all of them.
- **Rewards:** other mods add what a chapter gives at a percentage with `Guide.reward`, and hand it out themselves.
  It hangs on the chapter's line at that point, an outline until the line is dark that far.
- **A species** takes both pages. Left: the photograph, the drawings of its bio, and under them the ring of the year and the items the
  animal is drawn to (`item` in `text/creatures.yaml`), without a word on what they mean. Right: its article and
  what is true of it in this region. The page scrolls in a small window.
- **Articles** are the facts a species shares everywhere: `articles/animals` and `articles/plants`, one paragraph to a line, written
  from its Wikipedia page. `python3 tools/gen_articles.py` packs them. The regional part is `text` in `../elysium-fauna/regions/<eco>.yaml`
  for animals and in `text/<eco>.yaml` for plants. Only Canyon Country (429) and the Southern Rockies (353) have both so far; other species show the regional text alone.
- **The ring of the year** (`client/Wheel`): midwinter at the top, midsummer at the foot, a stroke in the color of the season for each
  solar term, as long as the animal is common then, a dot for today. Nothing says so in words. Animals that stay have one where the
  region has four seasons, from the rows of `../seasonal-spawns`. In a chapter's list of what is missing, an animal that is away is drawn fainter.
- Text that does not fit is set one size smaller.

## The workshop chapter

Recipes the vanilla recipe book has no page for (Create's machines, the smithing table, mail orders), and those of the three stations of
`../elysium-crafting`, which only show at the station itself.

- **A machine's page** opens when the player rests their eyes on it for half a second (12 blocks, 64 through a spyglass,
  nothing in the way) or holds it as an item. **A smithing template's page** opens when they first hold the template.
  Most of Matcha's upgrades need no template: those are on the smithing table's page.
- **The stations** (Engineering Bench, Aviation Station, Mech Workshop) list what their own recipe books hold, under the same pages. A new
  recipe that a mod gives to a station shows up here by itself. One recipe stands for all sixteen colors.
- **The mailbox** lists what the mail services send back for a parcel, by service. A service hidden in Envelope's tag stays out.
- **A recipe is listed** once the player has held something for every ingredient, and only the alternatives they have
  held are named. A step-by-step assembly also needs every machine in it to be known. A fluid counts as held in a bucket
  or bottle, or once a listed recipe makes it.
- Recipes are read from the running server's files (`Workshop.java`), so datapacks that change Create or Matcha need
  nothing here, and Create is not a dependency.
- `src/main/resources/elysium_guide/workshop.json` names the machines, in the book's order, and which recipe types each
  does (for a station `elysium_crafting:<page>`, for the mail the address). The words are in the lang file: `text.<page>` for a machine, `kind.<type>` for a heading. To add a machine, add
  both. Shafts, belts, depots, basins and casings open nothing on purpose.
- What a player has held and seen is saved with them on the server. The client asks for the pages when the book opens.

Left out: dyeing armor and cloaks, painting supplies and other things made at an ordinary crafting table; brewing in a basin, copying and dyeing, which Create does in code, without a recipe file that says what goes in.

## Adding content

Chapters come from `text/<ecoregion id>.yaml`, or for a region without a page yet, from `text/regions.yaml`. A chapter
lists the species its page names and then every other plant the database grows there, with its words from
`text/plants.yaml`. Creatures have a page each in `text/creatures.yaml`, for wherever a region's page says nothing of them.

Plants must be in `elysium-atlas/variants/db/plants`; animals are
entity ids. Each region's own animals, with their names and texts, come from `elysium_fauna` (`Locals.java`) and replace
the plain animal automatically. Its older skins do so too, with `text/animal_skins.yaml`
where the region's page does not describe them. Then:

    python3 tools/gen_guide.py   # --sync first copies new pages from the project folder
    ./build.sh                   # needs Java 25 and MC_CP, see the script

The generator exits with an error if a plant that grows in North America has no text or an ecoregion no chapter.
`python3 tools/check_creatures.py <mods folder> <client jar>` does the same for creatures: run it after adding a mod.
`test/Audit.java` puts every creature, plant block and plant of a region in front of the spyglass in the running game.

The generator also lists species it left out because the plant database does not have them yet.
`--also <branch>` adds plants from region work that is not merged yet (the committed data includes PRs 73, 78 and
79 that way). Text was checked against web sources, mostly search summaries: see `sources/`.

## Known limits

- Plants are recognised by their blocks, so a player-built copy counts, and two species built from the same blocks in
  one region (bur and white oak; blue grama and buffalograss) are recorded one after the other.
- Trees without their wood in view range are matched by leaves alone.
