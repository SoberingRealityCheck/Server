# Elysium Robots, the next five (drafts)

Rough playable versions of five more old world machines, to be tried in the robot practice ground. **Not in the pack**: `build.sh` writes
where it is told to, never into `overrides/mods`, and nothing here places a machine in a world. Needs `elysium_robots` (same package and assets).

| Machine | What it does | How it is beaten or used |
|---|---|---|
| Mast climber | Lives on a mast. Climb the mast and it comes down and shocks everything along 9 blocks of it (28 ticks of glow first). | Step out on a platform; its core is open for 70 ticks after. A copper ingot makes it light the mast instead. |
| Dredger | Hears swimming and fast boats within 34 blocks, rears up (28 ticks), lunges. | Sneak, drift, or make it lunge into water under two deep: stranded for 110 ticks, 2.2 times the damage. |
| Gardener | Waters and replants its beds. Swaps seeds or a sapling for a flower. Chases whoever breaks its plants. | Leave the garden, or hit the tank on its back (double). |
| Lineman | Swings under beams to stay above you, drops if you stand still. | Move when it shrieks. Hit the hand it hangs by and it falls, stunned. |
| Survey colossus | Walks its round, deck 64 blocks up and 44 across, and ignores you. | Ride the lift, use the desk on deck. Sneak when it shakes. |

The colossus is drawn and walked from one synced number, the distance it has gone, so nothing else is sent. Its deck is many small `Part`
entities because the game only looks for things to stand on close to whoever stands. It shows no farther than the server's view distance.

`tools/gen_next.py` makes shapes and textures (`--sketch DIR` draws all but the colossus). To try them: `../elysium-robots/test/film.py` with
`--arena` and `--with` this jar.
