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

    /** Everything from OPEN_FROM up to the city's plate is cleared. */
    private static final int THICK = 7, OPEN_FROM = 46, LANDING = NetherMap.LAVA_Y + 1;
    private static final int LOT = 22, STREET = 5, STOREY = 6;
    private static final ResourceKey<net.minecraft.world.level.storage.loot.LootTable> LOOT =
            ResourceKey.create(Registries.LOOT_TABLE, Identifier.fromNamespaceAndPath("elysium_atlas", "chests/hanging_city"));
    private static final Set<Block> KEEP = Set.of(Blocks.BEDROCK, Blocks.NETHER_BRICKS, Blocks.NETHER_BRICK_FENCE,
            Blocks.NETHER_BRICK_STAIRS, Blocks.POLISHED_BLACKSTONE_BRICKS, Blocks.CHEST, Blocks.SPAWNER, Blocks.OBSIDIAN, Blocks.NETHER_PORTAL);

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        if (!NetherMap.active()) return false;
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
        final int plate = HangingRoof.plate(c);
        for (int y = OPEN_FROM; y < plate; y++) {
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
        boolean lamp = street && (u == 2 && v % 7 == 5 || v == 2 && u % 7 == 5);
        set(level, p.set(x, plate, z), lamp ? Blocks.SHROOMLIGHT.defaultBlockState() : under);
        for (int y = plate + 1; y <= plate + THICK; y++)
            set(level, p.set(x, y, z), Blocks.BLACKSTONE.defaultBlockState());
        double hang = hash(x, z, 2);
        if (hang < 0.012) {                                       // loose chains, some still carrying a lamp
            int length = 4 + (int) (hash(x, z, 3) * 34);
            for (int y = plate - 1; y > plate - length; y--)
                set(level, p.set(x, y, z), Blocks.IRON_CHAIN.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.Y));
            if (hang < 0.005)
                set(level, p.set(x, plate - length, z), Blocks.SOUL_LANTERN.defaultBlockState().setValue(BlockStateProperties.HANGING, true));
        }
    }

    /**
     * This column's part of the tower on its lot: an upside-down ruined frame. Posts every four blocks, a floor
     * every six, a few surviving wall panels and lit windows, each corner broken off at its own height. Taller
     * towards the middle of the city, so the skyline reads from far off.
     */
    private enum Kind { FRAME, STEPPED, ROUND, MASONRY, SPIRE }

    /** Ring beam, wall panel and column of each building material. */
    private static final Block[][] MATERIALS = {
            {Blocks.DEEPSLATE_TILES, Blocks.DEEPSLATE_BRICKS, Blocks.POLISHED_BASALT},
            {Blocks.POLISHED_BLACKSTONE, Blocks.BLACKSTONE, Blocks.POLISHED_BASALT},
            {Blocks.TUFF_BRICKS, Blocks.POLISHED_TUFF, Blocks.CHISELED_TUFF},
            {Blocks.DARK_PRISMARINE, Blocks.PRISMARINE_BRICKS, Blocks.POLISHED_DEEPSLATE},
            {Blocks.NETHER_BRICKS, Blocks.RED_NETHER_BRICKS, Blocks.POLISHED_DEEPSLATE}};

    /** How far in from its footprint a building stands {@code k} blocks down. */
    private static int inset(Kind kind, int k, int height, int w, int d) {
        if (kind == Kind.STEPPED) return k > height * 2 / 3 ? 4 : k > height / 3 ? 2 : 0;
        if (kind == Kind.SPIRE) return Math.max(0, k % 14 < 2 || k < 8 ? Math.min(w, d) / 2 - 4 : Math.min(w, d) / 2 - 2);
        return 0;
    }

    private void tower(WorldGenLevel level, BlockPos.MutableBlockPos p, HangingCities.City c, int x, int z) {
        final int plate = HangingRoof.plate(c);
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
        int max = plate - LANDING - 7;
        // with more room under it a city has a taller skyline
        double room = Math.clamp((plate - LANDING) / 71.0, 1, 1.7);
        int height = (int) Math.min(max, (14 + hash(sx, sz, 23) * 30 + tall * 32) * room);
        // five kinds of building, so no two neighbours hang alike
        double pick = hash(sx, sz, 34);
        Kind kind = pick < 0.34 ? Kind.FRAME : pick < 0.52 ? Kind.STEPPED : pick < 0.70 ? Kind.ROUND : pick < 0.90 ? Kind.MASONRY : Kind.SPIRE;
        if (kind == Kind.SPIRE) height = Math.min(max, height + 14);
        // where this side of the building has broken away: a slant across the lot plus jagged ends on each bay
        double slant = (u / (double) w - 0.5) * (hash(sx, sz, 24) - 0.5) + (v / (double) d - 0.5) * (hash(sx, sz, 25) - 0.5);
        int length = (int) (height * (1 + 0.9 * slant) - hash(sx * 17 + u / 4, sz * 17 + v / 4, 26) * 10);
        length = Math.max(3, Math.min(length, max));
        int material = (int) (hash(sx, sz, 27) * MATERIALS.length);
        BlockState frame = MATERIALS[material][0].defaultBlockState(), wall = MATERIALS[material][1].defaultBlockState();
        BlockState column = MATERIALS[material][2].defaultBlockState();
        BlockState lamp = (hash(sx, sz, 35) < 0.3 ? Blocks.SEA_LANTERN : hash(sx, sz, 35) < 0.6 ? Blocks.OCHRE_FROGLIGHT : Blocks.SHROOMLIGHT).defaultBlockState();
        double cu = u - (w - 1) / 2.0, cv = v - (d - 1) / 2.0;
        int lowest = 0;
        for (int k = 1; k <= length; k++) {
            int y = plate - k, floor = k / STOREY;
            boolean ledge = k % STOREY == 0;
            // a floor in twelve still has its lights on
            boolean lit = hash(sx + floor * 101, sz, 36) < 0.085;
            boolean window = k % STOREY >= 2 && k % STOREY <= 4;
            boolean edge, post, joint = false;
            int along, side;
            if (kind == Kind.ROUND) {
                double r = Math.hypot(cu, cv), outer = Math.min(w, d) / 2.0;
                if (r > outer) continue;
                edge = r > outer - 1.3;
                along = (int) Math.round((Math.atan2(cv, cu) + Math.PI) * outer);
                side = 0;
                post = edge && along % 5 == 0;
            } else {
                // stepped towers narrow twice on the way down; spires are a needle with collars
                int inset = inset(kind, k, height, w, d), over = inset(kind, k - 1, height, w, d), under = inset(kind, k + 1, height, w, d);
                int in = Math.min(Math.min(u, w - 1 - u), Math.min(v, d - 1 - v));
                if (in < inset) continue;
                // a wide part closes over the narrower one next to it, or the two would not touch
                joint = in <= Math.max(over, under) && Math.max(over, under) > inset;
                boolean eu = u == inset || u == w - 1 - inset, ev = v == inset || v == d - 1 - inset;
                edge = eu || ev;
                along = eu ? v : u;
                side = eu ? (u == inset ? 0 : 1) : (v == inset ? 2 : 3);
                post = kind == Kind.SPIRE ? eu && ev : (u - inset) % 4 == 0 && (v - inset) % 4 == 0 || eu && ev;
            }
            BlockState s = null;
            if (joint) {
                s = frame;
            } else if (post) {
                s = column;
            } else if (ledge) {
                // ring beams mostly survive; the slabs inside mostly do not
                if (edge) s = hash(sx * 7 + along / 4 + side * 31, sz * 7 + floor * 13, 28) < 0.84 ? frame : null;
                else if (hash(sx * 7 + u / 4, sz * 7 + v / 4 + floor * 13, 29) < 0.26) s = Blocks.CRACKED_DEEPSLATE_TILES.defaultBlockState();
            } else if (edge) {
                double panel = hash(sx * 11 + along / 4 * 5 + side, sz * 11 + floor, 30);
                boolean pane = window && (kind == Kind.MASONRY ? along % 3 == 1 : along % 4 == 2);
                double solid = kind == Kind.MASONRY ? 0.82 : kind == Kind.SPIRE ? 0.9 : 0.26;
                if (pane && (lit ? panel < 0.6 : panel < 0.012)) s = lamp;
                else if (panel < solid && !pane) s = hash(x * 13 + k, z, 37) < 0.04 ? null : wall;
            } else if (lit && kind != Kind.SPIRE && k % STOREY == STOREY - 1 && u % 5 == 2 && v % 5 == 2) {
                s = lamp;
            }
            if (s != null) {
                set(level, p.set(x, y, z), s);
                lowest = k;
            }
        }
        // strands of growth from the broken ends
        if (lowest == 0) return;
        if (hash(x, z, 31) < 0.02) {
            int y = plate - lowest - 1;
            if (!level.getBlockState(p.set(x, y + 1, z)).isAir()) {
                int strand = 2 + (int) (hash(x, z, 32) * 9);
                for (int i = 0; i < strand && y - i > LANDING + 3; i++)
                    set(level, p.set(x, y - i, z), (i == strand - 1 || y - i == LANDING + 4 ? Blocks.WEEPING_VINES : Blocks.WEEPING_VINES_PLANT).defaultBlockState());
            }
        }
        else if (hash(x, z, 33) < 0.012)
            set(level, p.set(x, plate - lowest - 1, z), Blocks.SOUL_LANTERN.defaultBlockState().setValue(BlockStateProperties.HANGING, true));
    }

    /** A ladder up a basalt mast from a landing above the lava to a lookout under the plate. */
    private void mast(WorldGenLevel level, BlockPos.MutableBlockPos p, HangingCities.City c, int x0, int z0) {
        final int plate = HangingRoof.plate(c);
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
                for (int y = plate - 6; y < plate - 3; y++) set(level, p.set(x, y, z), Blocks.AIR.defaultBlockState());
                set(level, p.set(x, plate - 7, z), Blocks.DEEPSLATE_TILES.defaultBlockState());   // lookout; the ladder pierces it
            }
        for (int y = deck + 1; y < plate; y++) {
            at(level, p, x0, z0, mx, y, mz, Blocks.POLISHED_BASALT.defaultBlockState());
            at(level, p, x0, z0, mx, y, mz + 1, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.SOUTH));
            if (y % 16 == 0) at(level, p, x0, z0, mx + 1, y, mz, Blocks.SHROOMLIGHT.defaultBlockState());
        }
        BlockPos chest = new BlockPos(mx - 2, plate - 6, mz);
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
