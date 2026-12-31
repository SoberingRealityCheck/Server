package dev.elysium.earthtest;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;
import javax.imageio.ImageIO;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * -Dearthtest.nether=name,x,z,size;...: makes each part of the Nether and draws it into nether/name.png as three maps side by
 * side: the floor as seen from the middle of the cave, the roof as seen from below, and the biomes. Shaded by height, north up.
 * The log has the time a chunk took and each biome's share.
 */
public final class NetherSurvey extends SurvivalTest {
    private static final int MIDDLE = 62, TOP = 122;

    @Override public void onInitialize() {
        if (System.getProperty("earthtest") == null || System.getProperty("earthtest.nether") == null) return;
        start(() -> section("nether", () -> {
            for (String place : System.getProperty("earthtest.nether").split(";")) survey(place.split(","));
        }));
    }
    @Override boolean wanted() { return false; }

    private void survey(String[] p) {
        int size = Integer.parseInt(p[3]) & ~15, x0 = (Integer.parseInt(p[1]) - size / 2) & ~15, z0 = (Integer.parseInt(p[2]) - size / 2) & ~15;
        BufferedImage image = new BufferedImage(size * 3 + 16, size, BufferedImage.TYPE_INT_RGB);
        Map<String, Integer> biomes = new TreeMap<>(), blocks = new HashMap<>();
        long spent = 0, worst = 0;
        for (int cz = 0; cz < size; cz += 16) for (int cx = 0; cx < size; cx += 16) {
            int x = x0 + cx, z = z0 + cz, ix = cx, iz = cz;
            long[] took = {0};
            on(() -> {
                ServerLevel level = server.getLevel(Level.NETHER);
                long start = System.nanoTime();
                LevelChunk chunk = level.getChunk(x >> 4, z >> 4);
                took[0] = System.nanoTime() - start;
                draw(level, chunk, x, z, image, ix, iz, size, biomes, blocks);
                return null;
            });
            spent += took[0];
            worst = Math.max(worst, took[0]);
        }
        File out = new File("nether/" + p[0] + ".png");
        out.getParentFile().mkdirs();
        try { ImageIO.write(image, "png", out); } catch (IOException e) { throw new java.io.UncheckedIOException(e); }
        int chunks = size / 16 * (size / 16);
        StringBuilder top = new StringBuilder();
        blocks.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(14).forEach(e -> top.append(' ').append(e.getKey()).append(' ').append(e.getValue() * 1000 / (size * size)));
        check(p[0], true, String.format("%d chunks, %.1f ms each, worst %d ms; biomes %s; floor and roof per 1000:%s", chunks, spent / 1e6 / chunks, worst / 1_000_000, biomes, top));
    }

    private static void draw(ServerLevel level, LevelChunk chunk, int x0, int z0, BufferedImage image, int ix, int iz, int size, Map<String, Integer> biomes, Map<String, Integer> blocks) {
        var at = new BlockPos.MutableBlockPos();
        for (int dz = 0; dz < 16; dz++) for (int dx = 0; dx < 16; dx++) {
            int x = x0 + dx, z = z0 + dz;
            // Starts in the open nearest the middle; a column that is solid there shows as dark.
            int y = MIDDLE;
            boolean open = false;
            for (int away = 0; away < 28 && !open; away++) for (int s : new int[]{-1, 1}) {
                if (chunk.getBlockState(at.set(x, MIDDLE + s * away, z)).isAir()) { y = MIDDLE + s * away; open = true; break; }
            }
            int low = y, high = y;
            while (low > 1 && chunk.getBlockState(at.set(x, low, z)).isAir()) low--;
            BlockState floor = chunk.getBlockState(at.set(x, low, z));
            int floorColor = floor.getMapColor(level, at).col;
            while (high < TOP && chunk.getBlockState(at.set(x, high, z)).isAir()) high++;
            BlockState roof = chunk.getBlockState(at.set(x, high, z));
            int roofColor = roof.getMapColor(level, at).col;
            if (floor.is(Blocks.LAVA)) floorColor = 0xFF6A00;
            double dark = open ? 1 : 0.35;
            image.setRGB(ix + dx, iz + dz, shade(floorColor, dark * (0.55 + 0.45 * Math.clamp((low - 24) / 50.0, 0, 1))));
            image.setRGB(size + 8 + ix + dx, iz + dz, shade(roofColor, dark * (0.4 + 0.6 * Math.clamp((high - 60) / 60.0, 0, 1))));
            String biome = level.getBiome(at.set(x, 40, z)).unwrapKey().map(k -> k.identifier().toString()).orElse("?");
            biomes.merge(biome, 1, Integer::sum);
            image.setRGB(2 * size + 16 + ix + dx, iz + dz, java.awt.Color.HSBtoRGB((biome.hashCode() * 0x9E3779B9 >>> 8) / (float) (1 << 24), 0.6f, 0.9f) & 0xFFFFFF);
            for (BlockState s : new BlockState[]{floor, roof}) blocks.merge(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath(), 1, Integer::sum);
        }
    }

    private static int shade(int c, double by) {
        return (int) ((c >> 16 & 255) * by) << 16 | (int) ((c >> 8 & 255) * by) << 8 | (int) ((c & 255) * by);
    }
}
