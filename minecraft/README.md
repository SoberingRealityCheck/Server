# Minecraft

## Current server

| | |
|---|---|
| Version | 26.2 |
| Loader | Fabric |
| Port | 25565/TCP |
| Profile | Elysium |

Terralith/Tectonic worldgen, Distant Horizons LOD rendering, roads
between villages (RoadWeaver), performance and QOL mods, layered under
the Matcha Flavoured datapack. Full contents: `MODLIST.md` (generated -- see below).

## How the pack works

`pack.yaml` is the source of truth. `build.py` compiles it into
`dist/pack.mrpack`, a [Modrinth
modpack](https://support.modrinth.com/en/articles/8802351-modrinth-modpack-format-mrpack):
a zip containing `modrinth.index.json` plus anything in `overrides/`.

That one artifact serves both sides. Each entry in `pack.yaml` declares
where it belongs:

| `env` | Server installs it | Client installs it |
|---|---|---|
| `both` | yes | yes |
| `server` | yes | no |
| `client` | no | yes |

The server reads the pack via `MODRINTH_MODPACK` and installs only what
is marked server-side. Players import the same file into a launcher and
get only the client-side set. This replaces the old
`mods/server` + `mods/client` split, where shared mods were listed twice
and client mods were documented-but-manual.

Most mods are downloaded from their pinned URLs. An entry with
`local_file` instead uses a SHA-512-verified JAR under `overrides/`, so a
personal build can ship a locally patched mod without also installing the
upstream copy.

### Building

```bash
./build.py               # writes dist/pack.mrpack and MODLIST.md
./build.py --check       # verify hashes, write nothing
./build.py --check-deps  # verify mod dependencies per side
./build.py --check-env   # verify each mod is on the sides upstream requires
./build.py --offline     # build from cache, no network
./build.py --clean       # drop the download cache
./build.py --resolve SLUG  # print an updated block for a Modrinth project
```

### Datapacks and sides

A server reads datapacks from `world/datapacks/`, and for a pure
datapack that is enough: recipes, loot tables, worldgen and advancements
reach multiplayer players as ordinary game state.

A singleplayer world never reads that folder. `build.py` therefore also
gives clients a copy of every datapack (and the ones in
`server-overrides/world/datapacks/`) under `global_packs/`, which the
Global Packs mod loads into every world, above mod data. This includes
worlds made before the mod was installed, and Matcha does not remove
cleanly: it sets gamerules and adds items. Back up a world first.

The exception is a pack that ships **data and assets in one zip**. The
server reads `data/`, the client reads `assets/` -- and textures and
lang strings are not networked. Without the client half the player sees
missing textures and raw translation keys. Mark those with:

```yaml
    resourcepack: true
```

Matcha Flavoured is one of these.

Some authors ship the resource pack as a separate download instead of
one combined zip (Matcha did from 1.12). For those, make `resourcepack`
a block with its own `file`, `url` and `sha512` rather than `true`. The
server pushes that file and installs the datapack zip as usual.

The client half is **not** shipped inside the `.mrpack`. A `.mrpack` can
place a file in `resourcepacks/` but cannot enable it, which would leave
every player a manual toggle to discover. Instead the server pushes it:
`build.py` writes `dist/resourcepack.env` with the pack's URL and SHA1,
`docker-compose.yml` loads that as an `env_file`, and Minecraft prompts
each client on join.

Both values are derived from the same pinned entry the server installs,
so the pushed pack cannot drift from the installed data. The file is
regenerated on every build and cleared when no datapack is flagged, so a
removed pack stops being pushed.

Only one datapack may set the flag -- `server.properties` holds a single
resource-pack URL, and `build.py` rejects a second rather than silently
choosing.

Declining the download leaves a player with untextured items rather than
kicking them. Set `MC_RESOURCE_PACK_ENFORCE=true` in `.env` to require
it instead; that guarantees everyone sees the same game at the cost of
locking out anyone whose download fails.

### HUD and map settings

All client side. The pack sets none of these, so each player tunes their own.

- **Hotbar / health / hunger:** AutoHUD. Options -> Mod Menu -> AutoHUD
  (it uses YACL). Each HUD part has its own hide delay and fade.
- **Crosshair:** Dynamic Crosshair. Same place.
- **Maps:** Elysium Map. Craft an atlas (a book and a compass), then use it
  or press M while carrying it. It draws the land around you without any
  map items, and everyone on the server shares what they have explored.

### Known issue: shaders + Distant Horizons

**Symptom.** With shaders enabled, distant terrain renders as vertical
smears, the world looks inside-out, and geometry that should be hidden
draws over everything. The minimap looks normal, which is the tell that
the world data is fine and only rendering is broken.

**Fix, in the moment.** Force Iris to rebuild its render targets:

- Drag the window edge a few pixels and drag it back, **or**
- Toggle shaders off and on again from Video Settings

Either works immediately. It comes back on relaunch or sometimes after
alt-tabbing, and the same fix applies again.

**Why.** At pipeline init, DH's LOD pass ends up bound to framebuffer
dimensions that do not match the real drawing surface, so LOD geometry
rasterises at the wrong scale. Both workarounds force a rebuild at the
correct size. It is an upstream Iris/DH bug, not a pack
misconfiguration -- do not go changing DH settings to chase it.

macOS is especially prone: on a Retina display the window size and
backing pixel size differ by 2x, and Iris additionally force-disables
instanced rendering on macOS when Sodium is present.

Trying fullscreen at launch is worth a shot -- if the surface never
resizes after init, the bad path may not trigger.

**Also expected, and not a bug:** under Iris, distant LODs render
untextured. DH 3.2.0's LOD textures apply only to base DH rendering.
Shaders and maximum distant-terrain fidelity are partly at odds; pick
whichever you want more.

### Dependency checking

`--check-deps` opens every jar, reads its real `fabric.mod.json`, and
resolves the same constraints Fabric evaluates at launch -- including
the modules nested inside Fabric API, which mods commonly depend on
directly.

It checks the client and server sets **separately**, because they get
different subsets. A mod marked `server` that should be `both` leaves
its dependents unsatisfied on the client, and that only surfaces when a
player launches the game. This catches it at build time.

Output is one of `CONFLICT` (present but wrong version), `MISSING` (not
in that side's set), `BREAKS` (a mod declares hard incompatibility with
something present), or `unchecked` (a version range in a syntax the
checker does not parse -- reported rather than silently passed).

Two things this got wrong early on, both worth remembering:

- **Version components.** Minecraft mods routinely use four
  (`26.2.0.9`). Truncating to three made every `26.2.0.x` compare equal,
  so `>=26.2.0.6` silently passed against `26.2.0.2`.
- **`breaks` is a separate field from `depends`.** Reading only the
  latter missed "World Map is incompatible with Minimap `<26.4.0`"
  entirely -- a constraint that stops the game from starting.

CI runs this on every push and PR.

### Side checking

`--check-deps` has a blind spot it cannot close: it verifies that every
mod *present* has its dependencies satisfied. A mod wrongly marked
`server` is simply absent from the client set, so it declares nothing
and violates nothing. Fabric starts happily. Players just find that a
feature does nothing, with no error anywhere to explain why.

`--check-env` closes it from the other direction. Modrinth publishes
each project's `client_side` and `server_side` requirement, and this
compares that against the `env` in `pack.yaml`:

- **MISSING** -- upstream marks a side `required`, our `env` excludes it.
  Players silently lose the feature. This is the case that bit us with
  Easy Shulker Boxes and Bundle Upgrade.
- **EXTRA** -- upstream marks a side `unsupported`, our `env` ships it
  there anyway. Usually harmless, occasionally a crash.

`optional` never forces anything, so a mod that works on both sides is
free to be `client`, `server`, or `both`.

Upstream metadata is author-maintained and occasionally wrong. To
deviate deliberately, record why:

```yaml
    env_override: "ships client-side too, upstream metadata is stale"
```

That silences the check for that entry and leaves the reasoning in the
manifest rather than in someone's memory.

CI runs this on every push and PR. It calls the Modrinth API, so an
upstream outage will fail the run -- an accepted trade, since a
client-less mod is far more expensive to discover than a re-run.

Requires [uv](https://docs.astral.sh/uv/). `build.py` is a uv script (PEP
723 inline metadata) -- uv installs PyYAML into an isolated env on first
run, no venv or pip install needed. If `./build.py` isn't executable,
run `uv run build.py` instead.

`build.py` downloads each artifact once (cached in `.cache/`, keyed by
hash) to verify its pinned sha512 and derive the sha1 and byte size the
format requires. A hash mismatch fails the build -- so an upstream file
that changed under a pinned URL gets caught here rather than on the
server.

`MODLIST.md` is regenerated on every build. Do not edit it by hand;
edit `pack.yaml`.

### Pinning the loader version

`loader_version: "latest"` makes `build.py` resolve the newest stable
Fabric Loader at build time and print what it picked. Copy that value
into `pack.yaml` for reproducible builds -- otherwise two builds a month
apart can produce different packs from identical source.

### overrides/

Files here are copied verbatim into the instance, at the same relative
path, on both sides. Use it for mod configs you want consistent across
players. Currently empty.

`client-overrides/` works the same way but only players get it. It holds
only `resourcepacks/Better_Night_v1.8_elysium.zip` (see Resource packs).
Configs stay out of it on purpose. A launcher can re-apply override files
on a pack update and wipe a player's own tweaks. So the shader settings
below live in this README and are not shipped.

### local-mods/

Each folder here is the source of a small mod that `build.py` zips into a
jar and puts in the pack. Which side gets it comes from `environment` in
its `fabric.mod.json`. Use it for data that a mod reads, so players get it
with no setting to turn on. A resource pack would be a toggle to find.

`elysium-ambience` is data for AmbientSounds. It has three rules and two overrides:

- `leaf-wind`: wind in leaves near trees on the surface. Quiet in clear
  weather (0.2), louder in rain and storms (0.45).
- `river`: a stream sound in river biomes when water is nearby (0.35).
  The two audio files are copied from the Dynamic Surroundings Sounds
  Pack (GPL-3.0). That pack only plays its own river sound when a
  salmon makes noise, so this rule fills the gap. Hack: it keys on the
  river biome tags, not on flowing water, because AmbientSounds can't
  tell flowing water from still. Streams outside river biomes stay silent.

- `ruins`: no sounds, but mutes the other beds by 80% in `ruined_city` and
  `drowned_city`, so the cities are eerily quiet.
- `ocean` (override): AmbientSounds' own ocean bed with rivers and streams
  taken out of its biome list, so waves no longer play on a river.
- `rain` (override): AmbientSounds' own rain loop, with no sounds. Cool
  Rain already plays rain that matches the surface, so two rain beds
  stacked. The rule keeps its `mute` so birds and wind still duck in
  rain. Hack: this replaces the jar's file and relies on the local mod
  loading after AmbientSounds (`suggests` orders it). `storm.close` and
  `storm.away` still play their recorded storm beds, which likely have
  rain in them. Left alone for the thunder.

Untested in game. The river volume and region are guesses. So is the empty
`rain` rule. If rain still doubles up, the override is not winning.

### elysium-melodies/

A client fix for Immersive Melodies: once a tune had played, quitting hung for about 18 seconds and wrote a crash report,
because the thread that times the notes never ended. Remove it together with that mod. `build.sh` writes
`client-overrides/mods/elysium_melodies.jar`.

What else we change in the two cozy mods (Joy of Painting, Immersive Melodies):

- World datapack `z-painting` keeps 16 of the painting mod's recipes, one per canvas size, and hides the other ways to join
  canvases and all glass canvases.
- World datapack `z-music` keeps 20 folk and classical tunes. Players can still upload their own MIDI files.
- World datapack `z-warding-fix` replaces one Matcha predicate so armor stands in copper armor no longer draw Warding (they made a loud sound every second, and full Warding destroyed them). Mobs in copper armor still draw it.
- `overrides/config/immersive_melodies.json` stops monsters from carrying instruments.
- They are two datapacks on purpose. A pack's `filter` applies every path rule to every namespace it names, so in one pack
  the rule for canvas recipes also removed the instruments. Each has a file under `data/`, because Global Packs skips a
  datapack without that folder in single player.

### elysium-fences/

A small partner to Diagonal Fences (both sides):

- Every fence joins diagonally, with no switch (Clay, 2026-12-30). Diagonal Fences alone only looks at fences a player places.
  `Joining` goes over fences as their land loads (old and generated ones, chunks and 1:1 cubes) and at the end of any tick in
  which one is set or has a neighbour change. Loading writes straight into the section and does not count as an edit.
- A fence without a diagonal rail is the ordinary block, so it keeps the snow round its post. One with a rail has no snow property.
  With it the diagonal fences would be 189,000 block states instead of 21,000, measured at 100 MB more memory in the client and
  in the server. Clay (2026-12-30): not worth it. It would also need their shapes shared between woods, or the game starts five
  minutes slower (0c700ffff has both).
- The 1:1 engine meshes cubes itself and left out snow lying in the same block as a fence, wall or plant. `CubeMesherMixin` draws it.
- Diagonal Fences only accepts fences with vanilla's five properties. Wilder Wild adds a sixth to every fence, the snow, so on its
  own the mod does nothing in our pack and says nothing about it. A mixin leaves that property out of the count.
- With Diagonal Fences gone, saved diagonal fences load as the ordinary fence of the same wood. Never take both out at once.

`build.sh` writes `overrides/mods/elysium_fences.jar`. `test/run.sh` checks standing fences, new ones and the removal in a flat
world, `test/cubes.sh` the same on the 1:1 world's cubes.

### elysium-soundscape/

Our own client mod for the small sounds between the big ones. Nothing in the
other sound mods covered the ruined cities.

- In `ruined_city` and `drowned_city`: timber cracks, steel shifts, loose
  things knocking, rubble falls and faint wind resonating through empty
  frames, from the buildings around
  you, with one or two quieter echoes, and dust shaken from overhangs.
  Night brings more steel noise; under a roof the timber takes over.
- In dry biomes under open sky: a sand gust now and then, coloured by the
  ground it crosses.
- Cities are meant to be eerily quiet: about one faint sound every half minute.
- Every voice has its own random clock, and busy and quiet spells last one
  to four minutes. Numbers are at the top of `Ruins.java` and in `Grit.java`.
- No sound may pass for a human voice (Clay's rule).
- The sounds are synthesised by `tools/make_sounds.py`, no samples.
- Test outside the atlas: `-Delysium.soundscape.force=ruins` (or `arid`) and
  `-Delysium.soundscape.log=true`.
- `build.sh` writes `client-overrides/mods/elysium_soundscape.jar`.

Wind growing with height is Living Wind's job: our copy of its config moves
the top of its altitude ramp from y 192 (+35%) to y 384 (+80%).

### dh-patches/emissive-lod/

A mixin patch for Distant Horizons 3.5.0. Source is in `dh-patches/emissive-lod/`.
The built jar is checked in at `overrides/mods/elysium-dh-emissive.jar`, so
both sides get it. `build.py` does not build it. Rebuild with
`dh-patches/emissive-lod/build.sh` (plain javac, no gradle).

**Problem.** DH merges 2x2 columns into one LOD column and keeps the
winning block's full light. Air never votes. So a lantern hanging over
open air wins its slice and grows into a full-bright plate at every
detail level. Under shaders it is worse. Complementary gives the
ILLUMINATED and LAVA materials a flat glow that ignores light level, so
scaling light alone would change nothing.

**Fix.** Two hooks.

- When DH builds a lower detail level, the block's own emission shrinks
  with how much of the 2x2 it fills. Light that spread in from neighbours
  is left alone. A fully covered 2x2 (lava lake, glowstone wall) is
  unchanged.
- Client only. When the light is under half the block's emission, the
  render data drops the ILLUMINATED or LAVA material, so shaders stop
  glowing it.

Run `java -cp dh-patches/emissive-lod/.build/classes elysium.dhemissive.EmissiveFalloff`
to see the curve. Light by detail level, emission 15:

| level | lone in air | 2x2 cluster | half row | lava lake |
|------:|------------:|------------:|---------:|----------:|
| 1 | 7 | 15 | 11 | 15 |
| 2 | 0 | 7 | 7 | 15 |
| 3 | 0 | 0 | 3 | 15 |

Hack: the sqrt curve is a guess. It leans dim on purpose. Tune it in
`EmissiveFalloff.java`.

**Mac crash workarounds.** The same jar carries two client mixins that act
only on macOS and have nothing to do with emissive light:

- `MacGenericRenderMixin`: DH 3.5.0 crashes its renderer when it draws generic
  objects (beacons, clouds) on a Mac. They are skipped, as in 3.3.2.
- `MacSsaoMixin`: DH's SSAO shader does not compile under GLA. The pass is
  skipped, whatever `enableSsao` says.

**Limits.**

- Untested in game. It compiles and the target methods and local names
  match the 3.5.0 jar. Nothing has run it under Knot. Check the log for a
  Mixin error on first launch.
- Tied to DH 3.5.0. `fabric.mod.json` requires exactly that version, so a
  DH bump stops the game at launch. Re-check the targets, rebuild, then
  change the version.
- DH keeps lower detail levels in its SQLite cache, on the server and on
  each client. Existing worlds keep the old bright LODs until that
  database is deleted or the area is regenerated. New and changed chunks
  use the patch. I have not checked where DH stores that database for
  this pack, so find it before promising anyone a clean wipe.

### seasonal-spawns/

A small mod, in every copy of the pack so that single-player follows the same rules. Animals (land, insects, bats, fish and other
water animals, not monsters) spawn at different rates by season and by
biome, from plain text rule files. A second setting gives each
player a cap on how many land animals their area holds, by biome and
season (`capacity.rules`). Needs Ecliptic Seasons for the calendar and works
with Respawning Animals. Land animals come as rare, dense herds (`density.properties`).

- Source and docs: `seasonal-spawns/`. Start with its `README.md`.
- The rules you edit: `overrides/config/elysium-seasonal-spawns/*.rules`.
  Every rule has a reason, a confidence label and sources.
- Why each animal has its numbers, with real range and seasonal
  behaviour: `seasonal-spawns/ANIMALS.md`.
- The built jar is checked in at `overrides/mods/elysium-seasonal-spawns.jar`
  so servers and players both get it. `build.py` does not build it. Rebuild with
  `seasonal-spawns/build.sh` (plain javac, needs Java 25). Changing a
  `.rules` file does not need a rebuild.
- Check the rules without a game: `seasonal-spawns/build.sh test` prints
  every rule as a table and reports mistakes as `file:line: message`.
- In game: `/seasonalspawns here`, `sample`, `animals`, `stats`, `audit`, `reload`.

The chances can only lower a spawn rate. The cap (`capacity.rules`) is what
changes how many animals an area holds, and it is a ceiling: where the land
cannot hold that many anyway, the count stays lower. Read the "What it does,
and what it does not" section of its README before tuning. A fake-player
test tool is in `seasonal-spawns/dev/`. It is not part of the pack.

### elysium-atlas/

A server-side mod that makes a new world follow a baked atlas of the real globe (elevation,
coasts, relief, surface biomes, rivers and lakes) by feeding it into Tectonic. Vertical slice.

- Source, docs and the atlas bake script: `elysium-atlas/`. Start with its `README.md`.
- The built jar is checked in at `server-overrides/mods/elysium_atlas.jar`. `build.py` does not
  build it. Rebuild with `elysium-atlas/build.sh` (plain javac, needs Java 25).
- Inert on the current world: it only acts when `server.properties` has
  `level-type=elysium_atlas\:globe`. Otherwise Tectonic runs unchanged.
- An atlas world also needs the atlas data in `config/elysium_atlas/` (not in this repo) and
  `"max_y": 576` in `config/tectonic.json`. Set both only for the new world; see the mod's README.
- In game: `/atlas here`, `goto`, `probe`.

### elysium-flora/

Thin logs (6 px, six-way connected) for the vanilla woods, craftable 1:1 from logs, plus a trunk placer and
tree decorators for thin-trunk trees. Client + server.

- Source and docs: `elysium-flora/`. Start with its `README.md`.
- Rebuild with `elysium-flora/build.sh` (plain javac, needs Java 25). Writes `overrides/mods/elysium_flora.jar`.
  Not built yet: see its README.

### elysium-combat/

Spear jabs worth using, halberds that sweep all round, pole vaulting, and melee blows that reach a mob through grass and leaves.

- Rules, numbers and the build: `elysium-combat/README.md`. Writes `overrides/mods/elysium_combat.jar`.

### elysium-striders/

Striders as tall, calm beasts of burden that wade the lava, cooled with a charm of silver and lapis. Client + server.

- Rules, model, sounds and the build: `elysium-striders/README.md`. Writes `overrides/mods/elysium_striders.jar`.

### elysium-armor/

Our own shapes for Matcha's armor sets, with cloth that takes dye like leather. Client + server.

- Source, how a set is drawn, and the build: `elysium-armor/README.md`. Writes `overrides/mods/elysium_armor.jar`.

### elysium-crafting/

Three stations for Create's recipes, out of the crafting table (Engineering Bench, Aviation Station, Mech Workshop), and a recipe book that offers the variants you can make.
Client + server.

- Source, how a mod adds its recipes, and the build: `elysium-crafting/README.md`. Writes `overrides/mods/elysium_crafting.jar`.
- `tools/recipe_check.py MODS_DIR PACKS_DIR` lists crafting recipes that hide each other. The `z-recipe-fixes` world datapack holds
  our fixes for other people's: 4 recipes that were hidden, 65 slab recipes that were there twice, Matcha's fried egg, and
  Matcha's "Three in One?" advancement.

### elysium-mail/

Mail by pigeon: our port of Envelope (GPL-3.0) to 26.2 and the 1:1 world. Mod id `envelope`. Client + server.

- Source, changes and tests: `elysium-mail/README.md`. No trip takes longer than about 20 minutes; both numbers are settings.
- Rebuild with `elysium-mail/build.sh` (plain javac, needs Java 25). Writes `overrides/mods/elysium_mail.jar`.

### elysium-pigeons/

Small flocks of pigeons on the rooftops of the ruined cities: the towns of the 1:1 world, or the atlas city biomes
(`ruined_city`, `drowned_city`) elsewhere. Client + server.

- A pigeon is Birds and Flocks' cloud dove (flight, flocking, flying off from anyone who walks up) with its own entity id and the
  look, voice, sitting and seed eating of Envelope's pigeon. GPL-3.0 because of that part.
- Rarity is set by the constants at the top of `CitySpawner.java`: every 10 s a player has a 1 in 4 chance of a new
  flock of 2-4, up to 6 birds within 96 blocks. 95% of flocks go on open roofs at least 12 blocks above the street.
  Pigeons with no player within 128 blocks are removed.
- Hand-fed seeds win one over, one time in four (`Befriending.java`): it becomes the mail mod's pigeon in the same color.
- Rebuild with `elysium-pigeons/build.sh` (plain javac, needs Java 25) after `elysium-mail/build.sh`. Writes
  `overrides/mods/elysium_pigeons.jar`. Depends on Birds and Flocks 0.1.7 exactly.
- Perched birds coo now and then and flying birds flap (`PigeonSounds.java`; sources in `CREDITS.md`).

### elysium-advancements/

The "Elysium" advancement tab (gliding, birdwatching, ruins, regions). Data only, no code. Client + server.

- Source and docs: `elysium-advancements/`. Start with its `README.md`.
- Rebuild with `python3 elysium-advancements/build.py`. Writes `overrides/mods/elysium_advancements.jar`.

### Resource packs

Resource packs declared in `pack.yaml` are installed for clients under
`resourcepacks/`, but launchers cannot enable them automatically.

**Better Night** (v1.8, by SumYuzuGirl) replaces the vanilla sky, star
and cloud core shaders: pixel-art stars, constellations, aurora,
shooting stars and a reworked moon. Look at a named star through a
spyglass and its name appears. It is a vanilla resource pack, so it
needs no mod, but any Iris shaderpack replaces the sky and hides it:
it only shows with shaders off. It ships from
`client-overrides/resourcepacks/` because its Modrinth page
(`better-night-sumyuzugirl`) was still in review on 2026-12-22. Move it
to a pinned `resourcepacks:` entry in `pack.yaml` once that page is live.

Our copy changes one line from the author's zip: `TERRAIN_ENABLED =
false` in `assets/better_night/shaders/include/config.glsl`. That
setting draws procedural fake hills in the sky to replace fog. In this
pack the horizon is real terrain from Distant Horizons and the atlas,
so the fake hills would not match it. Custom stars and constellations
go in `custom.glsl`; the author's `star_maker.html` in the same folder
is an editor for them. `STAR_SEED` in `config.glsl` sets everyone's sky.

`server-overrides/` works the same way but only the server gets it.

**elysium-glyphs** (`client-overrides/global_packs/required_resources/`)
Icons as characters of the game's font, so tooltips and messages of any mod of
ours can show a picture instead of a sentence. Drawn and listed by
`tools/glyphs.py`.

**elysium-river-birds** (`client-overrides/global_packs/required_resources/`)
replaces two of World Alive's bird files and the volume of Naturalist's duck.
World Alive draws its birds on the player's side, about 50 at once
(`maxBirds`), so none of the spawn rules on the server reach them. It lists
seagulls for every river, and where nothing else lives, as in dry country,
ducks and gulls fill all 50 places. Ours keep gulls to beaches and salt
water, make ducks occasional small groups (`spawnChance`, `maxCount`), and
make calls rarer (`songChance`, a chance each tick) and quieter. `soundRange`
does nothing in 26.2: the game takes the reach, 16 blocks, from
`sounds.json`. A file replaces the mod's whole file, so compare them when
World Alive is updated.

### Structure rarity

Distant Horizons shows a village from kilometres away, so surface structures
are spaced wider than vanilla. The `z-structure-rarity` world datapack is
generated by `tools/structure_rarity.py`; change the tiers there, not the JSON.
Density falls by the factor squared: tall landmarks 1.5x spacing, medium sites
1.35x, the abbey and Tidal Towns 1.25x, small trail sites 1.2x. Underground,
Nether and End sets and strongholds are unchanged. Land villages are unchanged
too: atlas regional biomes already keep them far apart, and 1.4x spacing moved
the median nearest one from 7 km to 33 km. Only new chunks are affected.

### RoadWeaver (roads between villages)

Server-only. Players install nothing and get no road map screen.

RoadWeaver has no 26.x build upstream, so the jar comes from
[rw-26-port](https://github.com/SoberingRealityCheck/rw-26-port), an
unofficial server-only port of RoadWeaver 2.3.1 (MIT, credits in its
NOTICE). It has no client code. When upstream ships a 26.x release, swap
the `pack.yaml` entry to that jar and drop the port.

What it does: at world creation it scans around spawn, finds villages,
and plans roads. After that it plans more as chunks generate, and lays
the roads down in those chunks. Roads appear **only in chunks generated
after the mod is installed**. Terrain players already explored stays as it
was. Run Chunksmith (see `CHUNKY.md`) on a new world so the cost is paid up
front.

Config is `server-overrides/config/roadweaver/roadweaver.json`. The one
change from the mod's default: the village whitelist also includes
`terralith:fortified_village`. The default only matches
`#minecraft:village`, and most villages in this pack are Terralith's.

Measured on a fresh world, same seed and a 19,321 chunk Chunky run:
about 2 extra minutes once at world creation and about 6.5% on the
pregeneration (16:43 against 15:41). Tick cost with players online has
not been measured yet. Check it with spark.

Notes:

- A new world's first boot is slow for that reason. The scan is saved,
  so later boots are not.
- It logs a `ConcurrentModificationException` early in worldgen. That is
  an upstream race that does not stop roads. Ignore it.
- Roads are physical blocks. Removing the mod leaves them in the world.

Server-side settings that the container can set as environment variables
(difficulty, MOTD, view distance, whitelist) belong in `.env` instead --
see the root README.

## For players

Download the `.mrpack` from the repo's
[Releases](../../../releases) page and import it:

- **Modrinth App**: Add Instance → From File
- **Prism Launcher**: Add Instance → Import → select the file

The launcher installs Fabric and the client-side mods automatically.
Nothing needs to be matched by hand against a server list.

Each release also carries a generated `MODLIST.md` describing exactly
what that version contains.

### Java setting that saves memory

A `.mrpack` cannot carry Java settings, so add this one to the profile by hand:

```
-XX:+UseCompactObjectHeaders
```

- **Modrinth App**: profile → Options → Java and memory → custom Java arguments
- **Prism Launcher**: Edit → Settings → Java → Java arguments

It makes the header of every Java object smaller. On a test flight the game's
live memory fell from 1,292 to 1,180 MB (9%, one run each, 2026-12-23). It
needs Java 25, which Minecraft 26.2 already uses. The server sets it in
`docker-compose.yml`.

### Illuminate (the pack's shader)

Illuminate is the pack's own shader: a fork of Luster (built on Photon)
with Better Night's night sky, a colour grade that changes with the
ecoregion you stand in, and fixes so it runs on Apple Silicon Macs.
Source: github.com/SoberingRealityCheck/illuminate (private).

It is not in this repo. The built zip contains Better Night code, which
has no licence, and this repo is public. `tools/play_pack.py` adds the
zip to the play pack at build time and turns it on by default (see
"Play pack" below). `build.py` alone ships no Illuminate.

On a Mac it needs the GLA mod, which the pack installs (it does nothing
on other systems). Two Mac settings:

- Distant Horizons: Advanced, Graphics, SSAO off. DH's own SSAO shader
  doesn't compile under GLA and switches DH's renderer off.
- For frame rate, turn the heaviest effects off first. On an M4 Pro,
  everything on gave about 45 fps. Path tracing (Lighting, Indirect
  Light, SSPT), SSAO, volumetric fog and contact shadows off gave about
  80.

The shader menu has a Diagnostics screen at the bottom. Leave every
option on; they exist to track down freezes.

Seasons come from Ecliptic Seasons, which draws snow without placing
blocks and also seasons distant terrain. Worlds made with Serene Seasons
keep the snow and ice blocks that it and Season Cache placed, and start
on a new calendar. Test in a new world.

### Clouds

Clouds. Distant Horizons turns off vanilla clouds when it loads, and
Better Clouds only draws when vanilla clouds are on. If you see no
clouds, open the Distant Horizons settings, go to Advanced Options,
Graphics, and turn off Override Vanilla Settings. Then turn Clouds back
on in Video Settings. With it off, the seam between normal terrain and
distant terrain may flicker a little.

The pack is not published on modrinth.com. The tradeoff is that
launchers cannot auto-detect updates, so a new release means downloading
and re-importing. In exchange, deploys never wait on Modrinth's modpack
review queue, and the server installs from a local file rather than
depending on an external service at boot.

Distant Horizons and JEI are marked `both` because they genuinely
need a copy on each side -- the server generates LOD data and stores
recipes; the client renders them.

## Changing the pack

1. Edit `pack.yaml` -- add, remove, or bump an entry. Get the URL and
   sha512 from the file's Modrinth version page, or have `build.py`
   fetch them:

   ```bash
   ./build.py --resolve fabric-api
   ```

   That prints a paste-ready block for the newest build matching the
   pack's Minecraft version and loader, and lists the project's required
   dependencies on stderr so you can check the pack still satisfies
   them. It prints rather than editing `pack.yaml` in place -- PyYAML
   cannot round-trip a file without discarding comments, and the
   reasoning in those comments is worth more than the typing saved.
2. Bump `version` in `pack.yaml`.
3. `./build.py` to check it locally, then commit and push `pack.yaml`.
   You do not need to commit `MODLIST.md` -- CI regenerates and commits
   it for you.
4. Deploy: `docker compose up -d --force-recreate minecraft` from the
   repo root.

Pushing the version bump is what publishes the release. There is no
separate tagging step.

## Releases

`.github/workflows/pack.yml` is driven entirely by `version` in
`pack.yaml`:

| You push | CI does |
|---|---|
| Mod changes, same version | Builds, verifies hashes and dependencies, updates `MODLIST.md` |
| Mod changes, bumped version | All of the above, then tags `v<version>` and publishes a release |
| A pull request | Builds and verifies only; nothing is written or published |

The tag is derived from the manifest rather than typed by hand, so the
two cannot disagree. Re-running on an already-released version is a
no-op, not an error, which keeps re-runs safe.

`MODLIST.md` is generated from `pack.yaml`, so CI regenerates and
commits it rather than failing and asking you to. That commit carries
`[skip ci]` so it does not trigger another run, and the release tag
points at it, meaning the tagged tree matches the published assets.

Downloaded jars are cached between runs, keyed by `pack.yaml`'s contents
-- change a pinned hash and the cache key changes with it, so a stale jar
can never be reused for a new pin.

### Building without a release

To build on demand -- to sanity-check a `pack.yaml` edit, or just to get
a `.mrpack` -- use **Actions → pack → Run workflow**. The built pack is
attached to the run as an artifact named `pack.mrpack`, downloadable
from the run summary for 14 days. Manual runs and PR builds never
publish a release.

Run artifacts are not releases: they expire, and they are only visible
to people with repo access. Use a tag when you want something players
can download.

Releases and the server deploy are independent: the server builds from
its own clone and does not consume release assets. Tagging is purely how
players get the file.

## Alternative profiles (not currently deployed)

| | Create Aeronautics |
|---|---|
| Version | 1.21.1 |
| Loader | NeoForge |
| Contents | Create Aeronautics modpack (requires Create, Sable) |
| JVM heap | 6-8 GB |

Switching means resizing the instance (see `../aws/NOTES.md`) and
re-checking datapack compatibility -- Matcha Flavoured and Path
Generator are pinned to 26.2 because that is what exists, not because of
any relation to 1.21.1. `build.py` currently emits Fabric dependencies
only; a NeoForge profile needs its dependency key added.

### Seasons and Terralith

`server-overrides/world/datapacks/z-seasons-terralith/` tells the pack
which Terralith biomes are tropical (wet and dry seasons for animal
spawns) and which keep or soften their colours under Ecliptic Seasons. The
tag files are generated from `tools/seasons_terralith.py`, which holds the
reason for every biome. Run it with `--audit` after a Terralith update.
`SEASONS_TERRALITH.md` records the older Serene Seasons reasoning.

### Saplings and Terralith

`server-overrides/world/datapacks/z-treeplacer-terralith/` maps sapling
growth to Terralith's configured trees. In a Terralith biome with trees,
all recognized single sapling types can grow one of that biome's tree
variants **of the same wood species**; a spruce sapling always grows a
spruce-trunk tree, for example. Related biomes can share variants of that
same species, while 2x2 sapling growth similarly uses available giant
trees of the matching wood. This lets a player-planted sapling get a
thematically fitting variant without changing its wood type.
The Ice Marsh mangrove variants are also available to propagules in
Orchid Swamp, Warm River, the tropical/amethyst rainforests, and the
desert oases/Lush Desert.

For selected tree-less Terralith biomes, `tools/treeplacer_terralith.py`
uses a manually chosen similar biome as the palette source. Unmapped
Terralith cases and all vanilla biomes retain vanilla growth. Rebuild the
datapack after changing its source mappings with:

```sh
python3 minecraft/tools/treeplacer_terralith.py
python3 minecraft/build.py
```

The palette choices are pragmatic rather than a simulation of every
species' climate limits. A selected tree that cannot fit still does not
grow; Treeplacer does not then retry vanilla growth.
