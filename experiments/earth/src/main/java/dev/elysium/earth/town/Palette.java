package dev.elysium.earth.town;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** What a building is made of. Walls are two or three blocks mixed; the frame is what shows once they have gone. */
record Palette(BlockState[] wall, BlockState trim, BlockState frame, BlockState slab, BlockState worn, BlockState glass, BlockState[] roof, boolean curtain) {
    static BlockState block(String name) {
        return BuiltInRegistries.BLOCK.getOptional(Identifier.withDefaultNamespace(name)).orElse(Blocks.STONE_BRICKS).defaultBlockState();
    }
    private static BlockState[] blocks(String names) {
        String[] n = names.split(" ");
        BlockState[] made = new BlockState[n.length];
        for (int i = 0; i < n.length; i++) made[i] = block(n[i]);
        return made;
    }

    private record Look(double share, BlockState[] wall, BlockState trim) {}
    private static Look look(double share, String wall, String trim) { return new Look(share, blocks(wall), block(trim)); }

    private static final Look[] LOW = {look(0.34, "bricks bricks granite", "smooth_stone"), look(0.16, "mud_bricks packed_mud mud_bricks", "stone_bricks"),
            look(0.1, "light_gray_terracotta mud_bricks", "stone_bricks"), look(0.16, "stone_bricks andesite cobblestone", "polished_andesite"),
            look(0.1, "white_terracotta calcite diorite", "stone_bricks"), look(0.14, "smooth_sandstone sandstone", "smooth_stone")};
    /** Walls of timber houses: the lower courses are stone, and what is left above is grey wood. */
    private static final Look[] TIMBER = {look(0.5, "stripped_spruce_wood spruce_planks spruce_planks", "cobblestone"), look(0.3, "stripped_pale_oak_wood stripped_birch_wood light_gray_terracotta", "stone_bricks"),
            look(0.2, "stripped_dark_oak_wood dark_oak_planks", "cobblestone")};
    private static final Look[] ADOBE = {look(0.45, "packed_mud mud_bricks packed_mud", "stripped_spruce_wood"), look(0.3, "light_gray_terracotta packed_mud", "stripped_oak_wood"),
            look(0.25, "smooth_sandstone white_terracotta", "stripped_spruce_wood")};
    private static final Look[] MID = {look(0.24, "calcite diorite polished_diorite", "smooth_stone"), look(0.2, "smooth_sandstone sandstone", "smooth_stone"),
            look(0.16, "mud_bricks packed_mud", "smooth_stone"), look(0.22, "bricks granite", "stone_bricks"), look(0.18, "stone_bricks andesite", "polished_andesite")};
    private static final Look[] TALL = {look(0.3, "polished_andesite andesite", "smooth_stone"), look(0.22, "light_gray_concrete stone", "polished_andesite"),
            look(0.16, "smooth_sandstone calcite", "smooth_stone"), look(0.16, "polished_deepslate deepslate_tiles", "polished_deepslate"), look(0.16, "gray_concrete deepslate_bricks", "polished_andesite")};
    private static final Look[] MATERIAL = {null, look(1, "bricks bricks granite", "smooth_stone"), look(1, "stone_bricks andesite", "polished_andesite"), look(1, "light_gray_concrete stone", "smooth_stone"),
            look(1, "calcite diorite", "smooth_stone"), look(1, "light_gray_concrete gray_concrete", "polished_deepslate"), null, look(1, "stripped_spruce_wood spruce_planks", "cobblestone")};
    /** Blocks with the mean colour of their texture, to match mapped colours. */
    private static final Object[][] COLOURS = {{"bricks", 0x976253}, {"granite", 0x956755}, {"mud_bricks", 0x89684F}, {"packed_mud", 0x8E6B50}, {"terracotta", 0x985E44}, {"brown_terracotta", 0x4D3324},
            {"red_terracotta", 0x8F3D2F}, {"light_gray_terracotta", 0x876B62}, {"polished_diorite", 0xC0C1C2}, {"orange_terracotta", 0xA15325}, {"stone_bricks", 0x7A797A}, {"stone", 0x7E7E7E},
            {"andesite", 0x888889}, {"diorite", 0xBCBCBC}, {"calcite", 0xDFE0DD}, {"deepslate_bricks", 0x464646}, {"gray_concrete", 0x36393D}, {"light_gray_concrete", 0x7D7D73},
            {"white_concrete", 0xCFD5D6}, {"tuff_bricks", 0x62675F}, {"sandstone", 0xD8CA9B}, {"white_terracotta", 0xD1B2A1}};
    private static final BlockState[] PANES = blocks("light_gray_stained_glass light_blue_stained_glass cyan_stained_glass brown_stained_glass light_gray_stained_glass");
    private static final BlockState[][] TILES = {blocks("deepslate_tiles polished_blackstone_bricks"), blocks("spruce_planks dark_oak_planks"), blocks("stone_bricks andesite"), blocks("bricks granite")};

    /** Frames of towers, some of them rusted steel, and of lower buildings. */
    private static final BlockState[] STEEL = blocks("polished_deepslate polished_deepslate light_gray_concrete light_gray_concrete stone polished_andesite tuff_bricks brown_terracotta"),
            CONCRETE = blocks("polished_andesite polished_andesite stone stone smooth_stone tuff_bricks light_gray_concrete"),
            RUSTED = blocks("brown_terracotta brown_terracotta granite tuff_bricks");

    private static BlockState[] nearest(int c) {
        int r = (c >> 8 & 15) * 17, g = (c >> 4 & 15) * 17, b = (c & 15) * 17;
        String[] best = new String[2];
        double[] far = {1e18, 1e18};
        for (Object[] one : COLOURS) {
            int rgb = (int) one[1];
            double d = 0.3 * sq((rgb >> 16) - r) + 0.59 * sq((rgb >> 8 & 255) - g) + 0.11 * sq((rgb & 255) - b);
            if (d < far[0]) { far[1] = far[0]; best[1] = best[0]; far[0] = d; best[0] = (String) one[0]; }
            else if (d < far[1]) { far[1] = d; best[1] = (String) one[0]; }
        }
        return new BlockState[]{block(best[0]), block(best[0]), block(best[1])};
    }
    private static double sq(double v) { return v * v; }

    static Palette of(Building b) {
        boolean small = b.kind == Building.HOUSE || b.kind == Building.SHED;
        Look[] table = b.height > 45 ? TALL : b.height > 14 ? MID : b.desert() && (small || b.roll(30) < 0.4) ? ADOBE : small && b.roll(30) < 0.55 ? TIMBER : LOW;
        Look look = table[table.length - 1];
        double r = b.roll(31);
        for (Look l : table) if ((r -= l.share) < 0) { look = l; break; }
        boolean curtain = b.material == 6 || b.height > 45 && b.kind != Building.FLATS && b.material == 0 && b.wallColour == 0 && b.roll(32) < 0.7;
        if (b.material < MATERIAL.length && MATERIAL[b.material] != null) look = MATERIAL[b.material];
        BlockState[] wall = b.wallColour != 0 ? nearest(b.wallColour) : look.wall;
        BlockState[] frames = b.roll(38) < 0.75 * b.decay.salt() ? RUSTED : b.height > 45 ? STEEL : CONCRETE;
        BlockState frame = frames[(int) (b.roll(33) * frames.length)];
        BlockState[] roof = b.roofColour != 0 ? nearest(b.roofColour) : TILES[(int) (b.roll(34) * TILES.length)];
        return new Palette(wall, look.trim, frame, block(b.roll(35) < 0.6 ? "smooth_stone" : "andesite"), block(b.roll(36) < 0.5 ? "cobblestone" : "tuff"), PANES[(int) (b.roll(37) * PANES.length)], roof, curtain);
    }
}
