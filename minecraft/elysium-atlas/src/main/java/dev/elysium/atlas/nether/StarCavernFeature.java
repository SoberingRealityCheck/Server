package dev.elysium.atlas.nether;

import com.mojang.serialization.Codec;
import dev.elysium.atlas.Atlas;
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

import java.util.Set;

/**
 * elysium_atlas:star_cavern. A dome of black with froglights, glowstone and sea lanterns set in it as stars; a
 * river, the Lethe, with the stars faint in its bed; pale ruins along the banks; one tower that climbs
 * into the sky. Each column is written from its position alone, so chunks join.
 */
public final class StarCavernFeature extends Feature<NoneFeatureConfiguration> {
    public StarCavernFeature(Codec<NoneFeatureConfiguration> codec) { super(codec); }

    private static final int BED = StarCaverns.WATER - 3, ROOF = 126, LOT = 44, TURN = 12;
    private static final ResourceKey<LootTable> LOOT =
            ResourceKey.create(Registries.LOOT_TABLE, Identifier.fromNamespaceAndPath("elysium_atlas", "chests/star_cavern"));
    private static final Set<Block> KEEP = Set.of(Blocks.BEDROCK, Blocks.NETHER_BRICKS, Blocks.NETHER_BRICK_FENCE,
            Blocks.NETHER_BRICK_STAIRS, Blocks.POLISHED_BLACKSTONE_BRICKS, Blocks.CHEST, Blocks.SPAWNER, Blocks.OBSIDIAN, Blocks.NETHER_PORTAL);

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        if (!Atlas.active()) return false;
        WorldGenLevel level = ctx.level();
        int x0 = ctx.origin().getX() & ~15, z0 = ctx.origin().getZ() & ~15;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        boolean any = false;
        for (int z = z0; z < z0 + 16; z++)
            for (int x = x0; x < x0 + 16; x++) {
                StarCaverns.Cavern c = StarCaverns.get().at(x, z);
                if (c == null) continue;
                any = true;
                column(level, p, c, x, z);
            }
        return any;
    }

    private void column(WorldGenLevel level, BlockPos.MutableBlockPos p, StarCaverns.Cavern c, int x, int z) {
        double d = c.depth(x, z), bank = c.bank(x, z);
        int ceil = c.ceiling(x, z);
        boolean water = bank < 0 && d < 0.82;
        int floor = water ? BED : floor(c, x, z, d, bank);
        if (!water && bank < 3) floor = Math.max(floor, StarCaverns.WATER);     // the river's walls and ends

        for (int y = BED - 3; y <= floor; y++) set(level, p.set(x, y, z), ground(x, y, z, floor, bank));
        for (int y = floor + 1; y < ceil; y++) {
            p.set(x, y, z);
            if (!level.getBlockState(p).isAir()) set(level, p, Blocks.AIR.defaultBlockState());
        }
        // the shell reaches up past the neighbours' ceilings, so the steep rim has no holes in it
        int top = Math.max(Math.max(c.ceiling(x - 1, z), c.ceiling(x + 1, z)), Math.max(c.ceiling(x, z - 1), c.ceiling(x, z + 1)));
        for (int y = ceil; y <= Math.min(ROOF, Math.max(ceil, top) + 2); y++) set(level, p.set(x, y, z), Blocks.CONCRETE.black().defaultBlockState());

        BlockState star = star(c, x, z);
        if (star != null) set(level, p.set(x, ceil, z), star);

        if (water) {
            for (int y = BED + 1; y <= StarCaverns.WATER; y++) set(level, p.set(x, y, z), Lethe.BLOCK.defaultBlockState());
            // each star lies in the bed straight below itself, a faint mirror through the dark
            if (star != null) set(level, p.set(x, BED, z), star);
        } else if (bank > 1 && bank < 5 && d < 0.75 && hash(x, z, 4) < 0.035) {
            set(level, p.set(x, floor + 1, z), rod());                     // glowing reeds on the banks
            if (hash(x, z, 5) < 0.4) set(level, p.set(x, floor + 2, z), rod());
        }

        ruin(level, p, c, x, z);
        tower(level, p, c, x, z);
        rim(level, p, c, x, z, d, floor, ceil);
    }

    /**
     * The sky comes down to the ground all round, so no other biome shows on the horizon. Four pale gates lead
     * through it, one for each side.
     */
    private void rim(WorldGenLevel level, BlockPos.MutableBlockPos p, StarCaverns.Cavern c, int x, int z, double d, int floor, int ceil) {
        if (d < 0.945) return;
        double a = Math.atan2(z - c.z(), x - c.x()) - c.phase();
        double off = Math.abs(a - Math.PI / 2 * Math.round(a / (Math.PI / 2))) * Math.hypot(x - c.x(), z - c.z());
        BlockState skin = (d > 0.985 ? Blocks.BLACKSTONE : Blocks.CONCRETE.black()).defaultBlockState();
        for (int y = floor + 1; y < ceil; y++) {
            int up = y - floor;
            if (off < 4.5 && up <= 9 - (off > 3 ? 2 : 0)) continue;                       // the way through
            boolean frame = off < 7 && up <= 12;
            set(level, p.set(x, y, z), frame ? (hash(x * 31 + y, z, 23) < 0.3 ? Blocks.DIORITE : Blocks.CALCITE).defaultBlockState() : skin);
        }
    }

    /** Flat beside the river, rolling further out, and back to the Nether's own ground at the rim. */
    private static int floor(StarCaverns.Cavern c, int x, int z, double d, double bank) {
        double wx = x + 9 * Math.sin(z / 17.0) + 4 * Math.sin((x + z) / 7.0), wz = z + 9 * Math.sin(x / 19.0) + 4 * Math.sin((x - z) / 8.0);
        double roll = Math.sin(wx / 29.0 + c.phase()) * Math.sin(wz / 37.0 - c.phase()) + 0.4 * Math.sin((wx - wz) / 13.0);
        double inner = StarCaverns.WATER + Math.min(1, Math.max(0, bank) / 6.0) + Math.min(1, Math.max(0, bank - 8) / 20.0) * (1.3 + 1.6 * roll);
        double t = Math.min(1, Math.max(0, (d - 0.75) / 0.25));
        if (t == 0) return (int) Math.floor(inner);
        NetherMap map = NetherMap.get();
        double outer = map.floor(x, z, map.ground(x, z)) - 1;
        return (int) Math.floor(inner * (1 - t) + outer * t);
    }

    private static BlockState ground(int x, int y, int z, int floor, double bank) {
        if (y < floor - 2) return Blocks.BLACKSTONE.defaultBlockState();
        double r = hash(x, z, 6);
        if (bank < 0) return Blocks.CONCRETE.black().defaultBlockState();
        if (bank < 3.5 + 2 * Math.sin(z / 6.0))
            return (r < 0.55 ? Blocks.CALCITE : r < 0.8 ? Blocks.DIORITE : Blocks.TUFF).defaultBlockState();
        double patch = Math.sin(x / 11.0) + Math.sin(z / 14.0) + Math.sin((x + z) / 23.0) + (r - 0.5);
        return (patch > 1.0 ? Blocks.SMOOTH_BASALT : patch < -0.8 ? Blocks.BLACKSTONE : r < 0.12 ? Blocks.COBBLED_DEEPSLATE : Blocks.DEEPSLATE).defaultBlockState();
    }

    /** A star for this column, or null. A thick band of them runs east to west: a compass for a place without one. */
    private static BlockState star(StarCaverns.Cavern c, int x, int z) {
        double band = Math.abs(z - c.z() - 34 * Math.sin((x - c.x()) / 95.0 + c.phase()));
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
    private void ruin(WorldGenLevel level, BlockPos.MutableBlockPos p, StarCaverns.Cavern c, int x, int z) {
        int lx = Math.floorDiv(x - c.x(), LOT), lz = Math.floorDiv(z - c.z(), LOT);
        int mx = c.x() + lx * LOT + LOT / 2, mz = c.z() + lz * LOT + LOT / 2;
        double kind = hash(mx, mz, 7);
        if (kind >= 0.78 || c.depth(mx, mz) > 0.68 || c.bank(mx, mz) < 9
                || Math.abs(mx - c.towerX()) < 24 && Math.abs(mz - c.towerZ()) < 24) return;
        boolean turned = hash(mx, mz, 8) < 0.5;
        int u = turned ? z - mz : x - mx, v = turned ? x - mx : z - mz;
        int base = floor(c, mx, mz, c.depth(mx, mz), c.bank(mx, mz));
        if (kind < 0.34) colonnade(level, p, c, x, z, u, v, base, mx, mz);
        else if (kind < 0.48) gate(level, p, x, z, u, v, base, mx, mz);
        else if (kind < 0.62) shrine(level, p, x, z, x - mx, z - mz, base, mx, mz);
        else fallenStar(level, p, c, x, z, x - mx, z - mz, mx, mz);
    }

    /** Two rows of five columns, each broken at its own height; lintels survive where two tall ones meet. */
    private void colonnade(WorldGenLevel level, BlockPos.MutableBlockPos p, StarCaverns.Cavern c, int x, int z, int u, int v, int base, int mx, int mz) {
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
    private void fallenStar(WorldGenLevel level, BlockPos.MutableBlockPos p, StarCaverns.Cavern c, int x, int z, int dx, int dz, int mx, int mz) {
        double r = Math.hypot(dx, dz);
        if (r > 7) return;
        int base = floor(c, x, z, c.depth(x, z), c.bank(x, z));
        int dig = r < 5 ? (int) Math.round(2.5 * (1 - r / 5)) + 1 : 0;
        for (int y = base; y > base - dig; y--) set(level, p.set(x, y, z), Blocks.AIR.defaultBlockState());
        set(level, p.set(x, base - dig, z), (hash(x, z, 17) < 0.5 ? Blocks.BLACKSTONE : Blocks.SMOOTH_BASALT).defaultBlockState());
        double kind = hash(mx, mz, 18);
        Block light = kind < 0.4 ? Blocks.PEARLESCENT_FROGLIGHT : kind < 0.7 ? Blocks.OCHRE_FROGLIGHT : Blocks.VERDANT_FROGLIGHT;
        for (int y = 0; y < 3; y++)
            if (r + y * 1.1 + hash(x, z, 19 + y) < 2.8) set(level, p.set(x, base - dig + 1 + y, z), light.defaultBlockState());
    }

    /** A spiral stair round a white shaft, up to a lookout where the lowest stars are within reach. */
    private void tower(WorldGenLevel level, BlockPos.MutableBlockPos p, StarCaverns.Cavern c, int x, int z) {
        int tx = c.towerX(), tz = c.towerZ(), dx = x - tx, dz = z - tz;
        double r = Math.hypot(dx, dz);
        if (r > 9.5) return;
        int base = floor(c, tx, tz, c.depth(tx, tz), c.bank(tx, tz));
        int deck = c.ceiling(tx, tz) - 6;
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
        if (!KEEP.contains(level.getBlockState(p).getBlock())) level.setBlock(p, s, 2);
    }

    private static double hash(int x, int z, int salt) {
        return (StarCaverns.mix(x * 0x9E3779B97F4A7C15L + z * 0xC2B2AE3D27D4EB4FL + salt * 0x165667B19E3779F9L) >>> 11) * 0x1.0p-53;
    }
}
