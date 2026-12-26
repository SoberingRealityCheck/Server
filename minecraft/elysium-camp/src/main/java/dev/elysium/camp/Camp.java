package dev.elysium.camp;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/**
 * One camp: a tent of wool stairs open towards the spawn point, a bedroll in it, a dead campfire before it, the satchel,
 * a surveyor's stake to catch the eye, and whatever else this one's owner left behind.
 *
 * <p>A camp is planned in its own frame: {@code side} runs to the right of someone looking out of the tent, and
 * {@code out} from the tent towards the spawn point. Its tent stands level, on ground cut or built up to suit; everything
 * else follows the lie of the land.
 */
final class Camp {
    private enum Tent { RIDGE, PUP, LEAN_TO }

    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    /** Blocks searched above and below the spawn point for ground. */
    private static final int UP = 24, DOWN = 32;
    private static final String[] CANVAS = {"white", "white", "white", "light_gray", "light_gray", "light_gray", "brown", "brown", "green", "yellow", "orange"};
    private static final String[] BLANKET = {"red", "brown", "green", "blue", "gray", "orange", "cyan"};

    private final ServerLevel level;
    private final RandomSource random;
    private final BlockPos spawn;
    private Direction out, side;
    private int centreX, centreZ, floor;

    private Camp(ServerLevel level, BlockPos spawn, RandomSource random) {
        this.level = level;
        this.spawn = spawn;
        this.random = random;
    }

    /** Builds the camp for a spawn point and says where, or null where there is no dry ground at all. */
    static BlockPos build(ServerLevel level, BlockPos spawn, RandomSource random) {
        Camp camp = new Camp(level, spawn, random);
        Wood wood = Wood.about(level, spawn);
        Tent tent = Tent.values()[random.nextInt(Tent.values().length)];
        int length = 3 + random.nextInt(2);
        if (!camp.choose(length)) return null;
        camp.pitch(tent, length, wood);
        camp.tread(length);
        return new BlockPos(camp.centreX, camp.floor + 1, camp.centreZ);
    }

    /** Tries many places about the spawn point and keeps the most level, open and visible one. */
    private boolean choose(int length) {
        double best = Double.MAX_VALUE;
        int bestX = 0, bestZ = 0, bestFloor = 0;
        Direction bestOut = null;
        for (int attempt = 0; attempt < 160; attempt++) {
            double angle = random.nextDouble() * Math.PI * 2, far = 8 + random.nextDouble() * (attempt < 110 ? 8 : 18);
            int x = spawn.getX() + (int) Math.round(Math.cos(angle) * far), z = spawn.getZ() + (int) Math.round(Math.sin(angle) * far);
            out = Direction.getApproximateNearest(spawn.getX() - x, 0.0, spawn.getZ() - z);
            side = out.getClockWise();
            centreX = x;
            centreZ = z;
            List<Integer> heights = new ArrayList<>();
            int blocked = 0, holes = 0;
            for (int s = -3; s <= 3; s++)
                for (int o = -length; o <= 4; o++) {
                    Integer ground = ground(s, o);
                    if (ground == null) { holes++; continue; }
                    heights.add(ground);
                    for (int y = 1; y <= 3; y++) {
                        BlockState state = level.getBlockState(at(s, o, ground + y));
                        if (state.is(BlockTags.LOGS)) blocked += 8;
                        else if (state.is(BlockTags.LEAVES)) blocked += y > 1 ? 1 : 0;
                        else if (!state.canBeReplaced()) blocked++;
                    }
                }
            if (holes > 2 || heights.isEmpty()) continue;
            heights.sort(null);
            int middle = heights.get(heights.size() / 2);
            int rough = 0;
            for (int h : heights) rough += Math.abs(h - middle);
            double score = rough * 1.0 + blocked * 1.5 + holes * 20 + far * 0.8 + Math.abs(middle + 1 - spawn.getY()) * 1.5;
            // The flag must show from the spawn point, and better the tent with it.
            if (!seen(middle + 4)) score += 80;
            if (!seen(middle + 2)) score += 30;
            score += Math.max(0, middle + 1 - spawn.getY() - 1) * 4;
            if (score < best) {
                best = score;
                bestX = x;
                bestZ = z;
                bestFloor = middle;
                bestOut = out;
            }
        }
        if (bestOut == null) return false;
        centreX = bestX;
        centreZ = bestZ;
        floor = bestFloor;
        out = bestOut;
        side = out.getClockWise();
        return true;
    }

    /** Whether someone standing at the spawn point can see this high above the site. */
    private boolean seen(int y) {
        Vec3 eye = new Vec3(spawn.getX() + 0.5, spawn.getY() + 1.6, spawn.getZ() + 0.5);
        Vec3 mark = new Vec3(centreX + 0.5, y + 0.5, centreZ + 0.5);
        return level.clip(new ClipContext(eye, mark, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, CollisionContext.empty())).getType() == HitResult.Type.MISS;
    }

    private BlockPos at(int s, int o, int y) {
        return new BlockPos(centreX + side.getStepX() * s + out.getStepX() * o, y, centreZ + side.getStepZ() * s + out.getStepZ() * o);
    }

    /** The height of the ground's top block in a column of the camp's frame; null over water or a drop. */
    private Integer ground(int s, int o) {
        BlockPos column = at(s, o, 0);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int y = spawn.getY() + UP; y >= spawn.getY() - DOWN; y--) {
            BlockState state = level.getBlockState(pos.set(column.getX(), y, column.getZ()));
            if (!state.getFluidState().isEmpty()) return null;
            if (state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS)) continue;
            if (Block.isFaceFull(state.getCollisionShape(level, pos), Direction.UP)) return y;
        }
        return null;
    }

    private void set(BlockPos pos, BlockState state) { level.setBlock(pos, state, FLAGS); }

    /** Clears a place, top down so that no half of a tall plant is left hanging. */
    private void clear(BlockPos pos) {
        for (int y = 1; y >= 0; y--) {
            BlockState state = level.getBlockState(pos.above(y));
            if (!state.isAir() && (y == 0 || state.canBeReplaced()) && state.getFluidState().isEmpty()) set(pos.above(y), Blocks.AIR.defaultBlockState());
        }
    }

    /** Puts something on the ground where it lies, if there is any. */
    private BlockPos put(int s, int o, BlockState state) {
        Integer ground = ground(s, o);
        if (ground == null) return null;
        BlockPos pos = at(s, o, ground + 1);
        if (!level.getBlockState(pos).canBeReplaced()) return null;
        clear(pos);
        set(pos, state);
        return pos;
    }

    /** Cuts or fills the tent's floor level, in whatever the ground beside it is made of. */
    private void level(int halfWidth, int length) {
        BlockState top = surface();
        BlockState under = top.is(Blocks.GRASS_BLOCK) || top.is(Blocks.PODZOL) || top.is(Blocks.MYCELIUM) ? Blocks.DIRT.defaultBlockState() : top;
        for (int s = -halfWidth; s <= halfWidth; s++)
            for (int o = -length; o <= 0; o++) {
                Integer ground = ground(s, o);
                int from = ground == null ? floor - 4 : ground;
                for (int y = from + 1; y < floor; y++) set(at(s, o, y), under);
                if (from != floor) set(at(s, o, floor), top);
                for (int y = floor + 4; y > floor; y--) clear(at(s, o, y));
            }
    }

    private BlockState surface() {
        Integer ground = ground(0, 1);
        BlockState state = level.getBlockState(at(0, 1, ground == null ? floor : ground));
        // Things that fall would leave the tent standing on air.
        if (state.is(Blocks.SAND)) return Blocks.SANDSTONE.defaultBlockState();
        if (state.is(Blocks.RED_SAND)) return Blocks.RED_SANDSTONE.defaultBlockState();
        if (state.is(Blocks.GRAVEL) || state.isAir()) return Blocks.COARSE_DIRT.defaultBlockState();
        return state;
    }

    /**
     * What living here did to the ground, not yet grown over: a ragged clearing, worn patches about the fire, and the
     * faint line of a path towards the spawn point. Without it brush hides the camp.
     */
    private void tread(int length) {
        double radius = 5 + random.nextDouble() * 2;
        for (int s = -8; s <= 8; s++)
            for (int o = -length - 3; o <= 9; o++) {
                double far = Math.hypot(s, o - 1);
                // Trodden bare near the middle; further out, tufts have already come back.
                if (far <= radius + random.nextDouble() * 2 - 1 && (far < 3.5 || random.nextFloat() < 0.55f))
                    brush(at(s, o, 0), far < 3.5 && o > 0 ? 0.3f : 0.04f);
            }
        double x = centreX + out.getStepX() * 3, z = centreZ + out.getStepZ() * 3;
        double dx = spawn.getX() - x, dz = spawn.getZ() - z, far = Math.hypot(dx, dz), wander = random.nextDouble() * 4 - 2;
        for (int i = 0; i <= (int) far - 2; i++) {
            double along = i / Math.max(1.0, far), bend = Math.sin(along * Math.PI) * wander;
            int px = (int) Math.round(x + dx * along - dz / Math.max(1.0, far) * bend), pz = (int) Math.round(z + dz * along + dx / Math.max(1.0, far) * bend);
            for (int wide = -1; wide <= 1; wide++)
                if (wide == 0 || random.nextFloat() < 0.4f)
                    brush(new BlockPos(px + (Math.abs(dz) > Math.abs(dx) ? wide : 0), 0, pz + (Math.abs(dz) > Math.abs(dx) ? 0 : wide)), wide == 0 ? 0.25f : 0.05f);
        }
    }

    /** Clears the plants from a column's ground, and now and then wears its turf through. Trees stay. */
    private void brush(BlockPos column, float wear) {
        for (int y = spawn.getY() + UP; y >= spawn.getY() - DOWN; y--) {
            BlockPos pos = new BlockPos(column.getX(), y, column.getZ());
            BlockState state = level.getBlockState(pos);
            if (!state.getFluidState().isEmpty()) return;
            if (state.is(BlockTags.LOGS)) return;
            if (state.is(BlockTags.LEAVES) || !Block.isFaceFull(state.getCollisionShape(level, pos), Direction.UP)) continue;
            // Two blocks of growth at most: anything higher is a tree's crown.
            for (int up = 2; up >= 1; up--) {
                BlockState over = level.getBlockState(pos.above(up));
                boolean plant = over.getFluidState().isEmpty() && !over.is(ElysiumCamp.satchel) && !over.is(BlockTags.WOOL_CARPETS)
                        && !over.is(Blocks.CAMPFIRE) && !(over.getBlock() instanceof net.minecraft.world.level.block.ButtonBlock)
                        && (over.is(BlockTags.LEAVES) || !over.isAir() && over.getCollisionShape(level, pos.above(up)).isEmpty());
                if (plant) set(pos.above(up), Blocks.AIR.defaultBlockState());
            }
            if (random.nextFloat() < wear && (state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.DIRT) || state.is(Blocks.PODZOL)))
                set(pos, Blocks.COARSE_DIRT.defaultBlockState());
            return;
        }
    }

    private static Block wool(String colour, String shape) {
        Block block = vanilla(colour + "_wool" + shape);
        // Without the wool stairs backport the tent is whole blocks of wool: heavier, but still a tent.
        return block == Blocks.AIR ? vanilla(colour + "_wool") : block;
    }

    private static Block vanilla(String path) { return BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(path)); }

    private <T> T pick(T[] from) { return from[random.nextInt(from.length)]; }

    private void pitch(Tent tent, int length, Wood wood) {
        int half = tent == Tent.PUP ? 1 : 2;
        level(half, length);
        String canvas = pick(CANVAS), patch = pick(CANVAS);
        // Years of weather: the odd patch, and a piece or two gone.
        int[] gone = {random.nextFloat() < 0.6f ? 1 : 0};
        int back = -length + 1, y = floor + 1;
        for (int o = back; o <= 0; o++) {
            switch (tent) {
                case RIDGE -> {
                    cloth(at(-2, o, y), canvas, patch, side, false, gone);
                    cloth(at(2, o, y), canvas, patch, side.getOpposite(), false, gone);
                    cloth(at(-1, o, y + 1), canvas, patch, side, o < 0, gone);
                    cloth(at(1, o, y + 1), canvas, patch, side.getOpposite(), o < 0, gone);
                    cloth(at(0, o, y + 2), canvas, patch, null, o < 0, gone);
                }
                case PUP -> {
                    cloth(at(-1, o, y), canvas, patch, side, false, gone);
                    cloth(at(1, o, y), canvas, patch, side.getOpposite(), false, gone);
                    cloth(at(0, o, y + 1), canvas, patch, null, o < 0, gone);
                }
                case LEAN_TO -> {}
            }
        }
        if (tent == Tent.LEAN_TO) {
            for (int s = -2; s <= 2; s++) {
                cloth(at(s, back - 1, y), canvas, patch, out, false, gone);
                cloth(at(s, back, y + 1), canvas, patch, out, true, gone);
                cloth(at(s, back + 1, y + 2), canvas, patch, null, true, gone);
            }
            for (int s : new int[]{-2, 2}) {
                set(at(s, back + 1, y), wood.fence().defaultBlockState());
                set(at(s, back + 1, y + 1), wood.fence().defaultBlockState());
            }
        } else {
            // The back is laced shut, and a pole holds it up.
            if (tent == Tent.RIDGE) {
                set(at(-1, back - 1, y), wool(canvas, "").defaultBlockState());
                set(at(1, back - 1, y), wool(canvas, "").defaultBlockState());
                set(at(0, back - 1, y), wool(canvas, "").defaultBlockState());
                set(at(0, back - 1, y + 1), wool(canvas, "_slab").defaultBlockState());
            } else set(at(0, back - 1, y), wool(canvas, "_slab").defaultBlockState());
            set(at(0, back, y), wood.fence().defaultBlockState());
            if (tent == Tent.RIDGE) set(at(0, back, y + 1), wood.fence().defaultBlockState());
        }
        furnish(tent, length, wood, half);
    }

    private void cloth(BlockPos pos, String canvas, String patch, Direction rises, boolean mayBeGone, int[] gone) {
        if (mayBeGone && gone[0] > 0 && random.nextFloat() < 0.09f) {
            gone[0]--;
            return;
        }
        String colour = random.nextFloat() < 0.08f ? patch : canvas;
        BlockState state = wool(colour, rises == null ? "_slab" : "_stairs").defaultBlockState();
        if (rises != null && state.getBlock() instanceof StairBlock) state = state.setValue(StairBlock.FACING, rises);
        set(pos, state);
    }

    private void furnish(Tent tent, int length, Wood wood, int half) {
        int y = floor + 1, hand = random.nextBoolean() ? 1 : -1;
        // The bedroll: a blanket with its end still rolled.
        int bed = tent == Tent.PUP ? 0 : -hand;
        int foot = -length + 2;
        String blanket = pick(BLANKET);
        set(at(bed, foot, y), vanilla(blanket + "_carpet").defaultBlockState());
        set(at(bed, foot + 1, y), wool(blanket, "_slab").defaultBlockState());

        // The satchel, at the mouth of the tent where it can't be missed.
        BlockState bag = ElysiumCamp.satchel.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, out);
        BlockPos satchel = at(tent == Tent.PUP ? 0 : hand, 0, y);
        set(satchel, bag);

        // A dead fire out front, with a few stones kicked about it.
        int fireSide = random.nextInt(3) - 1, fireOut = 2 + random.nextInt(2);
        put(fireSide, fireOut, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, false).setValue(CampfireBlock.FACING, out));
        for (int i = random.nextInt(4); i > 0; i--)
            put(fireSide + random.nextInt(3) - 1, fireOut + random.nextInt(3) - 1,
                    Blocks.STONE_BUTTON.defaultBlockState().setValue(net.minecraft.world.level.block.ButtonBlock.FACE, net.minecraft.world.level.block.state.properties.AttachFace.FLOOR));
        // Something to sit on, to one side or both.
        int seats = 1 + random.nextInt(2), from = random.nextBoolean() ? 1 : -1;
        for (int i = 0; i < seats; i++) {
            int s = fireSide + (i == 0 ? from : -from) * 2;
            BlockState seat = wood.stripped().defaultBlockState();
            if (seat.hasProperty(RotatedPillarBlock.AXIS)) seat = seat.setValue(RotatedPillarBlock.AXIS, out.getAxis());
            put(s, fireOut, seat);
            if (random.nextBoolean()) put(s, fireOut - 1, seat);
        }

        // The stake: a pole a head taller than the tent, flagged or fitted with a sighting rod.
        int stakeSide = -hand * (half + 1 + random.nextInt(2)), stakeOut = 1 + random.nextInt(2);
        Integer ground = ground(stakeSide, stakeOut);
        if (ground != null) {
            int tall = 3 + random.nextInt(2);
            for (int i = 1; i <= tall; i++) {
                clear(at(stakeSide, stakeOut, ground + i));
                set(at(stakeSide, stakeOut, ground + i), wood.fence().defaultBlockState());
            }
            set(at(stakeSide, stakeOut, ground + tall + 1), vanilla(random.nextFloat() < 0.6f ? "red_carpet" : "lightning_rod").defaultBlockState());
        }

        // Whatever else was left behind, each somewhere about the tent.
        List<BlockState> left = new ArrayList<>();
        if (random.nextFloat() < 0.5f) left.add(Blocks.CARTOGRAPHY_TABLE.defaultBlockState());
        if (random.nextFloat() < 0.35f) left.add(Blocks.CAULDRON.defaultBlockState());
        if (random.nextFloat() < 0.6f) {
            BlockState log = wood.log().defaultBlockState();
            if (log.hasProperty(RotatedPillarBlock.AXIS)) log = log.setValue(RotatedPillarBlock.AXIS, side.getAxis());
            left.add(log);
        }
        for (BlockState thing : left) {
            int s = (random.nextBoolean() ? 1 : -1) * (half + 1), o = -random.nextInt(length);
            put(s, o, thing);
        }
    }
}
