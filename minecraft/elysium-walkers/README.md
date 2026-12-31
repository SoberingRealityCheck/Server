# Elysium Walkers

Walking machines built from ordinary blocks, on Sable's moving structures (part of our Create Aeronautics port). Our own code and art. Parts, names and
controls follow what Let it Walk!'s public pages describe, so its players find their way; that mod is closed source and none of it is in here.

## Building one
- **Connector Block** in the body. Right click puts the walker on its feet or takes it apart; sneak and right click turns its front.
- **Leg Joint** wherever a limb bends: the first is the hip. Right click cycles bend and swivel, bend only, swivel only. A leg needs two joints and a foot.
- A **foot** (small, medium, large, claw) at the end. Only feet may touch the ground, or the land counts as part of the walker.
- A chain of joints without a foot is an arm: it hangs and swings.
- **Pilot Controls**: right click to sit. Or redstone beside the connector: at the back it walks, at the front it backs up, at the sides it turns.
- **Wire Mounts** and **Cord**, or **Amethyst Links** and the **Amethyst Tuning Fork**, carry redstone over a joint. Click where the signal starts, then where it
  should come out. Sneak and click to undo. Dye colors a cord; an empty hand changes its slack.

Walk, turn, sprint and jump are the vanilla keys (hold jump to charge). Gears `[` `]`, sideways C, hull Page Up and Page Down, lean Left Alt with the mouse;
all can be changed in Key Binds. No power is needed.

## Code
`Blueprint` finds the parts, `ConnectorEntity` joints them, `Gait` walks, `Limb` bends a leg. `Gait.steer` drives from code.
The body is held up by a push for the whole weight while any foot stands; the legs only follow. A walker on its side for a second is raised again.

## Building and testing
`build.sh` writes `../create-mods/elysium_walkers.jar` (it needs Sable, so it ships only with Create). `tools/gen_assets.py` draws the art and writes the recipes.
- `test/run.py JAR SABLE_JAR`: flat, hills, stairs, cliff, rough land, falls, redstone lines. `SAVE=1` restarts in mid-stride.
- `test/film.py OUT JAR SABLE_JAR`: a player drives one in the real client.
- `test/earth.sh FULL OUT`: five walkers on wild land in the 1:1 world with the whole pack, through a restart.

## Not there yet
Moving a limb by hand, the Limb Positioner, a remote control, parking mode, walking on after the pilot leaves, an allay as power.
Not tested: several players, a Mac, frame rate, shaders, spider legs and ankles.
