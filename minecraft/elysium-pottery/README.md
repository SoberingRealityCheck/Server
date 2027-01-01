# Elysium Pottery

Pots thrown by hand on a wheel. Each is its own shape and its own surface; none has a texture or model of its own on disk.

- `clay/` is plain Java with no game in it. `Throwing` is the clay under the hands: a fixed amount, so wider means lower, and it never collapses. `Pot` is all that is saved: radii, handle, clay, seed, paint, coats of glaze, firing. `Shape` turns it into eight-sided rings with square half-pixel texels. `Surface` works out each texel from the glaze's makeup, heat, smoke, ash and the seed. The foot is always left bare.
- `client/PotSkin` bakes a pot once into a texture shared by 64, so many pots are drawn together. Glaze shines panel by panel, with or without a shader.
- `client/ThrowScreen` is the view at the wheel. `client/Filling` draws what is in a pot, in the food's own colours.

Not built yet: the kiln, mixing and dipping glazes, painting, and filling, eating and drinking.

`build.sh` compiles it. `tools/Sheet.java` draws pots without the game in two seconds. `test/run.py OUT look table hand slots throw seeds shelf` runs a real client, about a minute for two or three scenes.
