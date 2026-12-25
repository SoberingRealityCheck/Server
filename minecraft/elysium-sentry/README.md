# elysium-sentry

Flying gun drones that guard the outside of tall buildings (first: the warp station) against anyone gliding or
pillaring up them. Needed on client and server. Built jar: `../overrides/mods/elysium_sentry.jar`.

| Vanilla part | Ours |
|---|---|
| `Monster`, `FlyingMoveControl`, `FlyingPathNavigation` (the wither's flight) | who counts as climbing (`Drone.climbing`) |
| `RangedAttackGoal`, `HurtByTargetGoal`, `NearestAttackableTargetGoal` | warning, then a burst (`Drone.customServerAiStep`) |
| `AbstractArrow` (shields block it, walls stop it) | ring patrol; which drones exist where (`Posts`) |

- Left alone: people on the ground, under a close ceiling, or inside the building's shell.
- At most two drones fire at one player at once. A killed drone is replaced after 10 minutes.
- Posts: warp stations from `elysium_atlas` automatically; `/sentry post <radius> <height>` elsewhere (not saved
  across restarts, the drones are). `/summon elysium_sentry:drone` guards the ground it appears over.
- Knobs: `Drone.WARNING`, `Drone.CLIMB`, burst size in `customServerAiStep`, `Slug.HIT`, fire interval in
  `registerGoals`.

`tools/gen_model.py` writes the model and textures (`--preview out.png` draws eight variants).
`tools/gen_sounds.py PACK_DIR` rebuilds the sounds; credits in `CREDITS.md`.

Open: not tried against a real elytra glide, under Illuminate, or on an atlas world.
