package dev.elysium.atlas.nether;

import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

import java.util.Locale;
import java.util.Set;

/**
 * elysium_atlas:ice_line. A frozen transit channel along each river: a blue ice boat lane at a constant
 * height, packed ice kerbs, snow banks with powder snow drifts, lamps and gantries (some fallen), and every
 * two hundred blocks a halt with a roof, a chest holding a boat and a sign naming the river. Every block is a
 * function of world position, so chunks join in any order.
 */
public final class IceLineFeature extends Feature<NoneFeatureConfiguration> {
    public IceLineFeature(Codec<NoneFeatureConfiguration> codec) { super(codec); }

    /** Lane surface: the ice sits one above the lava. */
    private static final int DECK = NetherMap.LAVA_Y;
    private static final double LANE = 4.5, KERB = 5.7, BANK = 8.0, POST = 6.6;
    private static final int BEAM = DECK + 8, ROOF = DECK + 6, HALT_EVERY = 20;
    private static final ResourceKey<net.minecraft.world.level.storage.loot.LootTable> HALT_LOOT =
            ResourceKey.create(Registries.LOOT_TABLE, Identifier.fromNamespaceAndPath("elysium_atlas", "chests/ice_halt"));

    /** Structures the channel must not cut: fortresses, bastions, stations and player-like blocks. */
    private static final Set<Block> KEEP = Set.of(Blocks.BEDROCK, Blocks.NETHER_BRICKS, Blocks.NETHER_BRICK_FENCE,
            Blocks.NETHER_BRICK_STAIRS, Blocks.NETHER_BRICK_SLAB, Blocks.POLISHED_BLACKSTONE_BRICKS,
            Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS, Blocks.GILDED_BLACKSTONE, Blocks.CHEST, Blocks.SPAWNER,
            Blocks.OBSIDIAN, Blocks.NETHER_PORTAL);

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        if (!NetherMap.active()) return false;
        WorldGenLevel level = ctx.level();
        int x0 = ctx.origin().getX() & ~15, z0 = ctx.origin().getZ() & ~15;
        IceLine line = IceLine.get();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        boolean any = false;
        for (int z = z0; z < z0 + 16; z++) {
            for (int x = x0; x < x0 + 16; x++) {
                IceLine.Hit hit = line.nearest(x, z);
                if (hit == null || hit.distance() > BANK || NetherMap.get().ground(x, z) < 0) continue;
                any = true;
                channel(level, p, x, z, hit.distance());
            }
        }
        for (IceLine.Fixture f : line.fixturesNear(x0, z0)) {
            if (NetherMap.get().ground((int) Math.floor(f.x()), (int) Math.floor(f.z())) < 0) continue;
            any = true;
            Painter at = new Painter(level, x0, z0, f);
            if (f.number() % HALT_EVERY == HALT_EVERY / 2) halt(at, line);
            else if ((f.number() & 1) == 0) gantry(at, line);
            else lamp(at, line);
        }
        return any;
    }

    /** The blocks an explosion may take: all but the ice the line itself is made of. */
    public static java.util.List<BlockPos> spare(net.minecraft.server.level.ServerLevel level, java.util.List<BlockPos> blown) {
        if (blown.isEmpty() || level.dimension() != net.minecraft.world.level.Level.NETHER || !NetherMap.active()) return blown;
        java.util.List<BlockPos> left = new java.util.ArrayList<>(blown.size());
        for (BlockPos p : blown) {
            boolean ours = false;
            if (p.getY() >= DECK - 4 && p.getY() <= DECK + 1 && level.getBlockState(p).is(net.minecraft.tags.BlockTags.ICE)) {
                IceLine.Hit hit = IceLine.get().nearest(p.getX(), p.getZ());
                ours = hit != null && hit.distance() <= BANK;
            }
            if (!ours) left.add(p);
        }
        return left;
    }

    private void channel(WorldGenLevel level, BlockPos.MutableBlockPos p, int x, int z, double d) {
        int top;                        // highest solid block of the channel floor
        BlockState surface;
        if (d <= LANE) {
            top = DECK;
            surface = Blocks.BLUE_ICE.defaultBlockState();
            if (hash(x >> 1, z >> 1, 2) < 0.04) surface = Blocks.PACKED_ICE.defaultBlockState();   // old repairs
        } else if (d <= KERB) {
            top = DECK + 1;
            surface = Blocks.PACKED_ICE.defaultBlockState();
        } else {
            double drift = hash(x >> 2, z >> 2, 3);
            top = DECK + (drift < 0.35 ? 1 : 0);
            surface = drift < 0.6 ? Blocks.SNOW_BLOCK.defaultBlockState() : Blocks.PACKED_ICE.defaultBlockState();
            if (drift > 0.93 && d < 7.5) surface = Blocks.POWDER_SNOW.defaultBlockState();
        }
        causeway(level, p, x, z);
        set(level, p.set(x, DECK, z), top > DECK ? Blocks.PACKED_ICE.defaultBlockState() : surface);
        if (top > DECK) set(level, p.set(x, top, z), surface);
        clear(level, p, x, z, top + 1);
    }

    /** Solid ice down to the bed, so the line also crosses open lava. */
    private static void causeway(WorldGenLevel level, BlockPos.MutableBlockPos p, int x, int z) {
        for (int y = DECK - 1; y >= DECK - 4; y--) {
            BlockState s = level.getBlockState(p.set(x, y, z));
            if (s.isAir() || !s.getFluidState().isEmpty() || y >= DECK - 1) set(level, p, Blocks.PACKED_ICE.defaultBlockState());
        }
    }

    private static void clear(WorldGenLevel level, BlockPos.MutableBlockPos p, int x, int z, int from) {
        for (int y = from; y <= BEAM + 4; y++) {
            p.set(x, y, z);
            if (!level.getBlockState(p).isAir()) set(level, p, Blocks.AIR.defaultBlockState());
        }
    }

    /** Writes around one fixture in line coordinates (u along the line, v across it), inside one chunk only. */
    private static final class Painter {
        final WorldGenLevel level;
        final int x0, z0;
        final IceLine.Fixture f;
        final BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();

        Painter(WorldGenLevel level, int x0, int z0, IceLine.Fixture f) {
            this.level = level; this.x0 = x0; this.z0 = z0; this.f = f;
        }

        double x(double u, double v) { return f.x() + u * f.dirX() - v * f.dirZ(); }
        double z(double u, double v) { return f.z() + u * f.dirZ() + v * f.dirX(); }
        boolean inside(int x, int z) { return x >= x0 && x < x0 + 16 && z >= z0 && z < z0 + 16; }

        void block(double u, double v, int y, BlockState s) {
            int x = (int) Math.floor(x(u, v)), z = (int) Math.floor(z(u, v));
            if (inside(x, z)) set(level, p.set(x, y, z), s);
        }

        interface Column { void at(int x, int z, double u, double v); }

        /** Every column of this chunk whose centre lies in the rectangle. */
        void area(double u0, double u1, double v0, double v1, Column c) {
            for (int z = z0; z < z0 + 16; z++)
                for (int x = x0; x < x0 + 16; x++) {
                    double ex = x + 0.5 - f.x(), ez = z + 0.5 - f.z();
                    double u = ex * f.dirX() + ez * f.dirZ(), v = ez * f.dirX() - ex * f.dirZ();
                    if (u >= u0 && u <= u1 && v >= v0 && v <= v1) c.at(x, z, u, v);
                }
        }
    }

    /** True if this spot would stand in the lane of some line (a junction or a tight bend). */
    private static boolean inLane(IceLine line, double x, double z, double margin) {
        IceLine.Hit h = line.nearest((int) Math.floor(x), (int) Math.floor(z));
        return h != null && h.distance() < margin;
    }

    private void gantry(Painter at, IceLine line) {
        int n = at.f.number();
        double wear = hash(n, at.f.river().hashCode(), 4);
        if (wear < 0.08) return;                                   // fallen
        int lost = wear < 0.32 ? (hash(n, 7, 5) < 0.5 ? 1 : -1) : 0;
        for (int side : new int[]{-1, 1}) {
            double v = side * POST;
            if (inLane(line, at.x(0, v), at.z(0, v), KERB)) continue;
            if (side == lost) {                                    // the stump
                at.block(0, v, DECK + 2, Blocks.BASALT.defaultBlockState());
                at.block(0, v, DECK + 1, Blocks.BASALT.defaultBlockState());
            } else {
                for (int y = DECK - 1; y <= BEAM; y++) at.block(0, v, y, Blocks.POLISHED_BASALT.defaultBlockState());
            }
        }
        double from = lost < 0 ? -1.5 : -POST, to = lost > 0 ? 1.5 : POST;
        at.area(-0.6, 0.6, from, to, (x, z, u, v) -> {
            set(at.level, at.p.set(x, BEAM, z), Blocks.DEEPSLATE_TILES.defaultBlockState());
            if (Math.abs(v) > 1.6 && Math.abs(v) < 5.8 && hash(x, z, 6) < 0.35) {     // icicles
                set(at.level, at.p.set(x, BEAM - 1, z), Blocks.PACKED_ICE.defaultBlockState());
                if (hash(x, z, 8) < 0.4) set(at.level, at.p.set(x, BEAM - 2, z), Blocks.BLUE_ICE.defaultBlockState());
            }
        });
        at.block(0, 0, BEAM - 1, chain());
        at.block(0, 0, BEAM - 2, lantern(true));
    }

    private void lamp(Painter at, IceLine line) {
        double v = ((at.f.number() & 2) == 0 ? 1 : -1) * (LANE + 0.7);
        if (inLane(line, at.x(0, v), at.z(0, v), LANE)) return;
        at.block(0, v, DECK + 2, lantern(false));
        at.block(0, v, DECK + 1, Blocks.PACKED_ICE.defaultBlockState());
    }

    private void halt(Painter at, IceLine line) {
        int side = 1;
        if (inLane(line, at.x(0, 9), at.z(0, 9), KERB + 1)) side = -1;
        if (side < 0 && inLane(line, at.x(0, -9), at.z(0, -9), KERB + 1)) { gantry(at, line); return; }
        int s = side;
        double near = s > 0 ? KERB : -11.5, far = s > 0 ? 11.5 : -KERB;
        at.area(-5.5, 5.5, near, far, (x, z, u, v) -> {
            if (inLane(line, x + 0.5, z + 0.5, KERB)) return;
            causeway(at.level, at.p, x, z);
            set(at.level, at.p.set(x, DECK, z), Blocks.PACKED_ICE.defaultBlockState());
            set(at.level, at.p.set(x, DECK + 1, z), (hash(x, z, 9) < 0.12 ? Blocks.SNOW_BLOCK : Blocks.DEEPSLATE_TILES).defaultBlockState());
            clear(at.level, at.p, x, z, DECK + 2);
            double av = Math.abs(v);
            if (av > 6.9 && av < 11.1 && Math.abs(u) < 4.6 && hash(x, z, 10) > 0.1)      // roof, a few slates gone
                set(at.level, at.p.set(x, ROOF, z), Blocks.DEEPSLATE_TILE_SLAB.defaultBlockState());
        });
        for (int u : new int[]{-4, 4})
            for (int y = DECK + 2; y < ROOF; y++) at.block(u, s * 10.5, y, Blocks.POLISHED_BASALT.defaultBlockState());
        for (int u : new int[]{-2, 2}) at.block(u, s * 8.5, ROOF - 1, lantern(true));

        Direction toLane = Direction.getApproximateNearest(s * at.f.dirZ(), 0, -s * at.f.dirX());
        int cx = (int) Math.floor(at.x(0, s * 10.1)), cz = (int) Math.floor(at.z(0, s * 10.1));
        if (at.inside(cx, cz)) {
            BlockPos pos = new BlockPos(cx, DECK + 2, cz);
            at.level.setBlock(pos, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, toLane), 2);
            RandomizableContainer.setBlockEntityLootTable(at.level, net.minecraft.util.RandomSource.create(pos.asLong()), pos, HALT_LOOT);
        }
        sign(at, s);
    }

    private static void sign(Painter at, int s) {
        int x = (int) Math.floor(at.x(2.5, s * 6.5)), z = (int) Math.floor(at.z(2.5, s * 6.5));
        if (!at.inside(x, z)) return;
        double fx = s * at.f.dirZ(), fz = -s * at.f.dirX();        // towards the lane
        int rotation = (int) Math.round(Math.toDegrees(Math.atan2(-fx, fz)) / 22.5) & 15;
        BlockPos pos = new BlockPos(x, DECK + 2, z);
        at.level.setBlock(pos, Blocks.DARK_OAK_SIGN.defaultBlockState().setValue(StandingSignBlock.ROTATION, rotation), 2);
        var be = at.level.getBlockEntity(pos);
        if (be == null) return;
        String river = at.f.river().isEmpty() ? "UNNAMED" : at.f.river().toUpperCase(Locale.ROOT);
        CompoundTag text = new CompoundTag();
        ListTag lines = new ListTag();
        for (String l : new String[]{"", river, "LINE", "halt " + (at.f.number() / HALT_EVERY + 1)}) lines.add(StringTag.valueOf(l));
        text.put("messages", lines);
        text.putString("color", "light_blue");
        text.putBoolean("has_glowing_text", true);
        CompoundTag tag = new CompoundTag();
        tag.put("front_text", text);
        be.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, at.level.registryAccess(), tag));
    }

    private static BlockState chain() {
        return Blocks.IRON_CHAIN.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.Y);
    }

    private static BlockState lantern(boolean hanging) {
        return Blocks.SOUL_LANTERN.defaultBlockState().setValue(BlockStateProperties.HANGING, hanging);
    }

    private static void set(WorldGenLevel level, BlockPos p, BlockState s) {
        if (!KEEP.contains(level.getBlockState(p).getBlock())) level.setBlock(p, s, 2);
    }

    private static double hash(int x, int z, int salt) {
        long h = x * 0x9E3779B97F4A7C15L + z * 0xC2B2AE3D27D4EB4FL + salt * 0x165667B19E3779F9L;
        h = (h ^ (h >>> 31)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 29)) * 0x94D049BB133111EBL;
        return ((h ^ (h >>> 32)) >>> 11) * 0x1.0p-53;
    }
}
