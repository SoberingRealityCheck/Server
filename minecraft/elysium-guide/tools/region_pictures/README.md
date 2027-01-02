# Region pictures

One chosen picture per ecoregion, shown in the guide's contents and at the top of each chapter.
They are screenshots of our own 1:1 world with the whole pack and Illuminate, taken by a camera, not by a player.

- `views.txt`: the chosen viewpoint of each region, as
  `r<ecoregion id><try>:x=<x>,z=<z>,<blocks above the ground>,<yaw>,<pitch>`.
  An optional `crop=<left>,<top>,<width>` cuts a part out of the screenshot. Viewpoints were picked from the elevation map for relief and water, then checked by eye.
- `python3 pack.py SHOTS`: turns `SHOTS/r<id><try>.png` (960 x 540, hour 6000) into
  `assets/elysium_guide/regions/<id>.jpg`.

Canyon Country (429) shows the camp at the spawn, taken in a copy of the server's world.

To replace one, change its line, take that screenshot, run `pack.py` and build the mod.
Regions without a picture: 568 Clipperton (under our higher sea), 686 (outside the North America map)
and 9001 Spore Fields (Nether).
