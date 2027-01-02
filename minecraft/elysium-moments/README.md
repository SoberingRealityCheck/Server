# Elysium Moments

Rare scenes with an animal at their centre, set where and when the real animal does them. Each is the last part
("Doing") of that animal's page in the Field Guide (`../elysium-guide`).

| Moment | Where | When | What happens |
|---|---|---|---|
| Elk stag | mountain regions of the Rockies | dawn, early September to early November | One stag on a ridge, bugling. The call carries far past where he can be seen. Now and then a second stag comes and they lock antlers. |
| Pronghorn | dry, open, nearly level ground | daylight, larger herds in winter | A herd grazes, takes alarm from the nearest animal outward, runs as one body, wheels, and settles again. |
| Sandhill cranes | the Rio Grande in New Mexico | winter | They sleep standing in shallow water and leave at sunrise, on most days a few at a time over some ten minutes and on about one in eight all together, come back at dusk, and feed in small groups by day. Bosque del Apache and Bernardo always have them; a few other bends of the river do in any one winter. |
| Cranes in a meadow | Yellowstone, the Montana valleys, the Sand Hills | spring and summer, or spring only | A pair or a small party feeds in open ground near water. |

The right place, season and hour make a scene possible, not likely: somebody living in elk country meets the stag on one
dawn in 25 of the season, and a herd on roughly one day in twelve. A player whose Field
Guide still lacks the herd or the meadow cranes of a region meets them far sooner, usually within a day or two of looking
in the right place and season, so that every chapter can be finished. The cranes are at their two real winter roosts
every night of the season; the lift-off of the whole roost is the rare part, unless somebody walks into it.

Regions, times and odds are in `src/main/resources/elysium_moments/moments.json`. Group sizes, spacing, direction,
length of a run, calls and pauses are drawn anew each time.

Only the 1:1 world has them. Nothing is looked for unless a player is near, and nothing is saved: the animals leave
once nobody is close. They carry the tag `elysium_moment` and the spawn reason `EVENT`, so mods that count or thin out wildlife can
leave them alone.

Operators can stage one: `/moment elk`, `rivals`, `pronghorn`, `cranes`, `cranes landing`, `cranes feeding`,
`cranes roost` (goes to where they sleep), and
`/moment startle` for whatever is standing about, `/moment drift` for cranes on an ordinary morning.

## Building

    JAVA_HOME=<jdk 25> MC_CP=<compile classpath> ./build.sh      # after ../elysium-guide
    python3 tools/models.py [--preview DIR]                      # models and textures
    python3 tools/sounds.py                                      # downloads and cuts the recordings, about a minute

The river flock is one entity (`CraneFlock`); every bird's path is worked out from its seed on the client
(`Flight`), so hundreds of birds cost the server nothing.

`test/run.py LAYOUT SCRIPT OUT` starts a client in a new 1:1 world, plays a script (verbs are in `test/Stage.java`) and
saves the pictures it asks for.

Sources: [CREDITS.md](CREDITS.md).
