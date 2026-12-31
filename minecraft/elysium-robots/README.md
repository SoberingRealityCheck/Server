# Ground machines

The three old world machines the gun drones were missing. They stand round the same tall ruins and warp stations as the
drones, and nowhere else. Every one differs in legs, wear, paint and number, by its own seed.

| | what it does | how to beat it |
|---|---|---|
| **Armoured walker** (90 health) | A hull and legs simulated in Sable: blows shove it, a hurt leg buckles, it can be toppled. Machine gun, mortar, charge, leap, stomp, sweep, back kick. | The force shield covers the front only. Step aside from the charge: it overruns, the shield drops and its back stands open for about three seconds. Marks on the ground show where shells and leaps come down. |
| **Fixed sentinel** (60 health) | Heavy gun (three shots, then it vents), machine gun, two missiles at a time, charges at its own feet. | It never moves. Its lamp blinks quicker under a rising whine while the heavy gun takes aim; then lamp, sound and barrel stop dead for 15 ticks, and it fires where it was pointing: move then, or have a shield up. A missile rings the spot it has picked and comes down there a second or more later: step out, get under a roof, shoot it down, or hold a shield towards the sentinel. Hit it while it vents. |
| **Repair mite** (5 health) | Climbs onto what it mends (0.5 health a second), dodges, hides in smoke, fetches help. | Knock it off or deal with it first. Or give one a copper ingot: for ten minutes it follows you and mends what you wear and your own machines. |

How they decide, all in one place for every machine: `Mind.java` watches a player's habits and which moves land, `Ways.java` picks the way of
fighting that pays, `Squad.java` lets two attack at once at most. Weapons are bullets, shells and missiles; no beams.

An EMP bolt stuns the walker and sentinel. They drop copper, redstone, now and then old world parts, and Unstable Cores.
Nothing here spawns on Peaceful, and machines leave peaceful animals alone.

- Damage, health and timings: the knobs at the top of `Walker.java`, `Sentinel.java` and `Mite.java`.
- Legs: `Stance.java`. No keyframes: each foot finds the ground, stays there, and steps when the body has moved on. The walker's
  `Rig.java` then shares the wanted push among the feet that stand, so the legs carry it; about a third of what they can't give is added.
- Where they stand: `Garrison.java`. `roll` says what a building has, from the world seed. Each machine is placed once
  and remembered with the world; a destroyed one is replaced after 30 minutes. Sentinels take roofs and broken walls,
  so flooded cities have them too.
  In the 1:1 world a building people had been to before these machines came stays without them (`known`, kind "robots" in
  `explored/since.txt`).
- Models, paint and sounds are made by `tools/gen_models.py` (`--preview DIR` draws them) and `tools/gen_sounds.py`.

Both sides need the jar, and Sable. `build.sh` builds it, `test/spar.sh` pits scripted players against it on a server (half a minute; `spar.sh TICKS missiles` counts who gets hit by missiles alone), `test/sentinel-tells.film` shows the sentinel's warnings, `test/gait.sh` measures the walk,
`test/film.py SCRIPT OUT` photographs it in the real client (a minute). Placement in a real city: `experiments/playable`
with `-Dearthtest.town=X,Z -Dearthtest.only=ground`. `/summon elysium_robots:walker`, `sentinel`, `mite`.

To fight them without the 1:1 world: `test/arena` is a practice ground, a flat world with a button for each fight (`build.sh`; never part of
the pack). `film.py test/arena.film OUT --arena JAR` checks it.
