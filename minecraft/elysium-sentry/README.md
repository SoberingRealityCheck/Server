# elysium-sentry

Flying gun drones that patrol round tall buildings (first: the warp station) and shoot players, villagers and
hostile mobs. Needed on client and server. Built jar: `../overrides/mods/elysium_sentry.jar`.

| Vanilla part | Ours |
|---|---|
| `Monster`, `FlyingPathNavigation` | patrol and fight movement (`Drone.Patrol`, `Drone.Engage`) |
| `HurtByTargetGoal` (alerts others), `NearestAttackableTargetGoal` | warning, then a minigun burst (`Drone.customServerAiStep`) |
| `AbstractArrow` (shields block it, walls stop it) | which drones exist where (`Posts`) |

- Unprovoked they shoot players, villagers and hostile mobs (`Drone.isFairGame`). Everything else is left alone,
  whichever mod it is from, unless it attacks a drone first. `/sentry targets` lists who is on which side.
- Machines are in the `elysium:machines` tag (add new robots there); `elysium:robot_enemies` is the hostile ones
  among them, for shared drops. Peaceful mobs the game calls monsters are in `elysium:spared`; tamed pets are safe.
- Indoors (out of a trial spawner, or summoned under a roof) they patrol low within 8 blocks, fight from 4 to 9
  blocks out, fire about 20 rounds and only down a clear line.
- They need line of sight, pick fights within 32 blocks past their ring and follow 24 further.
- At most two drones fire at one target at once. A killed drone is replaced after 10 minutes.
- Posts: warp stations from `elysium_atlas` automatically; `/sentry post <radius> <height>` elsewhere (not saved
  across restarts, the drones are). `/summon elysium_sentry:drone` wanders about where it appears.
- Knobs: `Drone.WARNING`, `Drone.RELOAD`, `Drone.RANGE`, `Drone.REACH`, `Drone.LEASH`, burst size in
  `customServerAiStep`, `Drone.SPREAD`, `Slug.HIT`.
- Feedback: embers close on the eye while it charges, rounds crack as they pass you, hits throw sparks, under
  half health it smokes, and a kill drops it tumbling for a second before it pops.
- At night each drone has a faint searchlight out of its eye (`client/Searchlight.java`, client only). It fades in at
  dusk and out at dawn, lights the block faces it falls on, and differs per drone in width, warmth, sweep and flicker.
  It works without shaders; Illuminate 0.6.9 is needed to see the beam (older versions cut most of it off). At most
  6 lamps re-cast their rays in one tick. It does not light mobs or players.
- One drone costs a standing, unarmoured player about 14 health in 20 s.

## Pet drone

Crafted from 4 carbon fiber, 3 thinking machines (both from `elysium-gear`) and a redstone block. Use it on a block
to deploy; one per player. It hovers by your shoulder and fires one weak round (2 damage) every 1.25-2 s at a
hostile mob that is fighting you. Right-click with carbon fiber to patch it; sneak right-click with an empty hand to
pack it away. A lethal hit turns it back into a downed item in your inventory: repair it on an anvil with carbon
fiber. Knobs: `PetDrone.DAMAGE`, `PetDrone.RANGE`, health in `PetDrone.attributes`.

`tools/gen_model.py` writes the model and textures (`--preview out.png` draws eight variants).
`tools/gen_sounds.py PACK_DIR` rebuilds the sounds; credits in `CREDITS.md`.

Open: predators from mods (sharks, bears, scorpions) are spared like other animals.
