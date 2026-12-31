package dev.elysium.atlas.nether;

import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraft.world.level.storage.loot.LootTable;

/**
 * elysium_atlas:star_cavern. The Nether under the open sea: a black roof with froglights, glowstone and sea lanterns set
 * in it as stars; rivers of Lethe with the stars faint in their beds; pale ruins along the banks; now and then a tower
 * that climbs into the sky. Each column is written from its position alone, so chunks join.
 */
public final class StarCavernFeature extends Feature<NoneFeatureConfiguration> {
    public StarCavernFeature(Codec<NoneFeatureConfiguration> codec) { super(codec); }

    private static final int BED = StarCaverns.WATER - 3, LOT = 44, TURN = 12;
    private static final ResourceKey<LootTable> LOOT =
            ResourceKey.create(Registries.LOOT_TABLE, Identifier.fromNamespaceAndPath("elysium_atlas", "chests/star_cavern"));

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        if (!NetherMap.active()) return false;
        WorldGenLevel level = ctx.level();
        int x0 = ctx.origin().getX() & ~15, z0 = ctx.origin().getZ() & ~15;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        boolean any = false;
        for (int z = z0; z < z0 + 16; z++)
            for (int x = x0; x < x0 + 16; x++) {
                double inside = StarCaverns.inside(x, z);
                if (inside <= 0 || HangingCities.get().at(x, z) != null) continue;
                any = true;
                column(level, p, x, z, inside);
            }
        return any;
    }

    private void column(WorldGenLevel level, BlockPos.MutableBlockPos p, int x, int z, double inside) {
        double bank = StarCaverns.bank(x, z, inside);
        boolean water = bank < 0;
        int floor = water ? BED : floor(x, z, inside, bank);
        if (!water && bank < 3) floor = Math.max(floor, StarCaverns.WATER);     // the river's walls and ends

        // near the edge both the ground and the sky come in patches, more of them the further in
        double here = Math.min(1, inside / 46), patch = 0.75 * NetherLand.noise(x / 9.0, z / 9.0, 115) + 0.25 * hash(x, z, 30);
        boolean own = patch < 0.12 + here;
        if (own) for (int y = BED - 3; y <= floor; y++) set(level, p.set(x, y, z), ground(x, y, z, floor, bank));
        else for (int y = BED; y <= floor; y++) if (level.getBlockState(p.set(x, y, z)).isAir()) set(level, p, Blocks.NETHERRACK.defaultBlockState());

        int ceil = NetherRoof.open(level, p, x, z, floor + 1, StarCaverns.sky(x, z, inside));
        double above = 0.75 * NetherLand.noise(x / 12.0, z / 12.0, 116) + 0.25 * hash(x, z, 31);
        BlockState star = null;
        if (above < Math.min(1.2, inside / 60)) {
            // deep enough to face the steps between this column and its neighbours
            NetherRoof.skin(level, p, x, z, ceil, 5, Blocks.CONCRETE.black().defaultBlockState());
            star = star(x, z);
            if (star != null) NetherRoof.skin(level, p, x, z, ceil, 1, star);
        } else if (above < 0.25 + inside / 40) NetherRoof.skin(level, p, x, z, ceil, 2, Blocks.BLACKSTONE.defaultBlockState());

        if (water) {
            for (int y = BED + 1; y <= StarCaverns.WATER; y++) set(level, p.set(x, y, z), Lethe.BLOCK.defaultBlockState());
            // each star lies in the bed straight below itself, a faint mirror through the dark
            if (star != null) set(level, p.set(x, BED, z), star);
        } else if (bank > 1 && bank < 5 && inside > 40 && hash(x, z, 4) < 0.035) {
            set(level, p.set(x, floor + 1, z), rod());                     // glowing reeds on the banks
            if (hash(x, z, 5) < 0.4) set(level, p.set(x, floor + 2, z), rod());
        }

        ruin(level, p, x, z);
        tower(level, p, x, z);
    }

    /** Flat beside the river, rolling further out, and back to the Nether's own ground at the edge. */
    private static int floor(int x, int z, double inside, double bank) {
        double roll = 2.4 * NetherLand.noise(x / 47.0, z / 47.0, 117) + 0.8 * NetherLand.noise(x / 14.0, z / 14.0, 118) - 1.2;
        double inner = StarCaverns.WATER + Math.min(1, Math.max(0, bank) / 6.0) + Math.min(1, Math.max(0, bank - 8) / 20.0) * (2.2 + 2.4 * roll);
        double t = Math.min(1, inside / 70);
        t = t * t * (3 - 2 * t);
        if (t >= 1) return (int) Math.floor(inner);
        NetherMap map = NetherMap.get();
        double outer = map.floor(x, z, map.ground(x, z)) - 1;
        return (int) Math.floor(inner * t + outer * (1 - t));
    }

    private static int floor(int x, int z) {
        double inside = StarCaverns.inside(x, z);
        return floor(x, z, inside, StarCaverns.bank(x, z, inside));
    }

    private static BlockState ground(int x, int y, int z, int floor, double bank) {
        if (y < floor - 2) return Blocks.BLACKSTONE.defaultBlockState();
        double r = hash(x, z, 6);
        if (bank < 0) return Blocks.CONCRETE.black().defaultBlockState();
        if (bank < 1.5 + 4 * NetherLand.noise(x / 9.0, z / 9.0, 123))
            return (r < 0.55 ? Blocks.CALCITE : r < 0.8 ? Blocks.DIORITE : Blocks.TUFF).defaultBlockState();
        double patch = 0.7 * NetherLand.noise(x / 52.0, z / 52.0, 121) + 0.3 * NetherLand.noise(x / 13.0, z / 13.0, 122) + 0.16 * (r - 0.5);
        return (patch > 0.62 ? Blocks.SMOOTH_BASALT : patch < 0.38 ? Blocks.BLACKSTONE : r < 0.12 ? Blocks.COBBLED_DEEPSLATE : Blocks.DEEPSLATE).defaultBlockState();
    }

    /** A star for this column, or null. A thick band of them runs east to west: a compass for a place without one. */
    private static BlockState star(int x, int z) {
        double band = Math.abs(Math.floorMod((int) (z + 160 * NetherLand.noise(x / 210.0, 0.5, 119)), 860) - 430);
        double density = band < 22 ? 0.006 + 0.03 * (1 - band / 22) : 0.006;
        double r = hash(x, z, 1);
        // a few bright stars: a small cross
        for (int k = 0; k < 5; k++) {
            int ox = k == 1 ? 1 : k == 2 ? -1 : 0, oz = k == 3 ? 1 : k == 4 ? -1 : 0;
            if (hash(x + ox, z + oz, 3) < 0.00035) return Blocks.SEA_LANTERN.defaultBlockState();
        }
        if (r >= density) return null;
        double k = hash(x, z, 2);
        return (k < 0.4 ? Blocks.SEA_LANTERN : k < 0.72 ? Blocks.GLOWSTONE : k < 0.88 ? Blocks.PEARLESCENT_FROGLIGHT
                : k < 0.95 ? Blocks.OCHRE_FROGLIGHT : Blocks.VERDANT_FROGLIGHT).defaultBlockState();
    }

    /** This column's part of whatever stands on its lot: a colonnade, a gate, a shrine or a fallen star. */
    private void ruin(WorldGenLevel level, BlockPos.MutableBlockPos p, int x, int z) {
        int lx = Math.floorDiv(x, LOT), lz = Math.floorDiv(z, LOT);
        int mx = lx * LOT + LOT / 2 + (int) (15 * hash(lx, lz, 24)) - 7, mz = lz * LOT + LOT / 2 + (int) (15 * hash(lx, lz, 25)) - 7;
        double kind = hash(mx, mz, 7);
        // they gather in places and leave others empty
        if (kind >= 1.35 * NetherLand.noise(mx / 170.0, mz / 170.0, 120)) return;
        double inside = StarCaverns.inside(mx, mz), bank = StarCaverns.bank(mx, mz, inside);
        if (inside < 62 || bank < 9 || StarCaverns.tower(mx, mz, 30) != null) return;
        kind = hash(mx, mz, 26) * 0.78;
        boolean turned = hash(mx, mz, 8) < 0.5;
        int u = turned ? z - mz : x - mx, v = turned ? x - mx : z - mz;
        int base = floor(mx, mz, inside, bank);
        if (kind < 0.34) colonnade(level, p, x, z, u, v, base, mx, mz);
        else if (kind < 0.48) gate(level, p, x, z, u, v, base, mx, mz);
        else if (kind < 0.62) shrine(level, p, x, z, x - mx, z - mz, base, mx, mz);
        else fallenStar(level, p, x, z, x - mx, z - mz, mx, mz);
    }

    /** Two rows of five columns, each broken at its own height; lintels survive where two tall ones meet. */
    private void colonnade(WorldGenLevel level, BlockPos.MutableBlockPos p, int x, int z, int u, int v, int base, int mx, int mz) {
        if (Math.abs(v) != 4 || u < -12 || u > 12) {
            if (Math.abs(v) < 4 && Math.abs(u) <= 13 && hash(x, z, 9) < 0.7)
                set(level, p.set(x, base, z), (hash(x, z, 10) < 0.3 ? Blocks.DIORITE : Blocks.CALCITE).defaultBlockState());
            return;
        }
        int i = Math.floorDiv(u + 12, 6), at = Math.floorMod(u + 12, 6);
        int here = columnHeight(mx, mz, i, v), next = columnHeight(mx, mz, i + 1, v);
        if (at == 0) {
            for (int y = base + 1; y <= base + here; y++)
                set(level, p.set(x, y, z), (y == base + 1 ? Blocks.CHISELED_QUARTZ_BLOCK : Blocks.QUARTZ_PILLAR).defaultBlockState());
            if (here >= 7) set(level, p.set(x, base + here + 1, z), Blocks.SMOOTH_QUARTZ.defaultBlockState());
        } else if (i < 4 && here >= 7 && next >= 7) {
            set(level, p.set(x, base + 8, z), Blocks.SMOOTH_QUARTZ.defaultBlockState());
        } else if (hash(x, z, 11) < 0.25) {
            set(level, p.set(x, base + 1, z), Blocks.DIORITE_SLAB.defaultBlockState());   // what fell
        }
    }

    private static int columnHeight(int mx, int mz, int i, int v) {
        double r = hash(mx + i * 31, mz + v, 12);
        return r < 0.45 ? 2 + (int) (r * 9) : 7;
    }

    /** A freestanding arch, one shoulder sometimes gone. */
    private void gate(WorldGenLevel level, BlockPos.MutableBlockPos p, int x, int z, int u, int v, int base, int mx, int mz) {
        if (Math.abs(v) > 1 || Math.abs(u) > 8) return;
        boolean lost = hash(mx, mz, 13) < 0.5 && u > 3;
        for (int y = base + 1; y <= base + 17; y++) {
            double outer = Math.hypot(u / 8.0, (y - base) / 17.0), inner = Math.hypot(u / 5.0, (y - base) / 13.0);
            if (outer > 1 || inner < 1 || lost && y > base + 6 + (int) (hash(x, z, 14) * 3)) continue;
            double r = hash(x * 7 + y, z, 15);
            set(level, p.set(x, y, z), (r < 0.5 ? Blocks.CALCITE : r < 0.75 ? Blocks.POLISHED_DIORITE : Blocks.DIORITE).defaultBlockState());
        }
    }

    /** A round dais with eight posts, a broken ring above them, and a chest. */
    private void shrine(WorldGenLevel level, BlockPos.MutableBlockPos p, int x, int z, int dx, int dz, int base, int mx, int mz) {
        double r = Math.hypot(dx, dz);
        if (r > 8.5) return;
        set(level, p.set(x, base, z), Blocks.SMOOTH_QUARTZ.defaultBlockState());
        set(level, p.set(x, base + 1, z), (r <= 7 ? Blocks.POLISHED_DIORITE : Blocks.DIORITE_SLAB).defaultBlockState());
        for (int y = base + 2; y < base + 10; y++) set(level, p.set(x, y, z), Blocks.AIR.defaultBlockState());
        boolean post = (Math.abs(dx) == 6 && dz == 0) || (Math.abs(dz) == 6 && dx == 0) || (Math.abs(dx) == 4 && Math.abs(dz) == 4);
        if (post) for (int y = base + 2; y <= base + 7; y++) set(level, p.set(x, y, z), Blocks.QUARTZ_PILLAR.defaultBlockState());
        if (r >= 5.2 && r <= 6.8 && hash(mx + Math.floorDiv(dx, 3), mz + Math.floorDiv(dz, 3), 16) < 0.75)
            set(level, p.set(x, base + 8, z), Blocks.SMOOTH_QUARTZ_SLAB.defaultBlockState());
        if (dx == 0 && dz == 0) {
            set(level, p.set(x, base + 2, z), Blocks.CHISELED_QUARTZ_BLOCK.defaultBlockState());
            chest(level, p.set(x, base + 3, z));
        }
    }

    /** A crater with a star that came down: froglights to mine. */
    private void fallenStar(WorldGenLevel level, BlockPos.MutableBlockPos p, int x, int z, int dx, int dz, int mx, int mz) {
        double r = Math.hypot(dx, dz);
        if (r > 7) return;
        int base = floor(x, z);
        int dig = r < 5 ? (int) Math.round(2.5 * (1 - r / 5)) + 1 : 0;
        for (int y = base; y > base - dig; y--) set(level, p.set(x, y, z), Blocks.AIR.defaultBlockState());
        set(level, p.set(x, base - dig, z), (hash(x, z, 17) < 0.5 ? Blocks.BLACKSTONE : Blocks.SMOOTH_BASALT).defaultBlockState());
        double kind = hash(mx, mz, 18);
        Block light = kind < 0.4 ? Blocks.PEARLESCENT_FROGLIGHT : kind < 0.7 ? Blocks.OCHRE_FROGLIGHT : Blocks.VERDANT_FROGLIGHT;
        for (int y = 0; y < 3; y++)
            if (r + y * 1.1 + hash(x, z, 19 + y) < 2.8) set(level, p.set(x, base - dig + 1 + y, z), light.defaultBlockState());
    }

    /** A spiral stair round a white shaft, up to a lookout where the lowest stars are within reach. */
    private void tower(WorldGenLevel level, BlockPos.MutableBlockPos p, int x, int z) {
        StarCaverns.Tower t = StarCaverns.tower(x, z, 9.5);
        if (t == null) return;
        int tx = t.x(), tz = t.z(), dx = x - tx, dz = z - tz;
        double r = Math.hypot(dx, dz);
        int base = floor(tx, tz);
        int deck = StarCaverns.sky(tx, tz, StarCaverns.inside(tx, tz)) - 8;
        set(level, p.set(x, base, z), Blocks.SMOOTH_QUARTZ.defaultBlockState());
        if (r <= 3.3) {
            for (int y = base + 1; y <= deck; y++)
                set(level, p.set(x, y, z), ((y - base) % TURN == 0 ? Blocks.CHISELED_QUARTZ_BLOCK : r > 2.3 ? Blocks.CALCITE : Blocks.SMOOTH_QUARTZ).defaultBlockState());
        } else if (r <= 6.2) {
            double turn = (Math.atan2(dz, dx) / (2 * Math.PI) + 1) % 1;
            int highest = base;
            for (int k = 0; ; k++) {
                int half = (int) Math.floor((base + 1 + TURN * (turn + k)) * 2);
                int y = half / 2;
                if (y > deck) break;
                highest = y;
                set(level, p.set(x, y, z), ((half & 1) == 0 ? Blocks.SMOOTH_QUARTZ_SLAB : Blocks.SMOOTH_QUARTZ).defaultBlockState());
                for (int a = y + 1; a <= y + 3 && a <= deck + 3; a++) set(level, p.set(x, a, z), Blocks.AIR.defaultBlockState());
            }
            if (highest <= deck - 4) set(level, p.set(x, deck, z), Blocks.POLISHED_DIORITE.defaultBlockState());
        } else {
            set(level, p.set(x, deck, z), Blocks.POLISHED_DIORITE.defaultBlockState());
            if (r > 8.4 && hash(x, z, 22) < 0.8) set(level, p.set(x, deck + 1, z), Blocks.DIORITE_WALL.defaultBlockState());
        }
        if (dx == 0 && dz == 0) {
            chest(level, p.set(x, deck + 1, z));
            set(level, p.set(x, deck + 4, z), Blocks.SEA_LANTERN.defaultBlockState());
            set(level, p.set(x, deck + 5, z), Blocks.SEA_LANTERN.defaultBlockState());
        }
    }

    private static void chest(WorldGenLevel level, BlockPos pos) {
        level.setBlock(pos, Blocks.CHEST.defaultBlockState(), 2);
        RandomizableContainer.setBlockEntityLootTable(level, RandomSource.create(pos.asLong()), pos.immutable(), LOOT);
    }

    private static BlockState rod() {
        return Blocks.END_ROD.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP);
    }

    private static void set(WorldGenLevel level, BlockPos p, BlockState s) {
        NetherRoof.set(level, p, s);
    }

    private static double hash(int x, int z, int salt) {
        return (StarCaverns.mix(x * 0x9E3779B97F4A7C15L + z * 0xC2B2AE3D27D4EB4FL + salt * 0x165667B19E3779F9L) >>> 11) * 0x1.0p-53;
    }
}
