package dev.elysium.atlas.nether;

import com.mojang.serialization.Codec;
import dev.elysium.atlas.Atlas;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.RandomSource;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraft.world.level.storage.TagValueInput;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * elysium_atlas:hanging_city. Under each big overworld city, its copy hangs from the Nether's roof: a plate of
 * streets with ruined towers upside down beneath it, chains and lamps, and one mast with a ladder reaching
 * down to a landing above the lava. The landing's sign says which city is overhead.
 */
public final class HangingCityFeature extends Feature<NoneFeatureConfiguration> {
    public HangingCityFeature(Codec<NoneFeatureConfiguration> codec) { super(codec); }

    /** Underside of the plate; everything between OPEN_FROM and here is cleared. */
    private static final int PLATE = 104, PLATE_TOP = 111, OPEN_FROM = 46, LANDING = NetherMap.LAVA_Y + 1;
    private static final int LOT = 22, STREET = 5, STOREY = 6;
    private static final ResourceKey<net.minecraft.world.level.storage.loot.LootTable> LOOT =
            ResourceKey.create(Registries.LOOT_TABLE, Identifier.fromNamespaceAndPath("elysium_atlas", "chests/hanging_city"));
    private static final Set<Block> KEEP = Set.of(Blocks.BEDROCK, Blocks.NETHER_BRICKS, Blocks.NETHER_BRICK_FENCE,
            Blocks.NETHER_BRICK_STAIRS, Blocks.POLISHED_BLACKSTONE_BRICKS, Blocks.CHEST, Blocks.SPAWNER, Blocks.OBSIDIAN, Blocks.NETHER_PORTAL);

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        if (!Atlas.active()) return false;
        WorldGenLevel level = ctx.level();
        int x0 = ctx.origin().getX() & ~15, z0 = ctx.origin().getZ() & ~15;
        HangingCities cities = HangingCities.get();
        Set<HangingCities.City> here = new HashSet<>();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int z = z0; z < z0 + 16; z++)
            for (int x = x0; x < x0 + 16; x++) {
                HangingCities.City c = cities.at(x, z);
                if (c == null) continue;
                here.add(c);
                plate(level, p, c, x, z);
                tower(level, p, c, x, z);
            }
        // the mast reaches past the outline of a small city, so look around the chunk too
        for (int dz = -16; dz <= 16; dz += 16)
            for (int dx = -16; dx <= 16; dx += 16) {
                HangingCities.City c = cities.at(x0 + 8 + dx, z0 + 8 + dz);
                if (c != null) here.add(c);
            }
        for (HangingCities.City c : here) mast(level, p, c, x0, z0);
        return !here.isEmpty();
    }

    private void plate(WorldGenLevel level, BlockPos.MutableBlockPos p, HangingCities.City c, int x, int z) {
        for (int y = OPEN_FROM; y < PLATE; y++) {
            p.set(x, y, z);
            if (!level.getBlockState(p).isAir()) set(level, p, Blocks.AIR.defaultBlockState());
        }
        // lots are centred half a lot off the city centre; streets run between them
        int u = Math.floorMod(x - c.x() + 2, LOT), v = Math.floorMod(z - c.z() + 2, LOT);
        boolean street = u < STREET || v < STREET;
        double r = hash(x, z, 1);
        BlockState under = street
                ? (r < 0.15 ? Blocks.BLACKSTONE : Blocks.POLISHED_BLACKSTONE).defaultBlockState()
                : (r < 0.25 ? Blocks.CRACKED_DEEPSLATE_TILES : r < 0.3 ? Blocks.SMOOTH_BASALT : Blocks.DEEPSLATE_TILES).defaultBlockState();
        boolean lamp = street && (u == 2 && v % 11 == 8 || v == 2 && u % 11 == 8);
        set(level, p.set(x, PLATE, z), lamp ? Blocks.SHROOMLIGHT.defaultBlockState() : under);
        for (int y = PLATE + 1; y <= PLATE_TOP; y++)
            set(level, p.set(x, y, z), Blocks.BLACKSTONE.defaultBlockState());
        double hang = hash(x, z, 2);
        if (hang < 0.012) {                                       // loose chains, some still carrying a lamp
            int length = 4 + (int) (hash(x, z, 3) * 34);
            for (int y = PLATE - 1; y > PLATE - length; y--)
                set(level, p.set(x, y, z), Blocks.IRON_CHAIN.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.Y));
            if (hang < 0.005)
                set(level, p.set(x, PLATE - length, z), Blocks.SOUL_LANTERN.defaultBlockState().setValue(BlockStateProperties.HANGING, true));
        }
    }

    /**
     * This column's part of the tower on its lot: an upside-down ruined frame. Posts every four blocks, a floor
     * every six, a few surviving wall panels and lit windows, each corner broken off at its own height. Taller
     * towards the middle of the city, so the skyline reads from far off.
     */
    private void tower(WorldGenLevel level, BlockPos.MutableBlockPos p, HangingCities.City c, int x, int z) {
        int gx = x - c.x() + 2, gz = z - c.z() + 2;
        int lx = Math.floorDiv(gx, LOT), lz = Math.floorDiv(gz, LOT), u = Math.floorMod(gx, LOT) - STREET, v = Math.floorMod(gz, LOT) - STREET;
        if (u < 0 || v < 0) return;
        int sx = c.x() * 31 + lx, sz = c.z() * 31 + lz;              // this lot
        if (hash(sx, sz, 20) < 0.22) return;                          // an empty lot
        // footprint: 9, 13 or 17 wide on a four block grid, centred in the lot
        int w = 9 + 4 * (int) (hash(sx, sz, 21) * 3), d = 9 + 4 * (int) (hash(sx, sz, 22) * 3);
        u -= (LOT - STREET - w) / 2;
        v -= (LOT - STREET - d) / 2;
        if (u < 0 || v < 0 || u >= w || v >= d) return;
        double centre = Math.hypot(lx * LOT + 13.5, lz * LOT + 13.5) / c.radius();
        double tall = Math.max(0.25, 1 - 0.65 * centre);
        int height = (int) Math.min(PLATE - LANDING - 7, 14 + hash(sx, sz, 23) * 30 + tall * 32);
        boolean edgeU = u == 0 || u == w - 1, edgeV = v == 0 || v == d - 1, post = u % 4 == 0 && v % 4 == 0;
        // where this side of the building has broken away: a slant across the lot plus jagged ends on each bay
        double slant = (u / (double) w - 0.5) * (hash(sx, sz, 24) - 0.5) + (v / (double) d - 0.5) * (hash(sx, sz, 25) - 0.5);
        int length = (int) (height * (1 + 0.9 * slant) - hash(sx * 17 + u / 4, sz * 17 + v / 4, 26) * 10);
        length = Math.max(3, Math.min(length, PLATE - LANDING - 7));
        BlockState frame = hash(sx, sz, 27) < 0.5 ? Blocks.DEEPSLATE_TILES.defaultBlockState() : Blocks.POLISHED_BLACKSTONE.defaultBlockState();
        for (int k = 1; k <= length; k++) {
            int y = PLATE - k, floor = k / STOREY;
            BlockState s = null;
            if (post) {
                s = Blocks.POLISHED_BASALT.defaultBlockState();
            } else if (k % STOREY == 0) {
                // ring beams mostly survive; the slabs inside mostly do not
                if (edgeU || edgeV) s = hash(sx * 7 + u / 4, sz * 7 + v / 4 + floor * 13, 28) < 0.82 ? frame : null;
                else if (hash(sx * 7 + u / 4, sz * 7 + v / 4 + floor * 13, 29) < 0.28) s = Blocks.CRACKED_DEEPSLATE_TILES.defaultBlockState();
            } else if (edgeU != edgeV) {
                int bay = (edgeU ? v : u) / 4, side = edgeU ? (u == 0 ? 0 : 1) : (v == 0 ? 2 : 3);
                double panel = hash(sx * 11 + bay * 5 + side, sz * 11 + floor, 30);
                boolean window = k % STOREY >= 2 && k % STOREY <= 4 && (edgeU ? v : u) % 4 == 2;
                if (panel < 0.035) s = window ? Blocks.SHROOMLIGHT.defaultBlockState() : Blocks.DEEPSLATE_BRICKS.defaultBlockState();
                else if (panel < 0.3 && !window) s = Blocks.DEEPSLATE_BRICKS.defaultBlockState();
            }
            if (s != null) set(level, p.set(x, y, z), s);
        }
        // strands of growth from the broken ends
        if ((edgeU || edgeV) && hash(x, z, 31) < 0.05) {
            int y = PLATE - length - 1;
            if (!level.getBlockState(p.set(x, y + 1, z)).isAir()) {
                int strand = 2 + (int) (hash(x, z, 32) * 9);
                for (int i = 0; i < strand && y - i > LANDING + 3; i++)
                    set(level, p.set(x, y - i, z), (i == strand - 1 || y - i == LANDING + 4 ? Blocks.WEEPING_VINES : Blocks.WEEPING_VINES_PLANT).defaultBlockState());
            }
        }
        if (post && hash(x, z, 33) < 0.12 && !level.getBlockState(p.set(x, PLATE - length, z)).isAir())
            set(level, p.set(x, PLATE - length - 1, z), Blocks.SOUL_LANTERN.defaultBlockState().setValue(BlockStateProperties.HANGING, true));
    }

    /** A ladder up a basalt mast from a landing above the lava to a lookout under the plate. */
    private void mast(WorldGenLevel level, BlockPos.MutableBlockPos p, HangingCities.City c, int x0, int z0) {
        int mx = c.x(), mz = c.z();                               // the crossing of the two main streets
        if (Math.abs(mx - (x0 + 8)) > 16 || Math.abs(mz - (z0 + 8)) > 16) return;
        // the landing sits on the lava, or on the ground where the city stands over overworld water
        NetherMap map = NetherMap.get();
        double g = map.ground(mx, mz);
        int deck = g < 0 ? LANDING : Math.max(LANDING, (int) Math.ceil(map.floor(mx, mz, g)));
        for (int z = mz - 3; z <= mz + 3; z++)
            for (int x = mx - 3; x <= mx + 3; x++) {
                if (x < x0 || x > x0 + 15 || z < z0 || z > z0 + 15) continue;
                int ring = Math.max(Math.abs(x - mx), Math.abs(z - mz));
                for (int y = LANDING - 4; y <= deck; y++) set(level, p.set(x, y, z), Blocks.BLACKSTONE.defaultBlockState());
                for (int y = deck + 1; y < deck + 7; y++) set(level, p.set(x, y, z), Blocks.AIR.defaultBlockState());
                if (ring == 3 && (x + z & 1) == 0) set(level, p.set(x, deck + 1, z), Blocks.POLISHED_BLACKSTONE_WALL.defaultBlockState());
                if (ring >= 2) set(level, p.set(x, PLATE - 7, z), Blocks.DEEPSLATE_TILES.defaultBlockState());   // lookout
            }
        for (int y = deck + 1; y < PLATE; y++) {
            at(level, p, x0, z0, mx, y, mz, Blocks.POLISHED_BASALT.defaultBlockState());
            at(level, p, x0, z0, mx, y, mz + 1, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.SOUTH));
            if (y % 16 == 0) at(level, p, x0, z0, mx + 1, y, mz, Blocks.SHROOMLIGHT.defaultBlockState());
        }
        BlockPos chest = new BlockPos(mx - 2, PLATE - 6, mz);
        if (chest.getX() >= x0 && chest.getX() <= x0 + 15 && chest.getZ() >= z0 && chest.getZ() <= z0 + 15) {
            level.setBlock(chest, Blocks.CHEST.defaultBlockState(), 2);
            RandomizableContainer.setBlockEntityLootTable(level, RandomSource.create(chest.asLong()), chest, LOOT);
        }
        sign(level, c, x0, z0, mx + 1, deck + 1, mz + 2);
    }

    private static void sign(WorldGenLevel level, HangingCities.City c, int x0, int z0, int x, int y, int z) {
        if (x < x0 || x > x0 + 15 || z < z0 || z > z0 + 15) return;
        BlockPos pos = new BlockPos(x, y, z);
        level.setBlock(pos, Blocks.DARK_OAK_SIGN.defaultBlockState().setValue(StandingSignBlock.ROTATION, 0), 2);
        var be = level.getBlockEntity(pos);
        if (be == null) return;
        ListTag lines = new ListTag();
        for (String l : new String[]{"above you", c.name().toUpperCase(Locale.ROOT), "", ""}) lines.add(StringTag.valueOf(l));
        CompoundTag text = new CompoundTag(), tag = new CompoundTag();
        text.put("messages", lines);
        text.putString("color", "orange");
        text.putBoolean("has_glowing_text", true);
        tag.put("front_text", text);
        be.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), tag));
    }

    private static void at(WorldGenLevel level, BlockPos.MutableBlockPos p, int x0, int z0, int x, int y, int z, BlockState s) {
        if (x >= x0 && x <= x0 + 15 && z >= z0 && z <= z0 + 15) set(level, p.set(x, y, z), s);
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
