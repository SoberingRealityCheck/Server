# Spore fields (Nether mushroom fields): state and next steps

Built 2026-12-25. Compiles against 26.2. **Never run in game.** The jar in `server-overrides/mods` is not rebuilt.

## What is in it
- `nether/SporeFields`: placement (well inland, clear of star caverns), from position only.
- `nether/SporeLayout`: seeded from the world seed. An elder (hollow foot, spiral stair, two chests), groves of
  four mushroom shapes (parasol, dome, bell, shelf), young ones, rings of launch puffs, spring buttons, herds.
- `nether/SporeFieldFeature`: vault, mycelium with glowing veins, the mushrooms, mooshrooms.
- `nether/SporeBlocks`: Spring Cap (bounce, big jump, no fall damage), Launch Puff (throws you up, slow fall),
  Glow Gill. All drop themselves, so they can be carried home.
- No hostile spawns: the one safe ground in the Nether, with mooshrooms.

## Next steps
1. Test install needs Fabric Loader 0.20.1. `render-loop/rig/server_run.sh` uses `/opt/mc/libs` (0.19.5), and
   `new_world.sh` then fails with "Incompatible mods found". Put the 0.20.1 jar in `/opt/mc/libs` first.
2. `setup_client.sh /mnt/project-files/hosting/na-server/pack.mrpack`, then copy the built jar into both
   `/opt/mc/server/mods` and `/opt/mc/client/mods`.
3. `execute in minecraft:the_nether run locate biome elysium_atlas:spore_field` (near Austin first).
4. Pictures on several seeds. Check: repetition, stems near the rim, the stair, the elder door, mooshrooms
   surviving, puff launch height and landing, textures in hand and placed.
5. Judge against Clay's five criteria, then rebuild the jar, README section, version bump.

## Shared with Great Roots
Branch `claude/project-thread-j53051`. Biome check order: star cavern, great_roots, spore_field, BOP. It may add
an early return in NetherGround; this work does not touch NetherGround. Whoever merges second keeps both fields
and takes the next version number. (The Lethe belongs to another thread.)

## Not yet done
Illuminate emissive entry for the glow gill and puff. Field Guide page. Inspiration research was brief
(web search only: Morrowind's parasol mushrooms, Nether mods); player builds were not looked at.
