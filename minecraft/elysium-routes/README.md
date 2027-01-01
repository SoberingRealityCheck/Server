# Elysium Routes: the war table

Draw a route on the map in red charcoal, and a mech (`../elysium-walkers`) walks it by itself.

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
| `Overland` | between two stops | the 1:1 world's own map, 32 to 256 blocks a cell: round lakes, bays and cliffs. Other worlds: a straight line |
| `Trail` | 64 blocks about the mech, every 2.5 s | the real blocks, in cells a third of a leg wide |
| `Navigator.follow` | the next few steps | turns toward a point a leg's length ahead on the trail |

`Trail` finds trunks, walls and boulders by lowering and raising the heights again (a morphological opening): what disappears is narrower than a hill and taller than a step. It keeps half the hull's width off them. Feet ignore water, so water deeper than 0.45 of a leg counts as shut.

If a mech makes no headway for 4.5 s it marks the spot, backs off and looks again. After six tries it rests for 30 s and the table says so. A stop it can't reach (in a lake, inside a cliff) is passed as near as the land allows.

Orders are saved with the world. A mech on a route keeps its land loaded with nobody near, at most four at once (`-Delysium.routes.alone=N`), and goes on after a restart.

Two players may use one table: a drawing made over a route that another has just changed is dropped, and the table shows theirs. A mech taken apart on its way is given up after a minute, and the table says so until its route is cleared.

Limits: it does not push trees over, so dense forest stops it. It plans on the surface only, so it doesn't use caves, bridges under roofs or tunnels.

`Route.Stop` has a height that mechs ignore. It is there for airships.

## Building and testing

`build.sh` writes `../create-mods/elysium_routes.jar` (it needs Sable, so it ships only with Create). `gen_assets.py` writes the models, recipe and words; every texture is vanilla's.

- `test/run.py JAR SABLE`: ten courses on a flat server with nobody online (wall, pocket, pond, grove, a stop inside stone, a table aboard, a mech taken apart, a base on 24-block legs), 1 min; it needs `-Delysium.routes.alone=20` in TRIAL. `SAVE=1` stops it on the way and starts it again.
- `test/film.py OUT JAR SABLE`: the real client, drawn on with the mouse, with pictures, 2 min. `FILM=-Dfilm.aboard=true` only looks at a table aboard a mech.
- `test/earth.sh PACK OUT`: the whole pack on the 1:1 world. The player leaves at once, then the server restarts.
