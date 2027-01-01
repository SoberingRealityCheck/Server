# Elysium Pottery

Pots thrown by hand on a wheel. Each is its own shape and its own surface; none has a texture or model of its own on disk.

- `clay/` is plain Java with no game in it. `Throwing` is the clay under the hands: a fixed amount, so wider means lower, and it never collapses. `Pot` is all that is saved: radii, handle, clay, seed, paint, coats of glaze, firing. `Shape` turns it into eight-sided rings with square half-pixel texels. `Surface` works out each texel from the glaze's makeup, heat, smoke, ash and the seed. The foot is always left bare.
- `client/PotSkin` bakes a pot once into a texture shared by 64, so many pots are drawn together. Glaze shines panel by panel, with or without a shader.
- `client/ThrowScreen` is the view at the wheel. `client/Filling` draws what is in a pot, in the food's own colours.

- `client/PaintScreen` paints on the pot itself with the palette of Joy of Painting, if that mod is there. `client/CloseUp` is what it shares with the wheel.
- `Glazing` turns materials into a glaze by `glazes.json`; add a material there and it gets a jar on the glazing bench (`client/MixScreen`). The bench's test tiles are made by the same `Surface` that colours pots. The server checks every mix (`MixPayload`).
- `Chamber` is the closed space above a firebox. `FireboxEntity` burns; the height of a pot in the chamber, the openings and the fuel decide its heat, smoke and ash. Firing never breaks a pot, and never touches a finished one. `client/KilnSlate` shows the state of the kiln one looks at.
- `Vessel` is what a cup or bowl holds. Contents are stored in legal stacks, since the game cuts larger ones on reading. Eating from it leaves the same bottle or bowl behind as eating the food directly.
- `tools/bench_art.py` draws every picture in `textures/gui`.

`build.sh` compiles it. `tools/Sheet.java` draws pots without the game in two seconds. `test/run.py OUT SCENES` runs a real client, about a minute for two or three scenes: look table hand slots throw seeds shelf fill menu glaze mix kiln, and paint canyon with `--extra` the painting mod. `--pack` adds the whole pack. `test/duo.py` runs a server with two players.
