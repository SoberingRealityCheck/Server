package dev.elysium.earth.gen;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.stream.IntStream;
import javax.imageio.ImageIO;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;

/** The far view's ground seen from above, to check borders between regions, shores and where woods stand. For checks. */
final class MapPicture {
    private static final int SEA = 0x2A4F86;

    /** @param set x,z,blocks per pixel (a power of two),pixels,OUT.png */
    static void draw(EarthGenerator gen, String set) throws IOException {
        String[] p = set.split(",");
        int step = Integer.parseInt(p[2]), size = Integer.parseInt(p[3]), level = Math.min(8, Integer.numberOfTrailingZeros(step));
        int x0 = Integer.parseInt(p[0]) - size / 2 * step, z0 = Integer.parseInt(p[1]) - size / 2 * step;
        // Whole squares lie in whole tiles.
        x0 -= Math.floorMod(x0, 16 * step); z0 -= Math.floorMod(z0, 16 * step);
        int left = x0, back = z0;
        BufferedImage picture = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
        // Square by square, so that neighbouring pixels share their tiles.
        int side = 16, across = (size + side - 1) / side;
        IntStream.range(0, across * across).parallel().forEach(block -> {
            int[] ground = new int[2], west = new int[2];
            for (int n = 0; n < side * side; n++) {
                int i = block % across * side + n % side, j = block / across * side + n / side;
                if (i >= size || j >= size) continue;
                int x = left + i * step, z = back + j * step, color;
                try {
                    gen.farGround(level, x, z, ground);
                    if (ground[1] < -1000 && gen.atSea(x, z)) { picture.setRGB(i, j, SEA); continue; }    // no tile, or the edge of one
                    gen.farGround(level, x - step, z - step, west);
                    var surface = gen.farSurface(level, x, z, ground[0], ground[1], 0);
                    BlockState crown = ground[1] > ground[0] ? null : gen.farCanopy(surface, x, z, step), top = crown != null ? crown : surface.top();
                    var biome = surface.biome().value();
                    if (ground[1] > ground[0]) color = ground[1] == gen.seaLevel() ? SEA : 0x3F6FB5;
                    else if (top.is(Blocks.GRASS_BLOCK)) color = biome.getGrassColor(x, z);
                    else if (top.getBlock() instanceof LeavesBlock) color = dark(biome.getFoliageColor(), 0.55);
                    else color = top.getMapColor(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).col;
                    if (ground[1] <= ground[0]) color = dark(color, Math.clamp(0.85 + 0.45 * (ground[0] - west[0]) / Math.min(step, 256 + step / 24), 0.45, 1.15));
                } catch (TileSource.Missing late) {
                    color = 0xFF00FF;
                }
                picture.setRGB(i, j, color);
            }
        });
        ImageIO.write(picture, "png", new File(p[4]));
        System.out.println("[earth] drew " + p[4]);
    }

    private static int dark(int color, double by) {
        int out = 0;
        for (int shift = 0; shift < 24; shift += 8) out |= Math.min(255, (int) ((color >> shift & 255) * by)) << shift;
        return out;
    }
}
