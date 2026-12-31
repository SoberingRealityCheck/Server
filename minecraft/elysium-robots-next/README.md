# Elysium Robots, five more

Five more old world machines, for the open country of the 1:1 world. Needs `elysium_robots` (same package and assets).

`Homes` places them. The generator's `Haunts` (`experiments/earth`) names the places and the world seed picks a share of them: half the radio masts
(climber), one in five 2 km squares with deep water (dredger) or with a green in a ruined town (gardener), three in ten unheld overpasses with 7.5
blocks of room (lineman), about one in eight 4 km squares with a wide flat plain (colossus). None within 600 blocks of the arrival place, none on land
people knew before (`since.txt` kind `machines`). Each is placed once; a cleared home stays empty for half an hour of play.
`-Delysium.earth.machines=0` leaves them out, other numbers multiply the shares. Test: `run.py` with `-Dearthtest.homes=x,z,reach[,kind];...`.

| Machine | What it does | How it is beaten or used |
|---|---|---|
| Mast climber (75 health) | Lives on a mast. Machine gun, grenades, rakes at whoever climbs, then clenches, shrieks and slides down the mast. | Step out on a platform before the slide; its core is open for 60 ticks after. A copper ingot makes it light the mast instead. |
| Dredger (110) | Hears swimming and fast boats. Lunges, dives and comes up beneath, draws you in, lobs shells. Goes under when shot at. | Sneak or drift. Strike its open throat and it chokes, or make it lunge into the shallows and it strands. |
| Gardener (85) | Waters and replants its beds, swaps seeds or a sapling for a flower. Goes for whoever breaks its plants: shears, hose, thrown pots, a run with the shears out. | Step aside from the run: the shears stick. The tank on its back is its weak side. |
| Lineman (80) | Swings under beams to stay above you. Drops, leaps, swoops on its cable, throws, fires a machine gun. | Rings show where it comes down. Hit the lit hand it hangs by and it falls, stunned. |
| Survey colossus | Walks its round, deck 64 blocks up and 44 across, and ignores you. | Ride the lift, use the desk on deck. Sneak when it shakes. |

They decide with `Mind` of `elysium_robots`, as the walker does. `test/bout.sh` pits scripted players against them.

The colossus is drawn and walked from one synced number, the distance it has gone, so nothing else is sent: how the hull leans over the feet that stand,
sinks as one lands and is pushed along follows from it too. Its deck is many small `Part`
entities because the game only looks for things to stand on close to whoever stands. Each player's own game keeps them on the heaving deck (`carry`);
the server does not check them against it. It shows no farther than the server's view distance.

`tools/gen_next.py` makes shapes and textures (`--sketch DIR` draws all but the colossus). To try them: `../elysium-robots/test/film.py` with
`--arena` and `--with` this jar.
