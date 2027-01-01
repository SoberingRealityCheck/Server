# Elysium Pottery

Pots thrown by hand on a wheel. Each is its own shape and its own surface; none has a texture or model of its own on disk.

- `clay/` is plain Java with no game in it. `Throwing` is the clay under the hands: a fixed amount, pressed on one side while the wheel carries the others past, so unsteady hands leave rings, dips and a lean. It never collapses. `Strap` is a handle being pulled: one smooth curve that follows the hand late, never springs, and keeps its clay. Both end up in a `Form`: twelve radii for each pixel of height, the rim, and handles as thirteen points.
- `Pot` is all that is saved: form, clay, seed, paint, coats of glaze, firing. `Shape` turns it into twelve-sided rings with square half-pixel texels, one ring where the wall is nearly straight. `Surface` works out each texel from the glaze's makeup, heat, smoke, ash and the seed. The foot is always left bare.
- `client/PotSkin` bakes a pot once into a texture shared by 64, so many pots are drawn together. Glaze shines panel by panel, with or without a shader.
- `client/ThrowScreen` is the view at the wheel. `client/Filling` draws what is in a pot, in the food's own colours.

- `client/PaintScreen` paints on the pot itself with the palette of Joy of Painting, if that mod is there. `client/CloseUp` is what it shares with the wheel.
- `Glazing` turns materials into a glaze by `glazes.json`; add a material there and it gets a jar on the glazing bench (`client/MixScreen`). The bench's test tiles are made by the same `Surface` that colours pots. The server checks every mix (`MixPayload`).
- `Chamber` is the closed space above a firebox. `FireboxEntity` burns; the height of a pot in the chamber, the openings and the fuel decide its heat, smoke and ash. Firing never breaks a pot, and never touches a finished one. Nothing says in words how it goes: `FireboxRenderer` shows the fuel burning down, `SpyBlock` the colour of the heat (`Heat`), `ConeBlock` how hot it has been in that place, and `DamperBlock` how much air it gets, as does the smoke.
- No text in screens, tooltips or messages: what a glaze does is for the test tiles and the kiln to show.
- `client/Ship` finds where a pot aboard a Sable ship really is, by reflection, for the close-up views.
- `Vessel` is what a cup or bowl holds. Contents are stored in legal stacks, since the game cuts larger ones on reading. Eating from it leaves the same bottle or bowl behind as eating the food directly.
- `tools/bench_art.py` draws every picture in `textures/gui`.

`build.sh` compiles it. `tools/Sheet.java` draws pots without the game in two seconds; `tools/Hands.java` throws them with four pairs of hands. `test/run.py OUT SCENES` runs a real client, about a minute for two or three scenes: look table hand slots throw seeds shelf fill menu glaze mix kiln firing, and paint canyon with `--extra` the painting mod. `--pack` adds the whole pack. `test/duo.py` runs a server with two players. A pot's mesh is baked once. Sending 195 pots in view to the graphics card takes about 3 ms a frame on a slow cloud machine; `shelf` shows about 16 ms, but most of that is the processor drawing them in place of a graphics card.
