# Elysium Walkers

Walking machines built from ordinary blocks, on Sable's moving structures (part of our Create Aeronautics port). Our own code and art. Parts, names and
controls follow what Let it Walk!'s public pages describe, so its players find their way; that mod is closed source and none of it is in here.

## Building one
- **Connector Block** in the body. Right click puts the walker on its feet or takes it apart; sneak and right click turns its front.
- **Leg Joint** wherever a limb bends: the first is the hip. Right click cycles bend and swivel, bend only, swivel only. A leg needs two joints and a foot.
- A **foot** (small, medium, large, claw) at the end. Only feet may touch the ground, or the land counts as part of the walker.
- A chain of joints without a foot is an arm: it hangs and swings, or holds a pose.
- **Limb Positioner**: click an arm to make it hold still or hang again; click one of its joints to bend it 15 degrees, sneak to bend it back.
- **Pilot Controls**: right click to sit. Or redstone beside the connector: at the back it walks, at the front it backs up, at the sides it turns.
- **Wire Mounts** and **Cord**, or **Amethyst Links** and the **Amethyst Tuning Fork**, carry redstone over a joint. Click where the signal starts, then where it
  should come out. Sneak and click to undo. Dye colors a cord; an empty hand changes its slack.

Walk, turn, sprint and jump are the vanilla keys (hold jump to charge). Gears `[` `]`, sideways C, hull Page Up and Page Down, lean Left Alt with the mouse;
all can be changed in Key Binds. No power is needed.
Every part is made by hand of Steel, copper and other early things: no Silver and no Create machine. A mech should come before the first airship, and even the smallest
balloon needs a press (Clay, 31 December). Keep it so when changing recipes in `tools/gen_assets.py`.
- **By hand**: hold 1 to 4 and look where the limb should reach. Arms come first, then legs; a leg moves only while another foot stands. While driving, those keys
  don't change the item in hand.
- **Parking**: lower the hull all the way and the legs lock, until it is raised.
- **Walking on**: leave the seat with the walk key held and it keeps going until someone sits down, or takes the remote.
- **Remote Controller**: use it on the Pilot Controls of a standing walker, then in the air to switch it on and off. Reaches 64 blocks; you stand still meanwhile.

Every part has its scene in Create's Ponder (hover it and hold the Ponder key), 11 in all, and the index has a "Walkers" group.

## Code
`Blueprint` finds the parts, `ConnectorEntity` joints them, `Gait` walks, `Limb` bends a leg. `Gait.steer` drives from code.
The body is pushed only as far as the feet that carry it could push it without tipping, plus 30% that no footing gives, so it stays up: with the weight behind
a foot it slows, past it it runs on. Before a leg lifts, the weight goes over the others; it rises over a standing leg and dips when a foot lands.
A foot never lands further ahead than the body can roll over at the speed it really has (speed times the square root of height over gravity); further is a brake.
The feet know what they carry: `mixin/FeltMixin` reads the lift of balloons, propellers and levitite as Sable applies it. Grip, push and the pace of the steps go by
the weight that is left; at none the walker floats off. Blocks count live. Chest contents, passengers and pulls through ropes don't (Clay, 1 January 2027, for the first two).
The feet stand under the middle of the weight if cargo moves it out from well between them.
Every walker has a temper (`Temper.java`), seeded by its name and shaped by its build: how high it steps, how it rolls and carries itself, and what it does when nobody asks anything of it
(looks round, at a player if one is near, sniffs the ground, stretches, shakes, rocks, paws). Any order ends that at once, and the heavier it is the stiller it stands.
Legs are solid to each other. They keep clear by where the feet go: every other foot of a row stands a little wider (`lane`), and none swings far past its neighbour (`PASS`).
Three rules keep legs from flying about, each found from a fault:
- A foot stays within the leg's reach: the stride, its pace and the body itself wait for it. It also stays further from the hip than the leg can fold (`Limb.near`), or a low hull slides in over its own feet.
- Rapier's angular motors reckon with the inertia of the one part they turn. A hip swings the whole leg, up to 67 times that, so `carries` makes up for it. They keep the last force limit they were given, so always pass one.
- Joints only turn so fast (`NIMBLE`): when the solver finds another way to the same spot, a leg that snaps over to it kicks the whole walker.
Three legs crawl one by one when slow, and go like somebody on crutches from a walk on. Feet are lifted higher where the land under their way is uneven (`UNEVEN`).
Told to go straight on, a walker steps back to the line it set out on. It stands and walks on ships and other walkers (`decks`), which feel its weight. A limb that is broken off is dropped, and it goes on with the rest.
It says as little as it can (Clay, 1 January 2027: "Icons and art should carry the message"). `Signs` has the pictures, a font drawn by `gen_assets.py`, and the smoke and dull clack at the block that is wrong.
Legs take turns in 1, 2 or 3 groups. One leg hops. No legs: an arm with an elbow reaches out, grips and drags the body. A walker on its side for a second is raised again.
`Rig` is the puppet of the Ponder scenes: it reads the build on the stage with `Blueprint` and bends its legs with `Limb`, but without physics.
The scenes and their words are in `client/ponder`; they load only when Create is there.
A foot that finds no land in reach on a steep way down goes as far as there is footing, up to 0.8 of a leg length lower. The more legs, the harder the body is held level.

### Rough land

A mech has one sense of the solid shapes around it (`Land`), whatever they are made of. Nothing in it knows what a tree is.

- **Feet** (`Gait.foothold`): each leg takes the nearest spot to where it wants to step that it can reach and stand on, with a swing that clears what is in between.
- **Body** (`Way`): four times a second it tries a few turns and heights and walks each in its head, hull and arms included. It takes the one that gets furthest along its course, and comes back to the course after.
- **Giving up**: held up for a second it backs out and looks further round. After three times, or twelve seconds, it rests for six. `Gait.astray()` says that it is doing any of this; `Gait.yaw()` stays the heading it was given.
- **Soft things** (`Soft`, block tag `elysium_walkers:soft`): mechs push through leaves and the like and leave them whole. Nothing that lies flat on the ground may be in the tag: Sable drops a contact that lies just under another block, so snow in the tag made mechs fall through the floor. Sable lets other craft break leaves; that is unchanged.
- **What lies behind soft things**: Sable also drops a contact that lies just inside the block next door, and never collides with a block that is shut in on all sides. A trunk wrapped in leaves was therefore no obstacle, and mechs walked through it. So soft blocks end 0.05 short of their neighbours (`Soft.apart`), and do not count as shutting anything in (`CoveredMixin`).

## Building and testing
`build.sh` writes `../create-mods/elysium_walkers.jar` (it needs Sable, so it ships only with Create). `tools/gen_assets.py` draws the art and writes the recipes.
It compiles against Create Fly too (`CREATE`), for the Ponder scenes. `tools/gen_ponder.py` writes the builds they show.
- `MAIN=Pages FILM="-Dpages.step=24 -Dpages.items=leg_joint,small_foot" test/film.py OUT JAR SABLE_JAR CREATE_JAR`: plays the scenes of those items in the real
  client to their end, a picture every 24 ticks. After changing their words run it for all items with `pages.step=10000`, then `test/words.py OUT`: it fails while `en_us.json` differs.
- `test/run.py JAR SABLE_JAR`: flat, hills, stairs, cliff, rough land, falls, redstone lines. `SAVE=1` restarts in mid-stride.
- `TEST=Hands test/run.py ...`: limbs by hand, poses, parking; `SAVE=1` restarts while parked with the arm posed.
- `TEST=Weight`: rise, sway, starts, stops and foot slide in numbers. `TEST=Menagerie`: the odd bodies of `Zoo.java` (hopper, arms, turret, insect, random balls of legs, one arm).
- `TEST=Load`: a steady pull up, and iron bolted on in mid-walk. `TEST=Balloon test/run.py JAR CREATE_FLY_JAR CREATE_AERONAUTICS_JAR`: real hot air balloons.
- `TEST=Course`: forest, ledges, boulders, a street, slopes and pits, for six bodies; fails if they get nowhere, tip, change a block, or have the middle of a hull or leg block inside a solid one. Single runs vary a lot: compare medians of six seeds. `-Dcourse.lands= -Dcourse.kinds= -Dcourse.seeds=`. The insect is wider than the gaps in its forest, and fails there. Nothing with three or more legs climbs `steep` (42 degrees) well.
- `EARTH_TRIAL=LandTrial test/earth.sh`: bodies and bases on real land, `-Dbase.at=LAT,LON -Dbase.kinds= -Dbase.ways=DEGREES`. It looks for the soil under the trees; taking the highest block once put them on top of trunks.
- `-Dfilm.land=forest,turret` with `test/film.py` films one of them on the course.
- `TEST=Flail`: every body at every gear; fails if legs are thrown up or stretched. `TEST=Odd`: water, lava, snow, ice, portals, animals, lost legs, ships, unloaded land (`-Dodd.only=REGEX`). `TEST=Crew`: two players on one walker.
- `TEST=Nature`: tempers side by side, left alone and then told to walk; `-Dnature.low=4` with hulls let down to different heights. `-Delysium_walkers.temper=N` fixes them, `off` turns them off (use that for `Pace`).
- `film.py` with `FILM=-Dfilm.herd=insect,insect,insect`: a row of them on film.
- `TEST=Pace`: every body in every gear, walking and sprinting; a higher gear or a sprint must never be slower. `TRIAL=-Dpace.only=longbiped`: 12-block legs close together, which still tilts past 45 degrees in the top gears.
- `test/film.py OUT JAR SABLE_JAR`: a player drives one in the real client. `FILM=-Dfilm.remote=true`: the remote, limb keys, and leaving the seat.
  `FILM=-Dfilm.stand=true`: a player standing on a walking mech keeps their own legs still (needs the Sable of 31 December or later).
  `SHADER=ZIP` with the Iris and Sodium jars as more jars turns a shader on.
  `FILM=-Dfilm.bot=insect` films one body of the zoo from the side, one picture a tick.
- `test/rejoin.py OUT SABLE_JAR JAR`: leaves the game while seated aboard and comes back. Without our jar the player is kicked at every join, on airships too:
  Sable's port keeps the saved seat of a structure that isn't loaded yet. `mixin/RejoinAboardMixin` lets them stand there instead.
- `test/arena/build.sh OUT.jar`: a practice ground with a button for each mech; `install-mac.sh COMMIT` puts it on Clay's Mac.
- `test/earth.sh FULL OUT`: five walkers on wild land in the 1:1 world with the whole pack, through a restart.

## Not there yet
An allay as power (Clay's choice to make), posing legs with the positioner, jet and spiked feet.
`quad downs` in the plain run still fails about every other time. Slopes over 40 degrees stop most mechs with three or more legs. Where trunks stand closer than a mech is wide it stops: it goes round what is in its way, but plans no route. Snow lying on leaves is solid to it.
Not tested: a Mac, frame rate, real second client, ankles.
