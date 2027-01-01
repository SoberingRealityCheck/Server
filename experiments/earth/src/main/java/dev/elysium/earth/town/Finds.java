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
    /** What lies in a held tower: a chest or a spawner. */
    record Kept(BlockPos at, BlockState state, CompoundTag tag) {}
    record Found(List<Stash> stashes, List<Guarded> guarded, List<Kept> kept, List<Site> sites) {}
    /** Where something may lie buried: the middle of a building, a station's mark or a spot of open ground. Only when a chunk near it is laid is it looked at, as that takes the ground there. */
    static final class Site {
        final String kind;
        final int x, z;
        private final long i, j;
        private volatile java.util.Optional<Buried> lies;
        Site(String kind, int x, int z, long i, long j) { this.kind = kind; this.x = x; this.z = z; this.i = i; this.j = j; }
    }
    /** How far from its site a find may lie. */
    private static final int SITE = 56;
    /** The same for a station, whose stairs come up streets away. */
    private static final int STATION = 170;
    static final Found NONE = new Found(List.of(), List.of(), List.of(), List.of());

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
        List<Site> sites = new ArrayList<>();
        for (int q = 0; q < 4; q++) {
            long i = 2L * bx + q % 2, j = 2L * bz + q / 2;
            if (pick[q] != null && noise.hash(i, j, 121) < 0.42 && towns.inside(pick[q][0], pick[q][1]) > 1) {
                Stash s = stash(pick[q][0], pick[q][1], i, j);
                if (s != null && Math.floorDiv(s.at.getX(), TownFiles.BLOCK) == bx && Math.floorDiv(s.at.getZ(), TownFiles.BLOCK) == bz) stashes.add(s);
            }
            if (low[q] != null && noise.hash(i, j, 135) < 0.6) sites.add(new Site("cellar", low[q][0], low[q][1], i, j));
            if (pick[q] != null && noise.hash(i, j, 136) < 0.5) sites.add(new Site("lobby", pick[q][0], pick[q][1], i, j));
            if (tall[q] != null && noise.hash(i, j, 122) < 0.4) {
                Tile t = towns.tile(0, tall[q][0], tall[q][1]);
                Building b = t.building(t.at(tall[q][0], tall[q][1]));
                if (b != null && b.whole.hold == null && b.stump == 0) guarded.add(new Guarded(new BlockPos((int) b.cx, b.base, (int) b.cz), (int) (b.whole.long_ / 2) + 12, (int) Math.min(190, b.whole.height)));
            }
        }
        // Most of these fall on a street or a house, and come to nothing.
        for (int k = 0; k < 64; k++) {
            int cx = x0 + k % 8 * 256, cz = z0 + k / 8 * 256;
            if (noise.hash(cx, cz, 137) < 0.09) sites.add(new Site("park", cx + (int) (noise.hash(cx, cz, 141) * 256), cz + (int) (noise.hash(cx, cz, 142) * 256), 0, 0));
        }
        for (int m = 0; m < block.mark().length; m++) {
            int x = block.markX()[m] / 2, z = block.markZ()[m] / 2;
            // One station may have several marks, and something in every one would be no find.
            if (block.mark()[m] == 0 && x >= x0 && z >= z0 && x < x0 + TownFiles.BLOCK && z < z0 + TownFiles.BLOCK && noise.hash(x, z, 138) < 0.4
                    && sites.stream().noneMatch(s -> s.kind.equals("station") && Math.hypot(s.x - x, s.z - z) < 360)) sites.add(new Site("station", x, z, 0, 0));
        }
        List<Kept> kept = new ArrayList<>();
        for (Building h : towns.heldNear(x0, z0, TownFiles.BLOCK)) hall(h, Math.floorDiv((int) h.cx, TownFiles.BLOCK) == bx && Math.floorDiv((int) h.cz, TownFiles.BLOCK) == bz, kept);
        // A hall may lie across the edge of the square: each square keeps what stands in it.
        kept.removeIf(k -> Math.floorDiv(k.at.getX(), TownFiles.BLOCK) != bx || Math.floorDiv(k.at.getZ(), TownFiles.BLOCK) != bz);
        return new Found(List.copyOf(stashes), List.copyOf(guarded), List.copyOf(kept), List.copyOf(sites));
    }

    /** By the hearth an offering, up in the gallery a store, the hoard in the cellar; and the dead, the more the darker it is. */
    private void hall(Building tower, boolean tell, List<Kept> kept) {
        int x = (int) tower.cx, z = (int) tower.cz;
        Tile t = towns.tile(0, x, z);
        Building b = t.level < 0 ? null : t.building(t.at(x, z));
        if (b == null || b.whole.hold == null) return;
        b = b.whole;
        Hold h = b.hold;
        double g = h.gloom(), back = (h.round - h.nave - (h.mid() - h.halfP)) / 2;
        int cellar = b.base - b.cellars * b.storey;
        chest(h.at(h.round - 1.5, 0), b.base + 1, "shrine", b, 1, kept);
        // Behind the round end, or where that leaves no room somewhere along the gallery.
        if (!chest(h.at(h.mid() - h.halfP + Math.max(3.5, back), h.nave * 0.6), b.base + h.gallery + 1, "store", b, 2, kept))
            for (int n = 0; n < 12 && !chest(h.at(h.round + n / 2 * b.bay, (n % 2 * 2 - 1) * (h.nave + h.halfQ) / 2), b.base + h.gallery + 1, "store", b, 2, kept); n++);
        if (b.cellars > 0) chest(h.at(h.round, 1), cellar + 1, "hoard", b, 3, kept);
        if (b.cellars > 0) dead(h.at(h.round + 6, 0), cellar + 1, b.roll(231) < 0.5 ? "zombie" : "skeleton", b, 4, kept);
        if (g > 0.35) dead(h.at(h.mid() + 3, 0), b.base + 1, "zombie", b, 5, kept);
        if (g > 0.6) dead(h.at(h.mid(), h.nave + 4), b.base + h.gallery + 1, "skeleton", b, 6, kept);
        if (!tell) return;
        StringBuilder all = new StringBuilder("[halls] " + (int) b.cx + " " + b.base + " " + (int) b.cz + String.format(java.util.Locale.ROOT, " in a tower of %.0f m, gloom %.2f", b.height, g));
        for (Kept k : kept) all.append(", ").append(k.tag.getStringOr("id", "")).append(' ').append(k.at.toShortString());
        System.out.println(all);
    }

    private boolean chest(int[] at, int y, String table, Building b, int salt, List<Kept> kept) {
        BlockPos p = spot(at, y, b);
        if (p == null) return false;
        CompoundTag tag = new CompoundTag();
        tag.putString("id", "minecraft:chest");
        tag.putString("LootTable", "elysium_atlas:chests/court/" + table);
        tag.putLong("LootTableSeed", (long) (noise.hash(b.key, salt, 134) * (1L << 53)));
        keep(p, Palette.block("chest"), tag, kept);
        return true;
    }

    private void dead(int[] at, int y, String mob, Building b, int salt, List<Kept> kept) {
        BlockPos p = spot(at, y, b);
        if (p == null) return;
        CompoundTag tag = dev.elysium.atlas.site.StationSpawners.tag(mob, 4 + (int) (4 * noise.hash(b.key, salt, 135)), 2 + (int) (2 * noise.hash(b.key, salt, 136)), "elysium_atlas:spawners/gate");
        if (b.hold.kingdom != null) b.hold.kingdom.send(tag, mob.equals("skeleton"));
        tag.putString("id", "minecraft:trial_spawner");
        keep(p, Palette.block("trial_spawner"), tag, kept);
    }

    private static void keep(BlockPos p, BlockState state, CompoundTag tag, List<Kept> kept) {
        tag.putInt("x", p.getX()); tag.putInt("y", p.getY()); tag.putInt("z", p.getZ());
        for (Kept k : kept) if (k.at.equals(p)) return;
        kept.add(new Kept(p, state, tag));
    }

    /** The nearest place to one in a building, up to some blocks off and a few higher, with a floor under it and room over it. */
    private BlockPos spot(int[] at, int y, Building b) {
        BlockState[] c = new BlockState[16];
        for (int d = 0; d <= 5; d++) for (int dz = -d; dz <= d; dz++) for (int dx = -d; dx <= d; dx++) {
            if (Math.max(Math.abs(dx), Math.abs(dz)) != d) continue;
            int x = at[0] + dx, z = at[1] + dz;
            Tile t = towns.tile(0, x, z);
            Building there = t.level < 0 ? null : t.building(t.at(x, z));
            if (there == null || there.whole.key != b.key) continue;
            held.column(x, y - 1, z, c);
            for (int up = 0; up < 5; up++) if (solid(c[up]) && clear(c[up + 1]) && clear(c[up + 2])) return new BlockPos(x, y + up, z);
        }
        return null;
    }

    /** What lies buried in or beside a box, of what a block of 2,048 m has. */
    List<Buried> buried(Found in, int x0, int z0, int x1, int z1) {
        List<Buried> all = null;
        for (Site s : in.sites) {
            int reach = s.kind.equals("station") ? STATION : SITE;
            if (s.x < x0 - reach || s.z < z0 - reach || s.x > x1 + reach || s.z > z1 + reach) continue;
            var lies = s.lies;
            if (lies == null) s.lies = lies = java.util.Optional.ofNullable(look(s, in.stashes));
            if (lies.isPresent()) (all == null ? all = new ArrayList<>(2) : all).add(lies.get());
        }
        return all == null ? List.of() : all;
    }

    /** The find at a site; null if there is no room for one, or it would lie in the next block, beside a stash or where people have been. */
    private Buried look(Site s, List<Stash> stashes) {
        if (towns.inside(s.x, s.z) <= 1) return null;
        BlockPos at = switch (s.kind) { case "cellar" -> cellar(s.x, s.z, s.i, s.j); case "lobby" -> lobby(s.x, s.z); case "station" -> station(s.x, s.z); default -> park(s.x, s.z); };
        if (at == null || Math.floorDiv(at.getX(), TownFiles.BLOCK) != Math.floorDiv(s.x, TownFiles.BLOCK) || Math.floorDiv(at.getZ(), TownFiles.BLOCK) != Math.floorDiv(s.z, TownFiles.BLOCK) || towns.known.at(at.getX(), at.getZ(), 24)) return null;
        for (Stash o : stashes) if (o.at.closerThan(at, 3)) return null;
        // For tens of kilometres round all tell the same: people went, waited, or had no time for either.
        double how = noise.even(at.getX(), at.getZ(), 60_000, 139);
        return new Buried(at.getX(), at.getY(), at.getZ(), "town/" + (how < 0.36 ? "went" : how < 0.64 ? "sudden" : "waited") + "/" + s.kind);
    }

    /** A block of the rubble that came down on a ground floor, near the building's middle, with room to stand over it. */
    private BlockPos lobby(int mx, int mz) {
        Tile t = towns.tile(0, mx, mz);
        Building b = t.level < 0 ? null : t.building(t.at(mx, mz));
        if (b == null || b.whole.hold != null || b.whole.state == Building.State.FOOTINGS) return null;
        b = b.whole;
        BlockState[] c = new BlockState[16];
        BlockPos best = null;
        double most = -1;
        for (int dz = -14; dz <= 14; dz++) for (int dx = -14; dx <= 14; dx++) {
            int x = b.coreX + dx, z = b.coreZ + dz;
            Tile in = towns.tile(0, x, z);
            Building there = in.level < 0 ? null : in.building(in.at(x, z));
            if (there == null || there.whole.key != b.key || in.edge != null && in.edge[in.at(x, z)] < 4) continue;
            held.column(x, b.base, z, c);
            if (!solid(c[0]) || !solid(c[1]) || !clear(c[2]) || !clear(c[3])) continue;
            double score = noise.hash(x, z, 140) - 0.02 * Math.hypot(dx, dz);
            if (score > most) { most = score; best = new BlockPos(x, b.base + 1, z); }
        }
        return best;
    }

    /** Open ground in a town, well away from any building, street or bridge: once a park or a yard. */
    boolean open(int x, int z) {
        Tile t = towns.tile(0, x, z);
        if (t.level < 0) return false;
        int at = t.at(x, z);
        if (t.who != null && t.who[at] != 0 || t.edge != null && t.edge[at] != -128 && t.edge[at] > -24 || t.way != null && t.way[at] != 0 || t.deck != null && t.deck[at] != Short.MIN_VALUE
                || t.under != null && t.under[at] != 0 || t.wreck(at) != null || ruins.wet(x, z)) return false;
        return true;
    }

    private BlockPos park(int x, int z) {
        if (!open(x, z)) return null;
        int y = ruins.ground(x, z);
        // The engine only lays a cube that something of the town reaches.
        if (towns.top(x >> 4 << 4, z >> 4 << 4, (x >> 4 << 4) + 15, (z >> 4 << 4) + 15) < y) return null;
        for (int k = 0; k < 4; k++) if (Math.abs(ruins.ground(x + (k == 0 ? 3 : k == 1 ? -3 : 0), z + (k == 2 ? 3 : k == 3 ? -3 : 0)) - y) > 1) return null;
        return new BlockPos(x, y, z);
    }

    /** The same where trains can run: the passage floor before stairs that are choked. Null if the nearest station has none, or too far off. */
    private BlockPos choked(int mx, int mz) {
        BlockState[] c = new BlockState[16];
        BlockPos best = null;
        double most = -1;
        for (Exits.Flight f : towns.subways.flights(mx, mz, 120)) if (f.choked()) for (int i = 1; i <= 8; i++) for (int o = -1; o <= 1; o++) {
            Direction side = f.up().getClockWise();
            BlockPos p = f.foot().relative(f.up(), -i).relative(side, o).below();
            if (Math.abs(p.getX() - mx) > STATION - 8 || Math.abs(p.getZ() - mz) > STATION - 8) continue;
            held.column(p.getX(), p.getY() - 1, p.getZ(), c);
            if (!solid(c[1]) || !clear(c[2]) || c[2] == null || !clear(c[3])) continue;
            double score = noise.hash(p.getX(), p.getZ(), 143) - 0.05 * i;
            if (score > most) { most = score; best = p; }
        }
        return best;
    }

    /** The floor at the foot of a station's stairs, where the street has washed down. */
    private BlockPos station(int mx, int mz) {
        if (towns.subways.covers(mx, mz)) return choked(mx, mz);
        int low = Integer.MAX_VALUE, sx = 0, sz = 0;
        for (int dz = -44; dz <= 44; dz++) for (int dx = -44; dx <= 48; dx++) {
            Tile t = towns.tile(0, mx + dx, mz + dz);
            if (t.level < 0 || t.under == null || t.under[t.at(mx + dx, mz + dz)] != Tile.STAIRS) continue;
            int f = t.floor[t.at(mx + dx, mz + dz)];
            if (f < low) { low = f; sx = mx + dx; sz = mz + dz; }
        }
        if (low == Integer.MAX_VALUE) return null;
        BlockState[] c = new BlockState[16];
        BlockPos best = null;
        double most = -1;
        for (int dz = -4; dz <= 4; dz++) for (int dx = -7; dx <= 0; dx++) {
            int x = sx + dx, z = sz + dz;
            held.column(x, low - 1, z, c);
            if (!solid(c[1]) || !clear(c[2]) || c[2] == null || !clear(c[3])) continue;
            double score = noise.hash(x, z, 143) - 0.05 * Math.hypot(dx, dz);
            if (score > most) { most = score; best = new BlockPos(x, low, z); }
        }
        return best;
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
