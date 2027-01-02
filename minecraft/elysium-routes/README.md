# Elysium Routes: the war table and the sky table

Draw a route on the map in red charcoal, and a mech (`../elysium-walkers`) walks it by itself. On the sky table the route is light, every stop has a height, and an airship flies it.

## Playing

- Craft a War Table from the Atlas, coal or charcoal, red dye and five planks. The Atlas goes into the table. It is one block.
- The top shows the atlas's own map, fitted to the mechs and routes on it, with a small piece for each mech.
- Use the table to open the map. Click to add a stop, drag one to move it, right-click one to remove it, click on the line to put one in between. Ctrl+Z takes back the last change. Dragging elsewhere still moves the map.
- Tabs along the top: march or halt, patrol (round and round), pace (gears 1 to 5), rub out, and the next mech if there are several.
- On the ground a table commands mechs standing within 128 blocks, and keeps showing those it has sent off. Aboard a mech it lists that mech first.
- The red line is the order. The thin graphite line is the way the mech has found.
- A pilot in the seat always has the last word. The route goes on when they leave it.

## How a mech finds its way

Three plans, one inside the other. Each is thought out off the game's thread.

| Plan | Reach | Made from |
|---|---|---|
| `Overland` | between two stops | the 1:1 world's own map, 32 to 256 blocks a cell: round lakes, bays, cliffs and thick woods. Other worlds: a straight line |
| `Trail` | 64 blocks about the mech, every 2.5 s | the real blocks, in cells a third of a leg wide |
| `Navigator.follow` | the next few steps | turns toward a point a leg's length ahead on the trail |

`Trail` finds trunks, walls and boulders by lowering and raising the heights again (a morphological opening): what disappears is narrower than a hill and taller than a step. It keeps half the hull's width off them. Feet ignore water, so water deeper than 0.45 of a leg counts as shut.

If a mech makes no headway for 4.5 s it marks the spot, backs off and looks again. After six tries it rests for 30 s and the table shows it. A stop it can't reach (in a lake, inside a cliff) is passed as near as the land allows.

Orders are saved with the world. A mech on a route keeps its land loaded with nobody near, at most four at once (`-Delysium.routes.alone=N`), and goes on after a restart.

Two players may use one table: a drawing made over a route that another has just changed is dropped, and the table shows theirs. A mech taken apart on its way is given up after a minute, and the table shows a question mark until its route is cleared.

The screens have no writing but the distance still to go, heights and names that players gave. `Signs` holds a small sign for each state. A new state needs one there, and no words.

On the sky table `Lights` turns every icon of the atlas into light as it is first drawn: paper to light, ink to shade, and the accent of a marker in the color its owner gave it. A new icon needs nothing done for it.

Woods cost more the wider the hull: a narrow mech walks between the trunks at about half its pace, one of 13 blocks or more, or with six legs, hardly gets through. So a long route goes round where that is the quicker way. How thick they stand comes from the generator's own map of tree cover (`FarLand.Woods`), pixels of 64 blocks.

Limits: it does not push trees over, so dense forest with no way round stops it, and so does one it meets on a leg shorter than 128 blocks. It plans on the surface only, so it doesn't use caves, bridges under roofs or tunnels.

`Route.Stop` has a height that mechs ignore.

## The sky table

For Create Aeronautics airships. Without that mod the table has no recipe and lists nothing.

- Craft it from the Atlas, an amethyst shard, a copper ingot and five planks. The Atlas goes into it. It is one block.
- Over it stands the land in relief, one and a half blocks wide, with the routes above it at their heights and a dart for each ship (`SkyRenderer`).
- Using it opens the same map as a blueprint. The strip along the foot shows the land and the route from the side: drag a stop up or down there, or turn the wheel over it (5 blocks a notch, 1 with Ctrl). Heights are the keel's.
- **Relief** (the last tab, remembered) turns the page into the hologram (`ReliefView`). Drag the land to turn and tilt it, Shift+drag to move it, the wheel zooms. Click the land to add a stop, pull a stop's mark for its height and its ring on the land for its place, right-click removes it.
- The atlas's markers stand in it as pins of their own color on a dot of light; a marker with no color takes its picture's. The atlas's button for hiding markers hides them here too.
- **Land** (a tab): it comes down at the last stop, on ground that is flat and dry, and otherwise hovers there, with a sign for it.
- A ship that can't stop because no lever reaches one of its screws any more circles over the spot, rather than sailing on for ever.
- With a shader the surface of the hologram is dimmer, more so in the dark (`Shaders`, `Show.body`): a shader opens its eye and would make milk of it.
- A new stop is as high as the one before it, and at least 12 blocks over the land.

### How a ship is flown

It works the ship's own throttle levers and steering wheels, as a pilot would. Nothing else pushes it.

| Part | What it does |
|---|---|
| `Helm.learn` | once per ship, 40 to 70 s on the ground: moves each lever and wheel and reads what that changes in propellers, burners and rudders. Saved (`Lessons`). Learned again when the ship is rebuilt, or a rudder no longer stands as its wheel says |
| `Ship.fly` | height, heading and speed wanted, four times a second. Flies 8 blocks over whatever stands higher than the drawn line, and starts to climb early enough. Uses blocks where loaded, the 1:1 world's map beyond |
| `Helm.steer` | finds the settings that come nearest to that |

- Full power can lift the nose until the ship stands on its tail (screws far below the balloon). It eases off as the nose rises.
- Clutches are on or off, so half power is a pulse.
- A ship with a rudder turns only under way, and passes a stop it can't turn into.
- A hand on any lever or wheel takes over; the autopilot waits 10 s after the last touch. After the last stop it hovers until somebody takes over.
- `WheelMidTurnMixin` mends a fault of Aeronautics: a wheel saved in the middle of a turn came back out of step with its rudder, for hands as for the autopilot.
- Needs a lever or wheel for everything it is to control. A ship that can't be both pushed and turned that way is reported as such.

Limits: it climbs over things and never flies round or under them, and doesn't see other ships.

## Screens

Three levels of map, three frames, with the buttons in the same places: the atlas in the hand is a book, the war table is wood with iron straps, the sky table an instrument of copper and slate (`Frames`).

- All light on a page goes to the game in one piece (`Glow.begin`, `end`). The game checks each rectangle against all others: with 200 markers a frame took 250 ms one by one, and 15 ms together (on a slow cloud processor).
- `LayersForgottenMixin` mends a fault of Create Fly: `EntityBlockMultipleLayer.clear` forgets to set its index back, and the client crashes in `recycleAll`.
- Turned to another dimension's map, a table draws no route and takes no clicks.
- Under a roof, as in the Nether, both followers look for the ground below themselves, not for the top of the world.

## Building and testing

`build.sh` writes `../create-mods/elysium_routes.jar` (it needs Sable, so it ships only with Create). `gen_assets.py` writes the models, recipe and names; every texture is vanilla's.

- `test/run.py JAR SABLE`: ten courses on a flat server with nobody online (wall, pocket, pond, grove, a stop inside stone, a table aboard, a mech taken apart, a base on 24-block legs), 1 min; it needs `-Delysium.routes.alone=20` in TRIAL. `SAVE=1` stops it on the way and starts it again.
- `test/film.py OUT JAR SABLE`: the real client, drawn on with the mouse, with pictures, 2 min. `FILM=-Dfilm.aboard=true` only looks at a table aboard a mech.
- `test/earth.sh PACK OUT`: the whole pack on the 1:1 world. The player leaves at once, then the server restarts. `MAIN=EarthVoyage` for the airship.
- `TEST=Voyage test/run.py JAR AERONAUTICS CREATE_FLY CONFIG_API`: nine airships (heights, a 55-block ridge, a rudder, a table aboard, landing, water below, a roof above, a lost lever, a lost burner); `TRIAL=-Dtrial.only=ridge` picks one, 1 to 2 min. `SAVE=1` as above.
- `MAIN=EarthWoods BOOTS=play test/earth.sh ...`: plans routes across the real Jemez and compares the woods on them with the straight line.
- `MAIN=SkyFilm test/film.py ...`: the sky table in the real client. Its head says what it needs.
