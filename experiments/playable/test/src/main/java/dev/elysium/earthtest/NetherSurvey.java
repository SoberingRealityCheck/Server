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
    private static final int MIDDLE = 62, TOP = dev.elysium.atlas.nether.HangingRoof.TOP;

    @Override public void onInitialize() {
        if (System.getProperty("earthtest") == null || System.getProperty("earthtest.nether") == null) return;
        start(() -> section("nether", () -> {
            if (System.getProperty("earthtest.nether.biomes") != null) for (String place : System.getProperty("earthtest.nether.biomes").split(";")) biomes(place.split(","));
            if (System.getProperty("earthtest.nether.dump") != null) for (String place : System.getProperty("earthtest.nether.dump").split(";")) dump(place.split(","));
            for (String place : System.getProperty("earthtest.nether").split(";")) if (!place.equals("none")) survey(place.split(","));
            if (System.getProperty("earthtest.nether.line") != null) line(System.getProperty("earthtest.nether.line").split(","));
            if (Boolean.getBoolean("earthtest.nether.crust")) crust();
            check("block states", true, net.minecraft.world.level.block.Block.BLOCK_STATE_REGISTRY.size());
        }));
    }
    @Override boolean wanted() { return false; }

    /**
     * -Dearthtest.nether.dump=name,x0,z0,across,down,step;...: what the generator says of each point, without making any land, as
     * nether/name.bin: the biome names on one line, then for each point a byte each for the biome, the roof's height and the floor's
     * (0 off the map, {@code LAVA_Y} and below is lava).
     */
    private void dump(String[] p) {
        int x0 = Integer.parseInt(p[1]), z0 = Integer.parseInt(p[2]), step = Integer.parseInt(p[5]), w = Integer.parseInt(p[3]) / step, h = Integer.parseInt(p[4]) / step;
        byte[] out = new byte[w * h * 3];
        var chunks = server.getLevel(Level.NETHER).getChunkSource();
        var source = chunks.getGenerator().getBiomeSource();
        var sampler = chunks.randomState().sampler();
        java.util.List<String> names = new java.util.concurrent.CopyOnWriteArrayList<>();
        var known = new java.util.concurrent.ConcurrentHashMap<String, Integer>();
        var map = dev.elysium.atlas.nether.NetherMap.get();
        java.util.stream.IntStream.range(0, h).parallel().forEach(j -> {
            for (int i = 0; i < w; i++) {
                int x = x0 + i * step, z = z0 + j * step, at = (j * w + i) * 3;
                double g = map.ground(x, z);
                String b = source.getNoiseBiome(x >> 2, 10, z >> 2, sampler).unwrapKey().orElseThrow().identifier().toString();
                out[at] = (byte) (int) known.computeIfAbsent(b, k -> { synchronized (names) { names.add(k); return names.size() - 1; } });
                out[at + 1] = (byte) dev.elysium.atlas.nether.HangingRoof.at(x, z);
                out[at + 2] = g < 0 ? 0 : (byte) Math.ceil(map.floor(x, z, g));
            }
        });
        new File("nether").mkdirs();
        try (var file = new java.io.FileOutputStream("nether/" + p[0] + ".bin")) {
            file.write((String.join(",", names) + "," + w + "," + h + "\n").getBytes());
            file.write(out);
        } catch (IOException e) { throw new java.io.UncheckedIOException(e); }
        check(p[0] + ": dumped", true, w + " by " + h);
    }

    /** -Dearthtest.nether.biomes=name,x,z,size,step: a wide map of the biomes alone, without making any land, and how wide their patches are. */
    private void biomes(String[] p) {
        int size = Integer.parseInt(p[3]), step = Integer.parseInt(p[4]), n = size / step, x0 = Integer.parseInt(p[1]) - size / 2, z0 = Integer.parseInt(p[2]) - size / 2;
        BufferedImage image = new BufferedImage(n, n, BufferedImage.TYPE_INT_RGB);
        Map<String, Integer> share = new TreeMap<>();
        java.util.List<Integer> runs = new java.util.ArrayList<>();
        java.util.Set<String> islands = new java.util.TreeSet<>();
        on(() -> {
            var chunks = server.getLevel(Level.NETHER).getChunkSource();
            var source = chunks.getGenerator().getBiomeSource();
            var sampler = chunks.randomState().sampler();
            for (int j = 0; j < n; j++) {
                String last = null;
                int run = 0;
                for (int i = 0; i < n; i++) {
                    String b = source.getNoiseBiome(x0 + i * step >> 2, 20, z0 + j * step >> 2, sampler).unwrapKey().orElseThrow().identifier().toString();
                    share.merge(b, 1, Integer::sum);
                    if (b.endsWith("alpha_islands")) islands.add(Math.floorDiv(x0 + i * step, 500) * 500 + " " + Math.floorDiv(z0 + j * step, 500) * 500);
                    if (b.equals(last)) run++; else { if (last != null) runs.add(run * step); last = b; run = 1; }
                    image.setRGB(i, j, java.awt.Color.HSBtoRGB((b.hashCode() * 0x9E3779B9 >>> 8) / 16777216f, 0.35f + (b.hashCode() * 0x85EBCA6B >>> 24) / 400f, 0.95f));
                }
            }
            return null;
        });
        runs.sort(null);
        int[] half = {0}, all = {runs.stream().mapToInt(r -> r).sum()};
        int middle = runs.stream().filter(r -> (half[0] += r) >= all[0] / 2).findFirst().orElse(0);
        new File("nether").mkdirs();
        try { ImageIO.write(image, "png", new File("nether/" + p[0] + ".png")); } catch (IOException e) { throw new java.io.UncheckedIOException(e); }
        check(p[0] + ": biomes", true, "half the land is in stretches over " + middle + " blocks; alpha islands about " + islands + "; " + share);
    }

    /** -Dearthtest.nether.line=x,z near the frozen line: blasts it, and the rock beside it, as a ghast and then a charged creeper would. */
    private void line(String[] at) {
        int x0 = Integer.parseInt(at[0]), z0 = Integer.parseInt(at[1]);
        BlockPos ice = on(() -> BlockPos.findClosestMatch(new BlockPos(x0, 32, z0), 48, 0, p -> server.getLevel(Level.NETHER).getBlockState(p).is(Blocks.BLUE_ICE)).orElse(null));
        check("a frozen line near " + x0 + " " + z0, ice != null, ice);
        if (ice == null) return;
        for (float power : new float[]{1, 6}) {
            int[] n = on(() -> {
                ServerLevel level = server.getLevel(Level.NETHER);
                int before = ice(level, ice);
                level.explode(null, ice.getX() + 0.5, ice.getY() + 1.2, ice.getZ() + 0.5, power, Level.ExplosionInteraction.MOB);
                int after = ice(level, ice);
                BlockPos rock = ice.above(14);
                for (BlockPos p : BlockPos.betweenClosed(rock.offset(-2, -2, -2), rock.offset(2, 2, 2))) level.setBlockAndUpdate(p, Blocks.PACKED_ICE.defaultBlockState());
                int own = ice(level, rock);
                level.explode(null, rock.getX() + 0.5, rock.getY() + 3.2, rock.getZ() + 0.5, power, Level.ExplosionInteraction.MOB);
                return new int[]{before, after, own, ice(level, rock)};
            });
            check("a blast of " + power + " leaves the line whole", n[0] > 0 && n[0] == n[1], n[0] + " ice before, " + n[1] + " after");
            check("and still breaks other ice", n[3] < n[2], n[2] + " before, " + n[3] + " after");
        }
    }

    /** -Dearthtest.nether.crust=true: a cow on slag crust falls through it, and it closes again within its 65 seconds. */
    private void crust() {
        player = join("Cowherd");
        BlockPos at = on(() -> player.blockPosition().offset(6, 12, 0));
        var crust = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getValue(net.minecraft.resources.Identifier.parse("elysium_atlas:slag_crust"));
        var closed = crust.defaultBlockState();
        on(() -> {
            for (BlockPos p : BlockPos.betweenClosed(at.offset(-2, 0, -2), at.offset(2, 0, 2))) player.level().setBlockAndUpdate(p, closed);
            return null;
        });
        run(String.format("summon minecraft:cow %d %d %d", at.getX(), at.getY() + 1, at.getZ()));
        java.util.function.IntSupplier open = () -> {
            int n = 0;
            for (BlockPos p : BlockPos.betweenClosed(at.offset(-2, 0, -2), at.offset(2, 0, 2))) if (player.level().getBlockState(p) != closed) n++;
            return n;
        };
        check("crust falls in under a cow", until(200, () -> open.getAsInt() > 0), on(open::getAsInt) + " of 25 open");
        ticks(60);
        int most = on(open::getAsInt);
        check("and it all closes again", until(1500, () -> open.getAsInt() == 0), most + " were open, " + on(open::getAsInt) + " are");
    }

    private static int ice(ServerLevel level, BlockPos at) {
        int n = 0;
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-7, -4, -7), at.offset(7, 4, 7))) if (level.getBlockState(p).is(net.minecraft.tags.BlockTags.ICE)) n++;
        return n;
    }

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
        if (Boolean.getBoolean("earthtest.nether.floating")) floating(p[0], x0, z0, size);
    }

    /** Everything that hangs in the air, joined to neither the floor nor the roof: -Dearthtest.nether.floating=true. Pieces at the edge don't count. */
    private void floating(String name, int x0, int z0, int size) {
        int high = dev.elysium.atlas.nether.HangingRoof.HEIGHT;
        short[] what = new short[size * size * high];
        java.util.List<String> names = new java.util.ArrayList<>(java.util.List.of(""));
        Map<net.minecraft.world.level.block.Block, Integer> known = new HashMap<>();
        for (int cz = 0; cz < size; cz += 16) for (int cx = 0; cx < size; cx += 16) {
            int bx = cx, bz = cz;
            on(() -> {
                LevelChunk chunk = server.getLevel(Level.NETHER).getChunk(x0 + bx >> 4, z0 + bz >> 4);
                var at = new BlockPos.MutableBlockPos();
                for (int y = 0; y < high; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                    BlockState b = chunk.getBlockState(at.set(x0 + bx + x, y, z0 + bz + z));
                    if (b.isAir()) continue;
                    what[(y * size + bz + z) * size + bx + x] = (short) (int) known.computeIfAbsent(b.getBlock(), k -> { names.add(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(k).getPath()); return names.size() - 1; });
                }
                return null;
            });
        }
        int layer = size * size;
        int[] queue = new int[what.length];
        java.util.BitSet seen = new java.util.BitSet(what.length);
        int end = 0;
        for (int i = 0; i < layer; i++) for (int start : new int[]{i, (high - 1) * layer + i}) if (what[start] != 0 && !seen.get(start)) { seen.set(start); queue[end++] = start; }
        flood(what, seen, queue, 0, end, size, high);
        java.util.List<String> found = new java.util.ArrayList<>();
        int pieces = 0, blocks = 0;
        for (int i = 0; i < what.length; i++) {
            if (what[i] == 0 || seen.get(i)) continue;
            seen.set(i);
            queue[0] = i;
            int n = flood(what, seen, queue, 0, 1, size, high);
            boolean edge = false;
            Map<Short, Integer> made = new HashMap<>();
            for (int k = 0; k < n; k++) {
                int x = queue[k] % size, z = queue[k] / size % size;
                edge |= x == 0 || z == 0 || x == size - 1 || z == size - 1;
                made.merge(what[queue[k]], 1, Integer::sum);
            }
            if (edge) continue;
            pieces++;
            blocks += n;
            if (n >= 6) found.add(String.format("%06d %d %d %d %s", n, x0 + i % size, i / layer, z0 + i / size % size, names.get(made.entrySet().stream().max(Map.Entry.comparingByValue()).orElseThrow().getKey())));
        }
        found.sort(java.util.Comparator.reverseOrder());
        check(name + ": floating", true, pieces + " pieces, " + blocks + " blocks; largest " + found.stream().limit(14).toList());
    }

    /** By faces, edges and corners. */
    private static int flood(short[] what, java.util.BitSet seen, int[] queue, int from, int end, int size, int high) {
        for (; from < end; from++) {
            int x = queue[from] % size, z = queue[from] / size % size, y = queue[from] / size / size;
            for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
                int nx = x + dx, ny = y + dy, nz = z + dz;
                if (nx < 0 || ny < 0 || nz < 0 || nx >= size || ny >= high || nz >= size) continue;
                int n = (ny * size + nz) * size + nx;
                if (what[n] != 0 && !seen.get(n)) { seen.set(n); queue[end++] = n; }
            }
        }
        return end;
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
            image.setRGB(size + 8 + ix + dx, iz + dz, shade(roofColor, dark * (0.4 + 0.6 * Math.clamp((high - 60) / (TOP - 62.0), 0, 1))));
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
