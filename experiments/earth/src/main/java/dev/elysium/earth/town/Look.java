package dev.elysium.earth.town;

import dev.elysium.earth.gen.Noise;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * What a station is made of. Stations of one line lean towards one look, and each line keeps its colour.
 *
 * @param stairs steps, and the feet and heads of pillars
 */
record Look(BlockState[] wall, BlockState[] vault, BlockState rib, BlockState pillar, BlockState stairs, BlockState slab, BlockState floor, BlockState tile, BlockState edge, BlockState rail, BlockState trim, boolean coffers) {
    private static BlockState b(String n) { return Palette.block(n); }
    private static BlockState[] all(String names) { String[] n = names.split(" "); BlockState[] s = new BlockState[n.length]; for (int i = 0; i < n.length; i++) s[i] = b(n[i]); return s; }

    private static final Look[] LOOKS = {
            // Glazed tile and brick
            new Look(all("calcite calcite white_concrete diorite"), all("bricks bricks granite"), b("polished_diorite"), b("polished_diorite"), b("polished_diorite_stairs"), b("polished_diorite_slab"), b("smooth_stone"), b("polished_andesite"), b("smooth_sandstone"), b("iron_bars"), b("polished_blackstone_bricks"), false),
            // Thin clay tile laid as vaults
            new Look(all("smooth_sandstone sandstone smooth_sandstone"), all("mud_bricks mud_bricks packed_mud terracotta"), b("cut_sandstone"), b("chiseled_sandstone"), b("smooth_sandstone_stairs"), b("smooth_sandstone_slab"), b("polished_granite"), b("smooth_sandstone"), b("cut_sandstone"), b("sandstone_wall"), b("polished_granite"), false),
            // Bare concrete in coffers
            new Look(all("light_gray_concrete smooth_stone light_gray_concrete stone"), all("light_gray_concrete light_gray_concrete smooth_stone"), b("smooth_stone"), b("polished_andesite"), b("polished_andesite_stairs"), b("smooth_stone_slab"), b("bricks"), b("bricks"), b("polished_granite"), b("polished_andesite"), b("gray_concrete"), true),
            // Marble hall
            new Look(all("calcite quartz_bricks calcite smooth_quartz"), all("calcite white_terracotta calcite"), b("quartz_bricks"), b("quartz_pillar"), b("smooth_quartz_stairs"), b("smooth_quartz_slab"), b("polished_andesite"), b("polished_blackstone"), b("polished_granite"), b("diorite_wall"), b("polished_granite"), true),
            // Black stone
            new Look(all("deepslate_tiles polished_deepslate deepslate_tiles"), all("polished_deepslate deepslate_bricks polished_deepslate"), b("polished_blackstone"), b("polished_deepslate"), b("polished_deepslate_stairs"), b("polished_deepslate_slab"), b("polished_andesite"), b("polished_deepslate"), b("smooth_sandstone"), b("polished_deepslate_wall"), b("chiseled_deepslate"), false),
            // Green tile
            new Look(all("tuff_bricks prismarine_bricks prismarine_bricks polished_tuff"), all("tuff_bricks polished_tuff tuff"), b("dark_prismarine"), b("polished_tuff"), b("polished_tuff_stairs"), b("polished_tuff_slab"), b("polished_tuff"), b("dark_prismarine"), b("cut_sandstone"), b("polished_tuff_wall"), b("oxidized_cut_copper"), false)};
    private static final String[] COLOURS = {"red", "blue", "orange", "green", "purple", "yellow", "cyan", "brown", "magenta", "light_blue", "lime", "gray"};

    static Look of(Noise noise, int line, int id) {
        double r = noise.hash(id, line, 511) < 0.55 ? noise.hash(line, 7, 512) : noise.hash(id, 9, 513);
        return LOOKS[(int) (r * LOOKS.length)];
    }

    /** The same colour in glass, for thin signs. */
    static BlockState glass(int line) { return b(COLOURS[Math.floorMod(line, COLOURS.length)] + "_stained_glass_pane"); }
    /** The line's own colour, faded: terracotta. */
    static BlockState colour(int line) { return b(COLOURS[Math.floorMod(line, COLOURS.length)] + "_terracotta"); }

    static BlockState pick(BlockState[] of, double r) { return of[Math.min(of.length - 1, (int) (r * of.length))]; }

    static BlockState step(BlockState stairs, net.minecraft.core.Direction up) { return stairs.setValue(BlockStateProperties.HORIZONTAL_FACING, up); }
    static BlockState under(BlockState stairs, net.minecraft.core.Direction to) { return step(stairs, to).setValue(BlockStateProperties.HALF, net.minecraft.world.level.block.state.properties.Half.TOP); }
    static BlockState upper(BlockState slab) { return slab.setValue(BlockStateProperties.SLAB_TYPE, net.minecraft.world.level.block.state.properties.SlabType.TOP); }
}
