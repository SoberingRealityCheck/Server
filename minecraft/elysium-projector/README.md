# Old projector

A lamp of the buried computers that still throws its picture: tables of signs, loose signs and broken rings.

- The picture lands on whatever is in front of it, block by block, and bends over pipes, corners and rubble.
- Whatever stands in the beam casts a shadow, and a ring turns to face a player who steps into it.
- The signs are made up from strokes by a seed (`Picture.java`). They say nothing, on purpose.
- It lights the wall behind the picture in plain bone white. Minecraft's own block light comes out orange in
  Illuminate, so the client draws the lit faces again, thin enough that Illuminate adds them to what is there.
- The power sags and drops out now and then.

It draws only within 72 blocks of a player, and looks for the walls a few rays at a time (`Screen.java`).
The generator hangs them in control rooms, in some other rooms and on the core (`Mind.java`, `Wing.java`); without this
mod it leaves them out. A broken one drops itself and can be hung elsewhere.

Build with `build.sh`. Both sides need the jar. `/setblock ~ ~ ~ elysium_projector:projector[facing=north]`.
