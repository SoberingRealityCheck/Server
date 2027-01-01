# Region pictures

One chosen picture per ecoregion, shown in the guide's contents and at the top of each chapter.
They are screenshots of our own 1:1 world with the whole pack and Illuminate, taken by a camera, not by a player.

- `views.txt`: the chosen viewpoint of each region, as
  `r<ecoregion id><try>:x=<x>,z=<z>,<blocks above the ground>,<yaw>,<pitch>`.
  Viewpoints were picked from the elevation map for relief and water, then checked by eye.
- `python3 pack.py SHOTS`: turns `SHOTS/r<id><try>.png` (960 x 540, hour 6000) into
  `assets/elysium_guide/regions/<id>.jpg`.

To replace one, change its line, take that screenshot, run `pack.py` and build the mod.
Regions without a picture: 568 Clipperton (under our higher sea), 686 (outside the North America map)
and 9001 Spore Fields (Nether).
