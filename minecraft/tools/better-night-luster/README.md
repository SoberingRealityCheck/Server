# Better Night sky under Luster (local patch, prototype)

Better Night is a vanilla resource pack made of core shaders. Iris shaderpacks
replace the sky, so with shaders on it shows nothing but its moon texture.
`patch_luster.py` makes a local copy of Luster v1.1b that draws Better Night's
stars, constellations, star labels, aurora and shooting stars in Luster's own
sky pass.

```
python3 patch_luster.py <path>/Luster_v1.1b.zip <path>/Better_Night_v1.8_elysium.zip
```

It writes `Luster_v1.1b_BetterNight.zip` next to the Luster zip. Select it
under Video Settings > Shader Packs. Keep the Better Night resource pack on:
it still supplies the moon and the sky with shaders off. Both input zips stay
unchanged, and this folder carries only the glue code.

## What the patch changes

- Adds `shaders/lib/betternight/better_night.glsl`: Better Night's
  `noise`, `aurora`, `stars` (with `star_sprites`, `star_font`, `custom`) and
  `shooting_stars` includes, flattened, plus `bn_luster_main.glsl`. A small shim
  maps the vanilla names Better Night reads (`ProjMat`, `ModelViewMat`,
  `ScreenSize`, `GameTime`, `playerPos`) onto uniforms Luster's `deferred5`
  pass already declares.
- `lib/atmos/sky.glsl`: in the overworld `draw_sky`, under `PROGRAM_DEFERRED4`
  (the main sky pass), Luster's `draw_stars` call is replaced by the Better Night
  layer. The colour goes from sRGB to Luster's linear working space and is
  masked by the sun/moon texture, then gets Luster's atmosphere transmittance,
  rain fade and clouds like the stars it replaces. Reflections and the End are
  untouched.
- Settings, in Atmosphere: `Better Night Sky` (on), `Better Night Brightness`
  (1.0) and `Better Night Sky Rotation` (off).

Better Night's own settings (seed, density, labels, aurora) are in the
generated `better_night.glsl`, the same constants as its `config.glsl`. Edits
to the resource pack's `config.glsl` or `custom.glsl` reach Luster when the
patch is run again.

## Choices and known limits

- Stars stay fixed by default, as Better Night does without shaders. With
  rotation on, the field turns with Iris's celestial rotation
  (`Ry(-90) Rz(sunPathRotation) Rx(sunAngle)`), built from the smooth
  `sunAngle`. Luster's own stars use `shadowModelView`, which steps every
  2 degrees (`shadowIntervalSize`), so it is not reused.
- Night fade: sun 0.10 to 0.23 below the horizon (sun_dir.y), which is about
  where vanilla's sky luma crosses Better Night's 0.10 to 0.02 mask.
- Pixel art is drawn at Luster's render scale. The default `RESOLUTION_SCALE`
  is 0.85, so TAAU upscales it and the 1 px stars come out slightly soft. Set
  Resolution Scale to 1.00 for crisp pixels.
- Purkinje shift and auto exposure act on the result. Tune with Better Night
  Brightness.
- Pixel size comes from the projection, not `fwidth`, because the sky is
  drawn in a branch of a fullscreen pass.

## Checks done

- The patched `world0/deferred5.fsh` (all includes expanded, both rotation
  settings) and every other world0 program compile with glslangValidator. The
  error count matches the unpatched pack.
- `better_night.glsl` rendered standalone on Mesa: stars, aurora, and at an
  8 degree FOV Betelgeuse with its label and constellation links, centred
  where `custom.glsl` puts it. With rotation on, the field moves and the aurora
  stays put.
- Not yet tested in game (Iris, Luster v1.1b, GLA on macOS).

## Licences

- Luster v1.1b's `LICENSE` allows modification for personal use, and
  redistribution of derivative works in a non-commercial modpack, but not on
  Modrinth or CurseForge. Photon's licence, which it builds on, has the same
  terms. A local patch is the conservative route. Shipping the patched zip in
  the private pack's overrides would also fit those terms.
- Better Night has no licence file, and its Modrinth page was not public on
  2026-12-22. The patch reads the player's copy and does not redistribute it.
- Complementary Reimagined (License 1.8) allows modpacks to include it only
  unmodified, and a modified copy only as a renamed pack that looks noticeably
  different in daytime. Modifying it for personal use is not granted, so there
  is no Complementary version of this patch. Technically it would be similar:
  stars are drawn in `gbuffers_skybasic` by `GetStars`.
