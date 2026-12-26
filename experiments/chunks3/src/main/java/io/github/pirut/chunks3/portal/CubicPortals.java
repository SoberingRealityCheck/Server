package io.github.pirut.chunks3.portal;

import io.github.pirut.chunks3.mc.Nbt;
import io.github.pirut.chunks3.Cubic;
import io.github.pirut.chunks3.CubeWorld;
import io.github.pirut.chunks3.CubicLevel;
import io.github.pirut.chunks3.ServerCubeWorld;
import io.github.pirut.chunks3.gen.CubeGenerator;
import io.github.pirut.chunks3.mixin.NetherPortalAccess;
import java.util.HashSet;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.util.BlockUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.NetherPortalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Nether portals of the cubic Earth. The Nether and the End stay vanilla dimensions; a player
 * who left the cubic world for them comes back to it, everyone else to the vanilla overworld.
 * Vanilla finds portals through the overworld's point-of-interest store, which only spans the
 * carrier's few blocks of height, so the cubic world keeps its own list of portal blocks and
 * builds new portals on the real ground.
 */
public final class CubicPortals {
    /** Player tag: this player's overworld is the cubic world. Tags are saved and survive death. */
    public static final String HOME_TAG = "earthplatform.cubic_home";
    /** Vanilla's overworld search radius for a portal arriving from the Nether, at vanilla's scale of 8. */
    private static final int SEARCH = 128;
    /**
     * A wider search before building a new portal. The Nether side of a portal can stand up to 16
     * Nether blocks (128 here) from where the Earth portal maps to, so the way back may land just
     * past {@link #SEARCH}; building a second portal there would strand the first one on real
     * terrain, often far up or down a slope.
     */
    private static final int LINK_SEARCH = SEARCH + 16 * 8;

    /** Knows the cubic world's portal a player last came in through. */
    public interface Memory {
        /** That portal, if {@code netherPortal} is where the player arrived from it, else null. */
        @Nullable BlockPos origin(ServerPlayer player, BlockPos netherPortal);
    }
    private static volatile Memory memory = (player, portal) -> null;
    /** For worlds whose Nether is so much smaller that portals far apart share one Nether portal. */
    public static void remember(Memory known) { memory = known; }

    /** How far from the target a new portal may move to find level ground. */
    private static final int BUILD_SEARCH = 16;

    private CubicPortals() {}

    public static boolean livesInCubic(ServerPlayer player) {
        return Cubic.isCubic(player.level().dimension()) || player.entityTags().contains(HOME_TAG);
    }

    @Nullable public static ServerLevel cubicLevel(ServerLevel any) {
        var home = Cubic.home();
        ServerLevel level = home == null ? null : any.getServer().getLevel(home);
        return level != null && CubicLevel.of(level) instanceof ServerCubeWorld ? level : null;
    }

    /**
     * Where a Nether portal leads an entity standing in it, when that is the cubic world: always
     * for players who live there, and for anything else when the portal was built from it.
     */
    @Nullable public static net.minecraft.world.level.portal.TeleportTransition fromNether(ServerLevel nether, Entity entity, BlockPos portal) {
        ServerLevel cubic = cubicLevel(nether);
        if (cubic == null || !(CubicLevel.of(cubic) instanceof ServerCubeWorld cubes)) return null;
        double scale = DimensionType.getTeleportationScale(nether.dimensionType(), cubic.dimensionType());
        // One step inside a portal must not change where it leads, so at a large scale the portal counts, not the feet.
        double x = scale > 16 ? portal.getX() : entity.getX(), z = scale > 16 ? portal.getZ() : entity.getZ();
        BlockPos target = cubic.getWorldBorder().clampToBounds(x * scale, entity.getY(), z * scale);
        Registry registry = Registry.of(cubic);
        BlockPos origin = entity instanceof ServerPlayer player ? memory.origin(player, portal) : null;
        BlockPos found = origin == null ? null : nearest(cubes, registry, origin, SEARCH);
        // Only the next portal block or two: with portals 16 Nether blocks apart shared, as at vanilla's scale, a new
        // Nether portal could not lead anywhere new for many hundred blocks around.
        int near = Math.max(SEARCH, (int) (1.5 * scale));
        if (found == null) found = nearest(cubes, registry, target, near);
        if (found == null) found = nearest(cubes, registry, target, Math.max(LINK_SEARCH, near));
        boolean home = entity instanceof ServerPlayer player && player.entityTags().contains(HOME_TAG);
        if (found == null && !home) return null;

        BlockUtil.FoundRectangle exit;
        if (found != null) {
            BlockState state = cubes.getBlockState(found);
            exit = BlockUtil.getLargestRectangleAround(found, state.getValue(NetherPortalBlock.AXIS), 21, Direction.Axis.Y, 21,
                    pos -> cubes.getBlockState(pos) == state);
        } else {
            if (!ready(cubes, target.getX(), target.getZ())) return null;
            Direction.Axis axis = nether.getBlockState(portal).getOptionalValue(NetherPortalBlock.AXIS).orElse(Direction.Axis.X);
            exit = build(cubic, cubes, target.getX(), target.getZ(), axis);
        }
        return NetherPortalAccess.chunks3$exit(entity, portal, exit, cubic,
                net.minecraft.world.level.portal.TeleportTransition.PLAY_PORTAL_SOUND);
    }

    /** The registered portal block closest to a target column within a square, checked against the real block. */
    @Nullable private static BlockPos nearest(ServerCubeWorld cubes, Registry registry, BlockPos target, int search) {
        while (true) {
            BlockPos best = null;
            long bestDistance = Long.MAX_VALUE;
            for (BlockPos pos : registry.portals) {
                long dx = pos.getX() - target.getX(), dz = pos.getZ() - target.getZ();
                if (Math.abs(dx) > search || Math.abs(dz) > search) continue;
                // Prefer the nearest column, then the lowest block, so the rectangle grows from its bottom.
                long distance = (dx * dx + dz * dz) * 65536L + (pos.getY() - (long) CubeWorld.MIN_Y);
                if (distance < bestDistance) { bestDistance = distance; best = pos; }
            }
            if (best == null) return null;
            cubes.loadAround(best);
            if (cubes.getBlockState(best).is(Blocks.NETHER_PORTAL)) return best;
            // Not made or read yet is not the same as gone.
            if (!cubes.isLoaded(best)) return null;
            registry.remove(best);
        }
    }

    /** Longest a new portal waits for the map of the land it comes out on, in milliseconds. */
    private static final long PATIENCE = 30_000;

    /**
     * Waits until the ground about a column can be asked for: nobody has been near where a new portal comes out, so a
     * generator that fetches its data may not have it yet. False when it can't be had, and the portal leads nowhere for now.
     */
    private static boolean ready(ServerCubeWorld cubes, int x, int z) {
        CubeGenerator generator = cubes.generator();
        long until = System.currentTimeMillis() + PATIENCE;
        while (true) {
            cubes.readyGround(x, z).join();
            try {
                generator.surfaceY(x, z);
                generator.waterY(x, z);
                return true;
            } catch (RuntimeException failure) {
                if (!generator.missingData(failure)) throw failure;
                if (System.currentTimeMillis() > until) return false;
            }
            try {
                Thread.sleep(50);
            } catch (InterruptedException stop) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
    }

    /**
     * Builds a portal near a column: on the nearest level dry ground with room to step out, else
     * on an obsidian platform at the target, clearing the space around it like vanilla does.
     */
    private static BlockUtil.FoundRectangle build(ServerLevel level, ServerCubeWorld cubes, int x, int z, Direction.Axis axis) {
        CubeGenerator generator = cubes.generator();
        int ground = Math.max(generator.surfaceY(x, z), generator.waterY(x, z));
        for (int dz = -2; dz <= 2; dz++) for (int dx = -2; dx <= 2; dx++) for (int dy = -1; dy <= 1; dy++) {
            cubes.loadNow((x >> 4) + dx, (ground >> 4) + dy, (z >> 4) + dz);
        }
        Direction along = axis == Direction.Axis.X ? Direction.EAST : Direction.SOUTH;
        Direction across = along.getClockWise();
        BlockPos spot = null;
        for (int radius = 0; radius <= BUILD_SEARCH && spot == null; radius++) {
            for (int dz = -radius; dz <= radius && spot == null; dz++) for (int dx = -radius; dx <= radius; dx++) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) != radius) continue;
                BlockPos base = new BlockPos(x + dx, ground(cubes, x + dx, z + dz) + 1, z + dz);
                if (fits(cubes, base, along, across)) { spot = base; break; }
            }
        }
        if (spot == null) {
            spot = new BlockPos(x, ground + 1, z);
            for (int i = -1; i <= 2; i++) for (int j = -1; j <= 1; j++) {
                BlockPos column = spot.relative(along, i).relative(across, j);
                level.setBlock(column.below(), Blocks.OBSIDIAN.defaultBlockState(), 3);
                for (int k = 0; k < 4; k++) level.setBlock(column.above(k), Blocks.AIR.defaultBlockState(), 3);
            }
        }
        for (int i = -1; i <= 2; i++) for (int k = -1; k <= 3; k++) {
            if (i == -1 || i == 2 || k == -1 || k == 3) level.setBlock(spot.relative(along, i).above(k), Blocks.OBSIDIAN.defaultBlockState(), 3);
        }
        BlockState portal = Blocks.NETHER_PORTAL.defaultBlockState().setValue(NetherPortalBlock.AXIS, axis);
        for (int i = 0; i <= 1; i++) for (int k = 0; k <= 2; k++) level.setBlock(spot.relative(along, i).above(k), portal, 18);
        return new BlockUtil.FoundRectangle(spot, 2, 3);
    }

    /** The top ground block of a column, below any tree canopy standing on it. */
    private static int ground(ServerCubeWorld cubes, int x, int z) {
        int y = cubes.skyTop(x, z), floor = y - 48;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(x, y, z);
        while (y > floor) {
            BlockState state = cubes.getBlockState(pos.setY(y));
            if (!(state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS) || state.isAir() || state.canBeReplaced() && state.getFluidState().isEmpty())) break;
            y--;
        }
        return y;
    }

    /** Solid ground under a 4 by 3 footprint, open air above it for the frame and to step out. */
    private static boolean fits(ServerCubeWorld cubes, BlockPos base, Direction along, Direction across) {
        Level level = cubes.level();
        for (int i = -1; i <= 2; i++) for (int j = -1; j <= 1; j++) {
            BlockPos column = base.relative(along, i).relative(across, j);
            BlockPos below = column.below();
            BlockState floor = cubes.getBlockState(below);
            if (!cubes.isLoaded(below) || !floor.getFluidState().isEmpty() || !floor.isFaceSturdy(level, below, Direction.UP)) return false;
            for (int k = 0; k < 4; k++) {
                BlockState above = cubes.getBlockState(column.above(k));
                if (!above.isAir() && !(above.canBeReplaced() && above.getFluidState().isEmpty())) return false;
            }
            if (!cubes.isLoaded(column.above(4))) return false;
        }
        return true;
    }

    /** Keeps the portal list in step with the cubic world's blocks. */
    public static void blockChanged(ServerLevel cubic, BlockPos pos, BlockState old, BlockState now) {
        boolean was = old.is(Blocks.NETHER_PORTAL), is = now.is(Blocks.NETHER_PORTAL);
        if (was == is) return;
        Registry registry = Registry.of(cubic);
        if (is) registry.add(pos.immutable()); else registry.remove(pos);
    }

    /** Every Nether portal block in the cubic world, saved with the dimension. */
    static final class Registry extends SavedData {
        private static final net.minecraft.resources.Identifier NAME =
                net.minecraft.resources.Identifier.fromNamespaceAndPath("chunks3", "cubic_portals");
        final Set<BlockPos> portals = new HashSet<>();

        private static final com.mojang.serialization.Codec<Registry> CODEC = com.mojang.serialization.Codec.INT_STREAM.fieldOf("portals").codec()
                .xmap(ints -> unpack(ints.toArray()), registry -> java.util.stream.IntStream.of(registry.pack()));
        // Vanilla's saved data must name a data fixer: the command storage's fixes touch none of this file's fields.
        private static final net.minecraft.world.level.saveddata.SavedDataType<Registry> TYPE = new net.minecraft.world.level.saveddata.SavedDataType<>(
                NAME, Registry::new, CODEC, net.minecraft.util.datafix.DataFixTypes.SAVED_DATA_COMMAND_STORAGE);
        
        static Registry of(ServerLevel cubic) { return cubic.getDataStorage().computeIfAbsent(TYPE); }

        private static Registry unpack(int[] packed) {
            Registry registry = new Registry();
            for (int i = 0; i + 2 < packed.length; i += 3) registry.portals.add(new BlockPos(packed[i], packed[i + 1], packed[i + 2]));
            return registry;
        }

        private int[] pack() {
            int[] packed = new int[portals.size() * 3];
            int i = 0;
            for (BlockPos pos : portals) { packed[i++] = pos.getX(); packed[i++] = pos.getY(); packed[i++] = pos.getZ(); }
            return packed;
        }

        void add(BlockPos pos) { if (portals.add(pos)) setDirty(); }
        void remove(BlockPos pos) { if (portals.remove(pos)) setDirty(); }
    }
}
