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

## Pet drone

Crafted from 4 carbon fiber, 3 thinking machines (both from `elysium-gear`), a redstone block and a spyglass for its
eye. The recipe shows in the book once you have held a thinking machine.

- Use the item to send the drone out, use it again to call it back. The item stays in the inventory and its damage bar
  is the drone's health. One drone per player.
- The item is the real thing and the drone is never saved (`PetDrone.shouldBeSaved`), so it can be neither lost nor
  doubled. While the item is marked as out, it sends its drone out again beside its owner after a gate, a long teleport,
  a respawn or a new visit. Put the item away or hand it on and the drone goes within two seconds. One left in a world
  by the first version turns back into its item.
- It fires bursts of 3-5 rounds, 2.5 damage each, with about 1-2 s between bursts, at whoever hit its owner, whoever
  its owner hit, or the nearest hostile mob after its owner. About 5-6 health a second against a zombie or skeleton.
  Its rounds don't use up the half second of immunity, so they never blunt its owner's blows. The damage is dealt in its
  owner's name: they get the experience and drops, and the mob goes for them, not for a drone it can't reach.
- Hold carbon fiber while it is hurt and it comes round in front of you to be mended: right-click it (8 health each).
- A lethal hit knocks it out: repair the item on an anvil with carbon fiber.
- Knobs: `PetDrone.DAMAGE`, `BURST`, `RANGE`, the reload in `customServerAiStep`, health in `PetDrone.attributes`.

## Night and damage

- At night each drone has a faint searchlight that points where its head looks (`client/Searchlight.java`, client
  only). It fades in at dusk and out at dawn and differs per drone in width, warmth and flicker. Under Illuminate
  0.6.10 or later it is a real spotlight: players, mobs and blocks inside the cone are lit. Walls only block what is
  visible on screen. With other shaders or none, only the block faces it hits are redrawn lit.
- A round is worth 0.5 health (`Slug.HIT`), but only every fourth to land does harm, for all four (`Slug.BLOW`), so
  armor wears by a quarter of the hits. Health lost in 20 s at normal difficulty, standing still (measured with Matcha):

  | Armor | One drone | Two drones |
  |---|---|---|
  | none | 68 | 95 |
  | none, strafing | 40 | 48 |
  | iron | 20 | 59 |
  | diamond | 11 | 29 |
  | netherite, Protection I | 10 | 23 |
  | netherite, Protection IV | 4 | 9 |

  Single runs, so give or take a third. Unarmored and still, 20 health lasts about 5 s from the first hit.

`tools/gen_model.py` writes the model and textures (`--preview out.png` draws eight variants).
`tools/gen_sounds.py PACK_DIR` rebuilds the sounds, several takes per event from seeded ranges (`--seed` for a new
set); credits in `CREDITS.md`.

Open: predators from mods (sharks, bears, scorpions) are spared like other animals.
