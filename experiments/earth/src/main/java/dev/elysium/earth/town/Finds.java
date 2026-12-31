package dev.elysium.earth.town;

import dev.elysium.earth.gen.Buried;
import dev.elysium.earth.gen.Noise;
import dev.elysium.earth.town.TownFiles.Outlines;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * The few things worth finding in a town: a stash of old-world goods here and there, about one to every two or three
 * square kilometres, and the tall buildings that still have guards. Both are drawn from the seed for each square of
 * 1,024 blocks, so a village may have none and a city a scatter of them.
 */
final class Finds {
    private static final int SQUARE = 1024;
    private static final BlockState EARTH = Palette.block("dirt");

    record Stash(BlockPos at, BlockState box, String table, long seed) {}
    /** A building with guards: the middle of its foot, how far out they circle and how high it stands. */
    record Guarded(BlockPos foot, int radius, int height) {}
    record Found(List<Stash> stashes, List<Guarded> guarded, List<Buried> silt) {}
    static final Found NONE = new Found(List.of(), List.of(), List.of());

    private final Towns towns;
    private final Ruins ruins;
    private final Held held;
    private final Noise noise;

    Finds(Towns towns, Ruins ruins, Held held, Noise noise) { this.towns = towns; this.ruins = ruins; this.held = held; this.noise = noise; }

    /** What there is in a block of 2,048 m. */
    Found in(TownFiles.Block block, int bx, int bz) {
        Outlines o = block.houses();
        int x0 = bx * TownFiles.BLOCK, z0 = bz * TownFiles.BLOCK;
        double[] deepest = new double[4];
        int[][] low = new int[4][];
        double[] best = new double[4], tallest = new double[4];
        int[][] pick = new int[4][], tall = new int[4][];
        for (int i = 0; i < o.count; i++) {
            if (o.part[i] != 0 || o.height[i] < 45) continue;
            long sx = 0, sz = 0;
            for (int k = o.start[i]; k < o.start[i + 1]; k++) { sx += o.x[k]; sz += o.z[k]; }
            int n = o.start[i + 1] - o.start[i], x = (int) (sx / (2L * n)), z = (int) (sz / (2L * n));
            if (x < x0 || z < z0 || x >= x0 + TownFiles.BLOCK || z >= z0 + TownFiles.BLOCK) continue;
            int q = (z - z0) / SQUARE * 2 + (x - x0) / SQUARE;
            // Tall buildings are likelier, but any may hold one.
            double score = Math.pow(noise.hash(x, z, 120), 1 / (1 + Math.min(1600, o.height[i]) / 160.0));
            if (score > best[q]) { best[q] = score; pick[q] = new int[]{x, z}; }
            // Only what stands over 16 m is sure to have a cellar.
            double cellar = Math.pow(noise.hash(x, z, 134), 1 / (1 + Math.min(400, o.height[i]) / 40.0));
            if (cellar > deepest[q]) { deepest[q] = cellar; low[q] = new int[]{x, z}; }
            if (o.height[i] >= 550 && o.height[i] > tallest[q]) { tallest[q] = o.height[i]; tall[q] = new int[]{x, z}; }
        }
        List<Stash> stashes = new ArrayList<>();
        List<Guarded> guarded = new ArrayList<>();
        List<Buried> silt = new ArrayList<>();
        for (int q = 0; q < 4; q++) {
            long i = 2L * bx + q % 2, j = 2L * bz + q / 2;
            if (pick[q] != null && noise.hash(i, j, 121) < 0.42 && towns.inside(pick[q][0], pick[q][1]) > 1) {
                Stash s = stash(pick[q][0], pick[q][1], i, j);
                if (s != null && Math.floorDiv(s.at.getX(), TownFiles.BLOCK) == bx && Math.floorDiv(s.at.getZ(), TownFiles.BLOCK) == bz) stashes.add(s);
            }
            if (low[q] != null && noise.hash(i, j, 135) < 0.6 && towns.inside(low[q][0], low[q][1]) > 1) {
                BlockPos at = cellar(low[q][0], low[q][1], i, j);
                if (at != null && Math.floorDiv(at.getX(), TownFiles.BLOCK) == bx && Math.floorDiv(at.getZ(), TownFiles.BLOCK) == bz && !towns.known.at(at.getX(), at.getZ(), 24)
                        && stashes.stream().noneMatch(s -> s.at.closerThan(at, 3))) silt.add(new Buried(at.getX(), at.getY(), at.getZ(), "silt"));
            }
            if (tall[q] != null && noise.hash(i, j, 122) < 0.4) {
                Tile t = towns.tile(0, tall[q][0], tall[q][1]);
                Building b = t.building(t.at(tall[q][0], tall[q][1]));
                if (b != null && b.stump == 0) guarded.add(new Guarded(new BlockPos((int) b.cx, b.base, (int) b.cz), (int) (b.whole.long_ / 2) + 12, (int) Math.min(190, b.whole.height)));
            }
        }
        return new Found(List.copyOf(stashes), List.copyOf(guarded), List.copyOf(silt));
    }

    /** A block in the floor of the lowest cellar of a building, where silt has settled in a corner; null where there is none. */
    private BlockPos cellar(int mx, int mz, long i, long j) {
        Tile t = towns.tile(0, mx, mz);
        if (t.level < 0) return null;
        Building b = t.building(t.at(mx, mz));
        if (b == null || b.whole.cellars == 0) return null;
        b = b.whole;
        Nook nook = nook(t, b, -b.cellars * b.storey, i + 7, j);
        return nook == null ? null : nook.at.below();
    }

    private Stash stash(int mx, int mz, long i, long j) {
        Tile t = towns.tile(0, mx, mz);
        if (t.level < 0) return null;
        Building b = t.building(t.at(mx, mz));
        if (b == null || b.whole.state == Building.State.FOOTINGS) return null;
        b = b.whole;
        double r = noise.hash(i, j, 123);
        int s = b.storey, top = b.state == Building.State.FRAME ? Math.max(1, b.stump > 0 ? b.stump : (int) (b.storeys * (1 - b.slump))) : 0;
        // At the top, in the cellar, or somewhere low down.
        int k = r < 0.4 ? top : r < 0.65 ? -b.cellars : (int) (noise.hash(i, j, 124) * Math.min(4, top + 1));
        for (int tries = 0; tries < 6; tries++, k -= k > 0 ? Math.max(1, k / 4) : 0) {
            Nook nook = nook(t, b, k * s, i, j);
            if (nook == null) continue;
            long seed = (long) (noise.hash(i, j, 125) * (1L << 53));
            String use = switch (b.kind) { case Building.HOUSE, Building.FLATS -> "home"; case Building.SHOP -> "shop"; case Building.WORKS, Building.SHED -> "industrial";
                case Building.CIVIC, Building.CHURCH -> "civic"; default -> noise.hash(i, j, 126) < 0.15 ? "medical" : "office"; };
            boolean prize = b.height > 60 && k > b.storeys / 2 && noise.hash(i, j, 127) < 0.3;
            return new Stash(nook.at, box(use, nook.roof, i, j), "elysium_atlas:chests/city/" + (prize ? "prize" : use + (k > 0 && k < 4 ? "" : "_hidden")), seed);
        }
        return null;
    }

    private record Nook(BlockPos at, boolean roof) {}

    /** A sheltered corner near the building's heart: floor below, a wall or two beside, something overhead. */
    private Nook nook(Tile t, Building b, int height, long i, long j) {
        int reach = 9, w = 2 * reach + 1, y0 = b.base + height - 1;
        BlockState[][] cells = new BlockState[w * w][16];
        for (int n = 0; n < w * w; n++) {
            int x = b.coreX - reach + n % w, z = b.coreZ - reach + n / w;
            if (x < t.x0 || z < t.z0 || x >= t.x0 + Tile.SIZE || z >= t.z0 + Tile.SIZE) { cells[n] = null; continue; }
            held.column(x, y0, z, cells[n]);
            // Where the town builds nothing, up to the ground is earth and above it air.
            for (int y = 0, ground = ruins.ground(x, z); y < 16 && y0 + y <= ground; y++) if (cells[n][y] == null) cells[n][y] = EARTH;
        }
        Nook best = null;
        double most = 0.5;
        for (int n = 0; n < w * w; n++) {
            int cx = n % w, cz = n / w;
            if (cx == 0 || cz == 0 || cx == w - 1 || cz == w - 1 || cells[n] == null || t.building(t.at(b.coreX - reach + cx, b.coreZ - reach + cz)) == null) continue;
            for (int y = 1; y < 6; y++) {
                if (!solid(cells[n][y - 1]) || !clear(cells[n][y]) || !clear(cells[n][y + 1])) continue;
                int walls = 0, open = 0;
                for (int d = 0; d < 4; d++) {
                    BlockState[] side = cells[n + (d == 0 ? 1 : d == 1 ? -1 : d == 2 ? w : -w)];
                    if (side == null) continue;
                    if (solid(side[y])) walls++; else if (clear(side[y]) && solid(side[y - 1])) open++;
                }
                if (open == 0) continue;
                boolean roof = false;
                for (int up = 2; up < 9 && y + up < 16; up++) roof |= solid(cells[n][y + up]);
                double score = Math.min(2, walls) + (roof ? 1.5 : 0) + 0.8 * noise.hash(n + 401L * i, y + 733L * j, 128);
                if (score > most) { most = score; best = new Nook(new BlockPos(b.coreX - reach + cx, y0 + y, b.coreZ - reach + cz), roof); }
            }
        }
        return best;
    }

    private static boolean solid(BlockState s) { return s != null && !s.isAir() && s.canOcclude() && s.getFluidState().isEmpty(); }
    private static boolean clear(BlockState s) { return s == null || s.isAir(); }

    /**
     * Barrels and copper chests of every age, in proportions that suit what the building was. Under open sky only chests,
     * which let light through, so that {@link Towns#skyTop} need not know of stashes.
     */
    private BlockState box(String use, boolean roof, long i, long j) {
        double r = noise.hash(i, j, 130), barrel = switch (use) { case "home" -> 0.35; case "shop", "industrial" -> 0.65; default -> 0.15; };
        Direction side = Direction.from2DDataValue((int) (noise.hash(i, j, 131) * 4));
        if (roof && r < barrel) return Palette.block("barrel").setValue(BlockStateProperties.FACING, noise.hash(i, j, 132) < 0.6 ? Direction.UP : side);
        String[] age = {"copper_chest", "exposed_copper_chest", "weathered_copper_chest", "oxidized_copper_chest", "oxidized_copper_chest"};
        return Palette.block(age[(int) (noise.hash(i, j, 133) * age.length)]).setValue(BlockStateProperties.HORIZONTAL_FACING, side);
    }

    static CompoundTag tag(Stash s) {
        CompoundTag tag = new CompoundTag();
        String id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(s.box.getBlock()).getPath();
        tag.putString("id", id.equals("barrel") ? "minecraft:barrel" : "minecraft:chest");
        tag.putInt("x", s.at.getX()); tag.putInt("y", s.at.getY()); tag.putInt("z", s.at.getZ());
        tag.putString("LootTable", s.table);
        tag.putLong("LootTableSeed", s.seed);
        return tag;
    }
}
