# Create, made of Matcha's metals

Scripts that fit Create (Create Fly 6.0.9, MC 26.2) and Create Aeronautics to Matcha Flavoured 1.12.5.
They write a datapack (recipes) and a resource pack (textures and names).

## Which metal is where

| Create had | Now | Cost |
|---|---|---|
| Andesite alloy, andesite casing | Machine Steel, Steel Casing | 1 Steel + 3 of any common stone makes 5; the mixer makes 6 from 2 stone |
| Iron sheet | Steel sheet | 1 Steel makes 2 |
| Brass ingot, brass sheet | Hepatizon Sheet | 1 Hepatizon Alloy (9 ingots) makes 12 |
| Electron tube | Electrum Tube | glass, silver, steel sheet make 3; with one Electrum they make 32 |
| Precision mechanism | same item, Shakudo look | 1 thinking machine, 1 Shakudo, cog, large cog, tube, press. Makes 8, never fails |
| Wand of symmetry | Adamant in place of a brass block | |
| Zinc | gone; silver takes its place in recipes and in the crushing line | |

- Only the precision mechanism, and machines made with one, need a found part (the thinking machine from `elysium_gear`).
  These machines are plum colored. Without that mod Create's own mechanism recipe applies.
- A heated mixer makes Steel, Hepatizon, Shakudo and Electrum, the last three with a 50% chance of a second one.
- Matcha reuses vanilla items under new names (Shakudo is the shulker shell). `recipes.py` lists the names, and removes
  or changes the Create recipes that gave a wrong result because of that: emerald ore gives silver, not money, and a
  crushed blaze rod gives Estus Ash, since blaze powder vanishes on pickup.

## Build

    ./build.sh CREATE_JAR MATCHA_DATAPACK_ZIP OUT_DIR [AERONAUTICS_PORT_JAR AERONAUTICS_OFFICIAL_JAR]

Needs Python 3 with Pillow and numpy. Takes about 6 seconds.

- `create-matcha-data.zip`: datapack. Load it above Create, Aeronautics and Matcha.
- `create-matcha-art.zip`: resource pack. Load it above Create and Aeronautics. **Do not commit or publish it**:
  it is recolored Create art, which is All Rights Reserved. It also holds Create's screens in Matcha's brown
  (`elysium-screens/make.py --create`).

## Change the look

`palette.json` maps Create's andesite, brass and tube colors to four ramps and lists files that need their own rule.
`recolor.py` swaps exact palette colors by brightness, so shading is kept. To try another palette: `PALETTE=other.json ./build.sh ...`.

After a Create update, run the build again. `recipes.py` stops if a recipe it replaces has gone.
