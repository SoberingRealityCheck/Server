# Ground machines

The three old world machines the gun drones were missing. They stand round the same tall ruins and warp stations as the
drones, and nowhere else. Every one differs in legs, wear, paint and number, by its own seed.

| | what it does | how to beat it |
|---|---|---|
| **Armoured walker** (90 health) | shells from afar, rams, stamps on what is near | The shield lets 30% through. Get behind it, or drop on its back: blows from above count double, and it can't aim up. It bucks you off after 3 s. Step aside as it rams and it stuns itself on a wall. Jump the stamp. |
| **Fixed sentinel** (50 health) | sees 72 blocks, tracks, locks, fires one lance | It never moves. Break its line of sight before the lance. After firing it opens to cool for 4 s: hits count double then, half while it is shut. |
| **Repair mite** (5 health) | harmless; mends other machines, 0.8 health a second each | Deal with them first. Or give one a copper ingot: for ten minutes it follows you and mends what you wear and your own machines. |

An EMP bolt stuns the walker and sentinel. They drop copper, redstone, now and then old world parts, and Unstable Cores.
Nothing here spawns on Peaceful, and machines leave peaceful animals alone.

- Damage, health and timings: the knobs at the top of `Walker.java`, `Sentinel.java` and `Mite.java`.
- Legs: `Stance.java`. No keyframes: each foot finds the ground, stays there, and steps when the body has moved on; the
  body hangs from the feet on springs. All of it is client side.
- Where they stand: `Garrison.java`. `roll` says what a building has, from the world seed. Each machine is placed once
  and remembered with the world; a destroyed one is replaced after 30 minutes. Sentinels take roofs and broken walls,
  so flooded cities have them too.
- Models, paint and sounds are made by `tools/gen_models.py` (`--preview DIR` draws them) and `tools/gen_sounds.py`.

Both sides need the jar. `build.sh` builds it, `test/run.py` fights it out on a server without players (15 s),
`test/film.py SCRIPT OUT` photographs it in the real client (a minute). Placement in a real city: `experiments/playable`
with `-Dearthtest.town=X,Z -Dearthtest.only=ground`. `/summon elysium_robots:walker`, `sentinel`, `mite`.

To fight them without the 1:1 world: `test/arena` is a practice ground, a flat world with a button for each fight (`build.sh`; never part of
the pack). `film.py test/arena.film OUT --arena JAR` checks it.
