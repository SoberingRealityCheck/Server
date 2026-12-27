package dev.elysium.earth.gen;

import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.block.state.properties.WallSide;

/**
 * The small stuff on a buried computer's surfaces: pipes, conduits, vents, cabinets, switches, trays. It comes in
 * panels a few blocks across, so that it reads as parts someone fitted and not as noise. All of it is dark, and
 * nothing here gives light but the projectors.
 */
final class Greeble {
    static final Identifier PROJECTOR = Identifier.fromNamespaceAndPath("elysium_projector", "projector");

    private static BlockState block(String name) { return BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(name)).defaultBlockState(); }

    static final BlockState OBSERVER = block("observer"), PISTON = block("piston");
    private static final BlockState AIR = Blocks.AIR.defaultBlockState(), POST = block("polished_blackstone_wall"), POST2 = block("deepslate_tile_wall"), BARS = block("iron_bars"),
            CHAIN = block("iron_chain"), FLAP = block("iron_trapdoor"), BUTTON = block("polished_blackstone_button"), LEVER = block("lever"), HOOK = block("tripwire_hook"),
            BLACK = block("polished_blackstone"), CHISEL = block("chiseled_polished_blackstone"), DARK = block("chiseled_deepslate"), TUFF = block("chiseled_tuff"),
            SLAB = block("polished_blackstone_slab"), STAIRS = block("polished_blackstone_stairs"), KNOB = block("heavy_core"), ROD = block("polished_basalt"),
            CABLE = block("black_carpet"), GRIND = block("grindstone");

    private static final BlockState BEAM = Works.part("industrial_iron_block", BLACK);

    /** Whether the projector mod is there; without it a dead housing hangs in its place. */
    static boolean projects() { return BuiltInRegistries.BLOCK.containsKey(PROJECTOR); }

    static BlockState projector(Direction way) {
        if (!projects()) return CHISEL;
        return BuiltInRegistries.BLOCK.getValue(PROJECTOR).defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, way);
    }

    static BlockState facing(BlockState state, Direction d, boolean ahead) { return state.setValue(BlockStateProperties.FACING, ahead ? d : d.getOpposite()); }

    /** A length of pipe lying along a wall, on a bracket to it if held says which way that is. */
    private static BlockState lying(BlockState wall, Direction along, Direction held) {
        if (held != null) wall = wall.setValue(WallBlock.PROPERTY_BY_DIRECTION.get(held), WallSide.LOW);
        return wall.setValue(WallBlock.UP, false).setValue(WallBlock.PROPERTY_BY_DIRECTION.get(along), WallSide.LOW).setValue(WallBlock.PROPERTY_BY_DIRECTION.get(along.getOpposite()), WallSide.LOW);
    }

    /** A flap standing flat against what is behind it. */
    private static BlockState flat(Direction out) { return FLAP.setValue(BlockStateProperties.HORIZONTAL_FACING, out).setValue(BlockStateProperties.OPEN, true); }

    /** Something small fixed to an upright face, sticking out of it: q from 0 to 1 picks what. */
    static BlockState fitting(Direction out, double q) {
        if (q < 0.06) return Works.part("speedometer", flat(out), "facing", out.getSerializedName());
        if (q < 0.4) return BUTTON.setValue(BlockStateProperties.ATTACH_FACE, AttachFace.WALL).setValue(BlockStateProperties.HORIZONTAL_FACING, out);
        if (q < 0.55) return LEVER.setValue(BlockStateProperties.ATTACH_FACE, AttachFace.WALL).setValue(BlockStateProperties.HORIZONTAL_FACING, out);
        if (q < 0.7) return HOOK.setValue(BlockStateProperties.HORIZONTAL_FACING, out);
        return flat(out);
    }

    /** One block out from a room's wall. */
    static BlockState wall(Noise noise, long key, Direction wallward, int along, int y, int high) {
        Direction out = wallward.getOpposite(), right = wallward.getClockWise();
        int cell = Math.floorDiv(along, 4), i = Math.floorMod(along, 4), row = Math.floorDiv(y - 1, 4), j = Math.floorMod(y - 1, 4);
        double riser = noise.hash(key + cell, 0, 230), kind = noise.hash(key + cell, row + 1, 231), q = noise.hash(key + along, y, 232);
        // Risers go the whole height, clamped every so often.
        if (riser < 0.36) {
            if (i == 0) return y % 5 == 2 ? BLACK : POST;
            if (i == 1 && riser < 0.24) return y % 5 == 2 ? BLACK : riser < 0.12 ? CHAIN : POST2;
            if (i == 3 && riser < 0.08) return ROD;
            return i == 2 && q < 0.35 ? fitting(out, q / 0.35) : null;
        }
        // A conduit round the whole room at one height.
        if (y == high - 3 && y > 4) return lying(POST2, right, i % 2 == 0 ? wallward : null);
        if (kind < 0.18) return null;
        if (kind < 0.36) {
            // Conduits, with a junction somewhere.
            if (j == 0 || j == 2) return i == (int) (kind * 100) % 4 ? CHISEL : lying(j == 0 ? POST : POST2, right, i % 2 == 0 ? wallward : null);
            return null;
        }
        if (kind < 0.56) {
            // A cabinet standing on the floor, or a box hung on the wall.
            if (i == 3) return j == 1 ? fitting(out, q) : null;
            if (j == 3) return i == 1 ? KNOB : null;
            if (j == 2) return STAIRS.setValue(BlockStateProperties.HORIZONTAL_FACING, wallward);
            if (row > 0 && j == 0) return STAIRS.setValue(BlockStateProperties.HORIZONTAL_FACING, wallward).setValue(BlockStateProperties.HALF, Half.TOP);
            return q < 0.05 ? Works.part("encased_fan", DARK, "facing", out.getSerializedName()) : q < 0.35 ? facing(OBSERVER, out, true) : q < 0.6 ? DARK : q < 0.8 ? CHISEL : BLACK;
        }
        if (kind < 0.66) return j < 3 && i < 3 ? flat(out) : null;
        if (kind < 0.9) return q < 0.55 ? fitting(out, q / 0.55) : null;
        if (i == 1) return j == 3 ? GRIND.setValue(BlockStateProperties.ATTACH_FACE, AttachFace.WALL).setValue(BlockStateProperties.HORIZONTAL_FACING, out) : BARS;
        return j == 0 ? SLAB : null;
    }

    /** Under a ceiling: down is 0 against it, f and s the room's own coordinates. */
    static BlockState ceiling(Noise noise, long key, int f, int s, int down, Direction ahead) {
        // Beams across, a tray of cables along, and boxes hung between them.
        if (Math.floorMod(f, 6) == 0) return down == 0 ? BEAM : down == 1 && Math.floorMod(s, 6) == 3 ? POST : null;
        if (down == 0 && Math.abs(s + 2) <= 1) return s == -2 ? lying(POST, ahead, null) : lying(POST2, ahead, null);
        double box = noise.hash(key + Math.floorDiv(f, 3), Math.floorDiv(s, 3), 235);
        int i = Math.floorMod(f, 3), j = Math.floorMod(s, 3);
        if (box < 0.2) {
            if (i > 1 || j > 1) return null;
            return down == 0 ? BLACK : down == 1 ? (box < 0.1 ? DARK : TUFF) : i == 0 && j == 0 ? CHAIN : null;
        }
        if (box < 0.32) return i == 1 && j == 1 ? down == 0 ? facing(PISTON, Direction.DOWN, true) : down == 1 ? CHAIN : POST2 : null;
        if (box < 0.5) return down == 0 ? FLAP.setValue(BlockStateProperties.HALF, Half.TOP) : null;
        return box < 0.6 && down < 2 && i == 1 && j == 0 ? BARS : null;
    }

    /** Laid on the floor: hatches, cable runs, the odd fallen part. Nothing one can't walk over. */
    static BlockState floor(Noise noise, long key, int f, int s) {
        double cell = noise.hash(key + Math.floorDiv(f, 3), Math.floorDiv(s, 3), 236), q = noise.hash(key + f, s, 237);
        if (cell < 0.07) return Math.floorMod(f, 3) < 2 && Math.floorMod(s, 3) < 2 ? FLAP : null;
        if (Math.floorMod(f + key, 11) == 3 && q < 0.8 || Math.floorMod(s + (key >> 4), 13) == 5 && q < 0.7) return CABLE;
        return q < 0.006 ? KNOB : q < 0.012 ? BUTTON.setValue(BlockStateProperties.ATTACH_FACE, AttachFace.FLOOR) : null;
    }

    /** One block out from the chamber's great wall, whose faces run eight ways: only parts that look right from any. */
    static BlockState shell(Noise noise, int x, int y, int z) {
        double column = noise.hash(x, z, 240), panel = noise.hash(Math.floorDiv(x, 5) * 31L + Math.floorDiv(z, 5), Math.floorDiv(y, 6), 241);
        if (column < 0.16) return Math.floorMod(y, 9) == 4 ? CHISEL : POST;
        if (column < 0.24) return Math.floorMod(y, 7) == 0 ? BLACK : CHAIN;
        if (panel < 0.2) return Math.floorMod(y, 2) == 0 ? SLAB.setValue(BlockStateProperties.SLAB_TYPE, SlabType.TOP) : AIR;
        if (panel < 0.34) return noise.hash(x + 131L * y, z, 242) < 0.6 ? DARK : BLACK;
        return panel < 0.42 ? BARS : AIR;
    }
}
