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
  `customServerAiStep`, `Drone.SPREAD`, `Slug.HIT`, the ranges in `Aim`.
- Flight and aim (`Aim.java`): body, eye and each gun are sprung, rate-limited parts, and the guns work from a
  picture of the target a few ticks old. Turn hard and they miss. Rounds leave along the barrel, and the red
  beams show where each one points. Every drone rolls its own limits from its look seed. Behind cover it
  searches where it last saw you.
- Rockets: it keeps its speed (little drag) and can only correct it in short burns that come with a gap between,
  a bit off line and a bit too weak or strong, with flame out the back. It sags between burns.
- Lasers (`client/Laser.java`): a hot hairline, a red glow, a dot where the beam lands. Bolts are short dashes of
  the same that vanish on impact. Under a shader pack the hairline is plain red and the pack blooms it.
- Head direction on the client is `yHeadRot` and `xRot` (anything that shines from the eye reads those).
- Feedback: embers close on the eye while it charges, rounds crack as they pass you, hits throw sparks, under
  half health it smokes, and a kill drops it tumbling for a second before it pops.
- One drone costs a standing, unarmoured player about 12 health in 20 s, or 8 if they keep moving.

## Pet drone

Crafted from 4 carbon fiber, 3 thinking machines (both from `elysium-gear`) and a redstone block. Use it on a block
to deploy; one per player. It hovers by your shoulder and fires one weak round (2 damage) every 1.25-2 s at a
hostile mob that is fighting you. Right-click with carbon fiber to patch it; sneak right-click with an empty hand to
pack it away. A lethal hit turns it back into a downed item in your inventory: repair it on an anvil with carbon
fiber. Knobs: `PetDrone.DAMAGE`, `PetDrone.RANGE`, health in `PetDrone.attributes`.
- At night each drone has a faint searchlight that points where its head looks (`client/Searchlight.java`, client
  only). It fades in at dusk and out at dawn and differs per drone in width, warmth and flicker. Under Illuminate
  0.6.10 or later it is a real spotlight: players, mobs and blocks inside the cone are lit. Walls only block what is
  visible on screen. With other shaders or none, only the block faces it hits are redrawn lit.
- One drone costs a standing, unarmoured player about 12 health in 20 s, or 9 if they keep moving.

`tools/gen_model.py` writes the model and textures (`--preview out.png` draws eight variants).
`tools/gen_sounds.py PACK_DIR` rebuilds the sounds, several takes per event from seeded ranges (`--seed` for a new
set); credits in `CREDITS.md`.

Open: predators from mods (sharks, bears, scorpions) are spared like other animals.
