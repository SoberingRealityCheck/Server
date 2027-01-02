package dev.elysium.atlas.nether;

import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

import java.util.HashMap;
import java.util.List;
import java.util.Set;

/**
 * elysium_atlas:alpha_islands. The Nether's first attempt at copying the overworld: floating grass islands with
 * oaks, water and animals over the lava sea, under a sky it built out of blocks. Here and there a whole chunk is
 * missing, and someone's first shelter has been copied with nobody in it. Runs once per chunk; every block is a
 * function of position, so chunks join.
 */
public final class AlphaIslandsFeature extends Feature<NoneFeatureConfiguration> {
    public AlphaIslandsFeature(Codec<NoneFeatureConfiguration> codec) { super(codec); }

    private static final int LAVA = AlphaTerrain.LAVA, SUN = 6;
    private static final Set<Block> KEEP = Set.of(Blocks.BEDROCK, Blocks.NETHER_BRICKS, Blocks.NETHER_BRICK_FENCE,
            Blocks.NETHER_BRICK_STAIRS, Blocks.CHEST, Blocks.SPAWNER, Blocks.OBSIDIAN, Blocks.NETHER_PORTAL);

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        if (!NetherMap.active()) return false;
        int x0 = ctx.origin().getX() & ~15, z0 = ctx.origin().getZ() & ~15;
        AlphaIslands islands = AlphaIslands.get();
        // a field's outline is far wider than a chunk, so its corners and middle find every one that reaches it
        AlphaTerrain t = null;
        for (int k = 0; k < 5 && t == null; k++) t = islands.at(x0 + (k == 4 ? 8 : (k & 1) * 15), z0 + (k == 4 ? 8 : (k >> 1) * 15));
        if (t == null) return false;
        new Chunk(ctx.level(), t, x0, z0).build();
        return true;
    }

    /** One chunk's worth of one field. */
    private static final class Chunk {
        final WorldGenLevel level;
        final AlphaTerrain t;
        final int x0, z0;
        final AlphaTerrain.Cache cache;
        final HashMap<Long, boolean[]> columns = new HashMap<>();
        final BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();

        Chunk(WorldGenLevel level, AlphaTerrain t, int x0, int z0) {
            this.level = level; this.t = t; this.x0 = x0; this.z0 = z0;
            cache = t.new Cache();
        }

        boolean[] column(int x, int z) {
            return columns.computeIfAbsent((long) x << 32 ^ (z & 0xffffffffL), k -> t.column(x, z, cache));
        }

        boolean solid(int x, int y, int z) {
            return y >= LAVA && y < AlphaTerrain.ROOF && column(x, z)[y - LAVA];
        }

        /** Highest island block of a column, or -1. */
        int top(int x, int z) {
            boolean[] c = column(x, z);
            for (int k = c.length - 1; k >= 0; k--) if (c[k]) return LAVA + k;
            return -1;
        }

        boolean here(int x, int z) { return x >= x0 && x < x0 + 16 && z >= z0 && z < z0 + 16; }

        /** Writes only inside this chunk and inside the field. */
        void set(int x, int y, int z, BlockState state) {
            if (!here(x, z) || t.depth(x, z) >= 1 || HangingCities.get().at(x, z) != null) return;
            p.set(x, y, z);
            if (KEEP.contains(level.getBlockState(p).getBlock())) return;
            level.setBlock(p, state, 2);
        }

        void set(int x, int y, int z, Block block) { set(x, y, z, block.defaultBlockState()); }

        boolean air(int x, int y, int z) { return level.getBlockState(p.set(x, y, z)).isAir(); }

        void build() {
            for (int z = z0; z < z0 + 16; z++)
                for (int x = x0; x < x0 + 16; x++) {
                    if (t.depth(x, z) >= 1) continue;
                    land(x, z);
                    sea(x, z);
                    sky(x, z);
                }
            springs();
            traces();
            trees();
            plants();
            lights();
            herds();
        }

        void land(int x, int z) {
            int ceil = HangingRoof.at(x, z), under = 0;
            boolean[] col = column(x, z);
            // top down, so each block knows how deep under the surface it is
            for (int y = ceil - 1; y >= LAVA; y--) {
                boolean full = y < AlphaTerrain.ROOF && col[y - LAVA];
                if (!full) {
                    under = 0;
                    if (!air(x, y, z)) set(x, y, z, Blocks.AIR);
                    continue;
                }
                set(x, y, z, ground(x, y, z, under++));
            }
        }

        /** Open lava under the islands: the crusts of rock the ordinary Nether leaves at sea level are not copied. */
        void sea(int x, int z) {
            IceLine.Hit line = IceLine.get().nearest(x, z);
            if (line != null && line.distance() < 14 || NetherMap.get().ground(x, z) >= 0.5) return;
            for (int y = LAVA - 1; y >= LAVA - 2; y--)
                if (!level.getBlockState(p.set(x, y, z)).is(Blocks.LAVA)) set(x, y, z, Blocks.LAVA);
        }

        Block ground(int x, int y, int z, int under) {
            double patch = t.value(51, x / 14.0, y / 14.0, z / 14.0);
            if (y <= LAVA + 2 && under < 3) return patch > 0 ? Blocks.SAND : Blocks.GRAVEL;
            if (under == 0) return patch > 0.27 ? Blocks.GRAVEL : patch < -0.29 ? Blocks.SAND : Blocks.GRASS_BLOCK;
            if (under < 4) return Blocks.DIRT;
            // old mossy rock shows in patches on the undersides and cliffs
            if (t.value(53, x / 9.0, y / 9.0, z / 9.0) > 0.26) return Blocks.MOSSY_COBBLESTONE;
            double ore = t.rand(55, x >> 1, (y >> 1) * 8191 + (z >> 1));
            if (ore < 0.014) return Blocks.COAL_ORE;
            if (ore < 0.021) return Blocks.IRON_ORE;
            return Blocks.STONE;
        }

        /** The false sky: flat blue with square clouds and a square sun, and rock behind it. */
        void sky(int x, int z) {
            int ceil = HangingRoof.at(x, z);
            // reach past the neighbours' ceilings, so steep country has no slits
            int reach = Math.max(Math.max(HangingRoof.at(x - 1, z), HangingRoof.at(x + 1, z)), Math.max(HangingRoof.at(x, z - 1), HangingRoof.at(x, z + 1)));
            reach = Math.max(ceil, reach - 1);
            int sunX = t.x + (int) ((t.rand(61, 0, 0) - 0.5) * t.radius * 0.7), sunZ = t.z + (int) ((t.rand(61, 1, 0) - 0.5) * t.radius * 0.7);
            BlockState paint = (Math.abs(x - sunX) < SUN && Math.abs(z - sunZ) < SUN ? AlphaBlocks.SUN
                    : cloud(x, z) ? AlphaBlocks.CLOUD : AlphaBlocks.SKY).defaultBlockState();
            for (int y = ceil; y <= reach; y++) set(x, y, z, paint);
            set(x, reach + 1, z, Blocks.NETHERRACK);
            set(x, reach + 2, z, Blocks.NETHERRACK);
        }

        /** Clouds are drawn on a 12 block grid, stretched east to west. */
        boolean cloud(int x, int z) {
            int i = Math.floorDiv(x, 10), k = Math.floorDiv(z, 10);
            return t.value(63, i / 3.6, 0, k / 1.7) > 0.23;
        }

        /** Water pouring off an island edge. Swim up it to get on; a stone landing sits where it meets the lava. */
        void springs() {
            final int cell = 44;
            for (int j = Math.floorDiv(z0 - 4, cell); j <= Math.floorDiv(z0 + 19, cell); j++)
                for (int i = Math.floorDiv(x0 - 4, cell); i <= Math.floorDiv(x0 + 19, cell); i++) spring(i, j, cell);
        }

        void spring(int i, int j, int cell) {
            if (t.rand(71, i, j) > 0.7) return;
            for (int k = 0; k < 40; k++) {
                int x = i * cell + 2 + (int) (t.rand(72, i * 64 + k, j) * (cell - 4)), z = j * cell + 2 + (int) (t.rand(73, i * 64 + k, j) * (cell - 4));
                if (t.depth(x, z) > 0.8) continue;
                Direction to = Direction.from2DDataValue((int) (t.rand(74, i * 64 + k, j) * 4));
                int nx = x + to.getStepX(), nz = z + to.getStepZ();
                int h = top(nx, nz);
                if (h < LAVA + 14 || solid(x, h, z) || solid(x, h + 1, z) || solid(x, h - 1, z) || solid(x, h - 4, z)) continue;
                pour(x, h, z, i, j);
                // most falls are two or three wide, along the lip
                Direction side = to.getClockWise();
                for (int w = 1; w < 2 + (int) (t.rand(79, i, j) * 2); w++) {
                    int wx = x + side.getStepX() * w, wz = z + side.getStepZ() * w;
                    if (!solid(wx, h, wz) && !solid(wx, h - 1, wz) && solid(wx + to.getStepX(), h, wz + to.getStepZ())) pour(wx, h, wz, i, j);
                }
                if (t.rand(75, i, j) < 0.75) {
                    set(nx, h, nz, Blocks.GRASS_BLOCK);
                    for (int c = 1; c <= 1 + (int) (t.rand(76, i, j) * 3); c++) set(nx, h + c, nz, Blocks.SUGAR_CANE);
                }
                return;
            }
        }

        void pour(int x, int h, int z, int i, int j) {
            int y = h - 1;
            set(x, h, z, Blocks.WATER);
            for (; y >= LAVA && !solid(x, y, z); y--)
                set(x, y, z, Blocks.WATER.defaultBlockState().setValue(BlockStateProperties.LEVEL, 8));
            if (y < LAVA) landing(x, z, i, j);
        }

        /** The water has made stone of the lava it fell into. */
        void landing(int x, int z, int i, int j) {
            int r = 2 + (int) (t.rand(77, i, j) * 3);
            for (int dz = -r - 1; dz <= r + 1; dz++)
                for (int dx = -r - 1; dx <= r + 1; dx++) {
                    double d = Math.sqrt(dx * dx + dz * dz) + t.rand(78, x + dx, z + dz) * 1.6;
                    if (d > r + 0.6) continue;
                    set(x + dx, LAVA - 1, z + dz, d < r * 0.45 ? Blocks.OBSIDIAN : Blocks.COBBLESTONE);
                    set(x + dx, LAVA - 2, z + dz, Blocks.COBBLESTONE);
                }
            set(x, LAVA, z, Blocks.WATER.defaultBlockState().setValue(BlockStateProperties.LEVEL, 8));
        }

        /** Oaks in ragged woods with clearings between, as the first forests stood. */
        void trees() {
            final int cell = 5;
            for (int j = Math.floorDiv(z0 - 3, cell); j <= Math.floorDiv(z0 + 18, cell); j++)
                for (int i = Math.floorDiv(x0 - 3, cell); i <= Math.floorDiv(x0 + 18, cell); i++) {
                    int x = i * cell + (int) (t.rand(81, i, j) * cell), z = j * cell + (int) (t.rand(82, i, j) * cell);
                    double wood = t.value(83, x / 52.0, 0, z / 52.0) * 3.2 + 0.22;
                    if (t.rand(84, i, j) > wood || t.depth(x, z) > 0.9) continue;
                    int y = top(x, z);
                    if (y < LAVA + 4 || y > t.ceiling(x, z) - 14 || ground(x, y, z, 0) != Blocks.GRASS_BLOCK) continue;
                    oak(x, y + 1, z, i, j);
                }
        }

        void oak(int x, int y, int z, int i, int j) {
            boolean tall = t.rand(85, i, j) < 0.07, bare = t.rand(86, i, j) < 0.015;
            int height = tall ? 7 + (int) (t.rand(87, i, j) * 3) : 4 + (int) (t.rand(87, i, j) * 3);
            set(x, y - 1, z, Blocks.DIRT);
            if (!bare)
                for (int dy = height - (tall ? 5 : 3); dy <= height; dy++) {
                    int r = dy >= height - 1 ? 1 : tall ? 3 - (height - dy) / 5 : 2;
                    for (int dz = -r; dz <= r; dz++)
                        for (int dx = -r; dx <= r; dx++) {
                            boolean corner = Math.abs(dx) == r && Math.abs(dz) == r;
                            if (corner && (dy == height || t.rand(88, x + dx, (y + dy) * 4099 + z + dz) < 0.5)) continue;
                            if (!here(x + dx, z + dz) || !air(x + dx, y + dy, z + dz)) continue;
                            int dist = Math.max(1, Math.min(6, Math.abs(dx) + Math.abs(dz) + Math.max(0, dy - height + 1)));
                            set(x + dx, y + dy, z + dz, Blocks.OAK_LEAVES.defaultBlockState().setValue(BlockStateProperties.DISTANCE, dist));
                        }
                }
            for (int dy = 0; dy < height; dy++) set(x, y + dy, z, Blocks.OAK_LOG);
        }

        /** Only the two flowers that first existed, and a pumpkin patch now and then. */
        void plants() {
            for (int z = z0; z < z0 + 16; z++)
                for (int x = x0; x < x0 + 16; x++) {
                    if (t.depth(x, z) >= 1) continue;
                    int y = top(x, z);
                    if (y < LAVA + 1 || !air(x, y + 1, z) || !level.getBlockState(p.set(x, y, z)).is(Blocks.GRASS_BLOCK)) continue;
                    double r = t.rand(91, x, z);
                    double bloom = t.value(92, x / 11.0, 0, z / 11.0), gourd = t.value(93, x / 23.0, 0, z / 23.0);
                    if (bloom > 0.2 && r < 0.13) set(x, y + 1, z, t.value(94, x / 19.0, 0, z / 19.0) > 0 ? Blocks.DANDELION : Blocks.POPPY);
                    else if (gourd > 0.33 && r < 0.09) set(x, y + 1, z, Blocks.PUMPKIN);
                }
        }

        /** Copies of what the first people built: dirt pillars, a cobble box, a bridge to nowhere, a sand pyramid. */
        void traces() {
            int n = 5 + (int) (t.rand(101, 0, 0) * 7);
            for (int k = 0; k < n; k++) {
                double a = t.rand(102, k, 0) * 2 * Math.PI, r = t.radius * 0.72 * Math.sqrt(t.rand(103, k, 0));
                int x = t.x + (int) (r * Math.cos(a)), z = t.z + (int) (r * Math.sin(a));
                if (x + 24 < x0 || x - 24 > x0 + 15 || z + 24 < z0 || z - 24 > z0 + 15) continue;
                // the chosen spot may be open air: walk until there is ground
                int y = -1;
                for (int s = 0; s < 12 && y < 0; s++) {
                    x += s % 2 == 0 ? 5 : 0; z += s % 2 == 1 ? 5 : 0;
                    y = top(x, z);
                }
                if (y < LAVA + 3 || y > t.ceiling(x, z) - 16) continue;
                double kind = t.rand(104, k, 0);
                if (kind < 0.4) pillar(x, y, z, k);
                else if (kind < 0.68) shelter(x, y, z, k);
                else if (kind < 0.92) bridge(x, y, z, k);
                else pyramid(x, y, z);
            }
        }

        void pillar(int x, int y, int z, int k) {
            int height = 5 + (int) (t.rand(105, k, 0) * 14);
            for (int dy = 1; dy <= height && y + dy < t.ceiling(x, z) - 2; dy++) set(x, y + dy, z, Blocks.DIRT);
            if (t.rand(106, k, 0) < 0.5) set(x, y + height + 1, z, Blocks.TORCH);
        }

        void shelter(int x, int y, int z, int k) {
            int w = 2 + (t.rand(107, k, 0) < 0.3 ? 1 : 0), height = 3;
            Direction door = Direction.from2DDataValue((int) (t.rand(108, k, 0) * 4));
            for (int dz = -w; dz <= w; dz++)
                for (int dx = -w; dx <= w; dx++) {
                    boolean wall = Math.abs(dx) == w || Math.abs(dz) == w;
                    for (int d = 0; d < 3 && !solid(x + dx, y - d, z + dz); d++) set(x + dx, y - d, z + dz, Blocks.DIRT);
                    set(x + dx, y, z + dz, Blocks.COBBLESTONE);
                    for (int dy = 1; dy <= height; dy++) {
                        boolean gap = dx == door.getStepX() * w && dz == door.getStepZ() * w && dy < 3;
                        set(x + dx, y + dy, z + dz, wall && !gap ? Blocks.COBBLESTONE : Blocks.AIR);
                    }
                    // the roof was never finished all the way
                    if (t.rand(109, x + dx, z + dz) < 0.85) set(x + dx, y + height + 1, z + dz, Blocks.OAK_PLANKS);
                }
            set(x - w + 1, y + 1, z - w + 1, Blocks.CRAFTING_TABLE);
            set(x + w - 1, y + 1, z - w + 1, Blocks.FURNACE);
            set(x - w + 1, y + 1, z + w - 1, Blocks.TORCH);
        }

        void bridge(int x, int y, int z, int k) {
            Direction go = Direction.from2DDataValue((int) (t.rand(110, k, 0) * 4));
            int length = 8 + (int) (t.rand(111, k, 0) * 14), over = 0;
            for (int s = 0; s < 40 && over < length; s++) {
                int bx = x + go.getStepX() * s, bz = z + go.getStepZ() * s;
                if (solid(bx, y, bz)) continue;
                over++;
                set(bx, y, bz, Blocks.COBBLESTONE);
            }
        }

        void pyramid(int x, int y, int z) {
            for (int step = 0; step <= 4; step++)
                for (int dz = step - 4; dz <= 4 - step; dz++)
                    for (int dx = step - 4; dx <= 4 - step; dx++) set(x + dx, y + 1 + step, z + dz, Blocks.SANDSTONE);
        }

        /** Unseen lamps: daylight wherever the sky can be seen, a weaker glow so the undersides can be read. */
        void lights() {
            for (int z = z0; z < z0 + 16; z++) {
                if (Math.floorMod(z, 5) != 2) continue;
                for (int x = x0; x < x0 + 16; x++) {
                    if (Math.floorMod(x, 5) != 2 || t.depth(x, z) > 0.96) continue;
                    int top = Math.max(top(x, z), LAVA);
                    for (int y = LAVA + 4; y < t.ceiling(x, z) - 1; y += 6)
                        if (air(x, y, z))
                            set(x, y, z, Blocks.LIGHT.defaultBlockState().setValue(BlockStateProperties.LEVEL, y > top + 1 ? 15 : 8));
                }
            }
        }

        /** Pigs, sheep, cows and chickens, a herd of one kind at a time. */
        void herds() {
            final int cell = 32;
            for (int j = Math.floorDiv(z0, cell); j <= Math.floorDiv(z0 + 15, cell); j++)
                for (int i = Math.floorDiv(x0, cell); i <= Math.floorDiv(x0 + 15, cell); i++) {
                    int x = i * cell + (int) (t.rand(121, i, j) * cell), z = j * cell + (int) (t.rand(122, i, j) * cell);
                    if (!here(x, z) || t.depth(x, z) > 0.85 || t.rand(123, i, j) > 0.55) continue;
                    List<EntityType<? extends Mob>> kinds = List.of(EntityTypes.PIG, EntityTypes.SHEEP, EntityTypes.COW, EntityTypes.CHICKEN);
                    EntityType<? extends Mob> kind = kinds.get((int) (t.rand(124, i, j) * kinds.size()));
                    int count = 2 + (int) (t.rand(125, i, j) * 4);
                    for (int n = 0; n < count; n++) {
                        int ax = Math.min(x0 + 15, x + n % 3), az = Math.min(z0 + 15, z + n / 3);
                        int y = top(ax, az);
                        if (y < LAVA + 3 || !air(ax, y + 1, az) || !air(ax, y + 2, az)) continue;
                        Mob mob = kind.create(level.getLevel(), EntitySpawnReason.CHUNK_GENERATION);
                        if (mob == null) continue;
                        mob.snapTo(ax + 0.5, y + 1, az + 0.5, (float) (t.rand(126, ax, az) * 360), 0);
                        mob.finalizeSpawn(level, level.getCurrentDifficultyAt(mob.blockPosition()), EntitySpawnReason.CHUNK_GENERATION, null);
                        level.addFreshEntity(mob);
                    }
                }
        }
    }
}
