package dev.elysium.atlas.nether;

import com.mojang.serialization.Codec;
import dev.elysium.atlas.Atlas;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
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
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.storage.TagValueInput;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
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
    private static final int LOT = 64;
    private static final ResourceKey<net.minecraft.world.level.storage.loot.LootTable> LOOT =
            ResourceKey.create(Registries.LOOT_TABLE, Identifier.fromNamespaceAndPath("elysium_atlas", "chests/hanging_city"));
    private static final Set<Block> KEEP = Set.of(Blocks.BEDROCK, Blocks.NETHER_BRICKS, Blocks.NETHER_BRICK_FENCE,
            Blocks.NETHER_BRICK_STAIRS, Blocks.POLISHED_BLACKSTONE_BRICKS, Blocks.CHEST, Blocks.SPAWNER, Blocks.OBSIDIAN, Blocks.NETHER_PORTAL);
    private static volatile StructureTemplate[] towers;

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
            }
        // towers and mast reach past the outline, so look around the chunk too
        for (int dz = -48; dz <= 48; dz += 24)
            for (int dx = -48; dx <= 48; dx += 24) {
                HangingCities.City c = cities.at(x0 + 8 + dx, z0 + 8 + dz);
                if (c != null) here.add(c);
            }
        for (HangingCities.City c : here) towers(level, c, x0, z0);
        if (!here.isEmpty()) weather(level, p, x0, z0);
        for (HangingCities.City c : here) mast(level, p, c, x0, z0);
        return !here.isEmpty();
    }

    private void plate(WorldGenLevel level, BlockPos.MutableBlockPos p, HangingCities.City c, int x, int z) {
        for (int y = OPEN_FROM; y < PLATE; y++) {
            p.set(x, y, z);
            if (!level.getBlockState(p).isAir()) set(level, p, Blocks.AIR.defaultBlockState());
        }
        // lots are centred half a lot off the city centre; streets run between them
        int u = Math.floorMod(x - c.x() + 3, LOT), v = Math.floorMod(z - c.z() + 3, LOT);
        boolean street = u < 7 || v < 7;
        double r = hash(x, z, 1);
        BlockState under = street
                ? (r < 0.15 ? Blocks.BLACKSTONE : Blocks.POLISHED_BLACKSTONE).defaultBlockState()
                : (r < 0.25 ? Blocks.CRACKED_DEEPSLATE_TILES : r < 0.3 ? Blocks.SMOOTH_BASALT : Blocks.DEEPSLATE_TILES).defaultBlockState();
        boolean lamp = street && (u == 3 && Math.floorMod(v, 11) == 0 || v == 3 && Math.floorMod(u, 11) == 0);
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

    private void towers(WorldGenLevel level, HangingCities.City c, int x0, int z0) {
        StructureTemplate[] t = templates(level);
        BoundingBox chunk = new BoundingBox(x0, level.getMinY(), z0, x0 + 15, PLATE - 1, z0 + 15);
        int lots = c.radius() / LOT + 1;
        for (int j = -lots; j < lots; j++)
            for (int i = -lots; i < lots; i++) {
                int cx = c.x() + i * LOT + LOT / 2, cz = c.z() + j * LOT + LOT / 2;
                if (Math.hypot(cx - c.x(), cz - c.z()) > c.radius() + 24) continue;
                if (Math.abs(cx - (x0 + 8)) > 48 || Math.abs(cz - (z0 + 8)) > 48) continue;
                if (hash(cx, cz, 4) < 0.2) continue;                                   // an empty lot
                StructureTemplate st = t[(int) (hash(cx, cz, 5) * t.length)];
                StructurePlaceSettings s = new StructurePlaceSettings().setRotation(Rotation.values()[(int) (hash(cx, cz, 6) * 4)])
                        .setBoundingBox(chunk).setIgnoreEntities(true).setLiquidSettings(LiquidSettings.IGNORE_WATERLOGGING);
                BoundingBox b = st.getBoundingBox(s, BlockPos.ZERO);
                BlockPos pos = new BlockPos(cx - (b.minX() + b.maxX()) / 2, PLATE - (b.maxY() + 1), cz - (b.minZ() + b.maxZ()) / 2);
                if (pos.getY() + b.minY() < LANDING + 6) pos = pos.atY(LANDING + 6 - b.minY());   // clear the stations and the line
                st.placeInWorld(level, pos, pos, s, RandomSource.create((long) cx * 341873128712L + cz), 2);
            }
    }

    /**
     * The templates are thick with growth, which hides the frames. Strip most of it, and light a few floors so
     * the towers read as buildings against the dark.
     */
    private void weather(WorldGenLevel level, BlockPos.MutableBlockPos p, int x0, int z0) {
        for (int z = z0; z < z0 + 16; z++)
            for (int x = x0; x < x0 + 16; x++) {
                boolean vines = hash(x, z, 11) < 0.85;            // whole strands, so none are left floating
                for (int y = OPEN_FROM - 8; y < PLATE; y++) {
                    BlockState s = level.getBlockState(p.set(x, y, z));
                    if (s.isAir()) continue;
                    Block b = s.getBlock();
                    if (b == Blocks.NETHER_WART_BLOCK || b == Blocks.WARPED_WART_BLOCK) {
                        if (hash(x * 31 + y, z, 12) < 0.85) level.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
                    } else if (b == Blocks.WEEPING_VINES || b == Blocks.WEEPING_VINES_PLANT
                            || b == Blocks.TWISTING_VINES || b == Blocks.TWISTING_VINES_PLANT) {
                        if (vines) level.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
                    } else if (s.is(Blocks.DEEPSLATE_TILES) || s.is(Blocks.CRACKED_DEEPSLATE_TILES) || s.is(Blocks.SMOOTH_BASALT)) {
                        // a lamp under a floor, or a window still lit
                        if (level.getBlockState(p.set(x, y - 1, z)).isAir()) {
                            double r = hash(x * 31 + y, z, 13);
                            if (r < 0.012) level.setBlock(p, Blocks.SOUL_LANTERN.defaultBlockState().setValue(BlockStateProperties.HANGING, true), 2);
                            else if (r < 0.022) level.setBlock(p.set(x, y, z), Blocks.SHROOMLIGHT.defaultBlockState(), 2);
                        }
                    }
                }
            }
    }

    /** A ladder up a basalt mast from a landing above the lava to a lookout under the plate. */
    private void mast(WorldGenLevel level, BlockPos.MutableBlockPos p, HangingCities.City c, int x0, int z0) {
        int mx = c.x(), mz = c.z();                               // the crossing of the two main streets
        if (Math.abs(mx - (x0 + 8)) > 16 || Math.abs(mz - (z0 + 8)) > 16) return;
        for (int z = mz - 3; z <= mz + 3; z++)
            for (int x = mx - 3; x <= mx + 3; x++) {
                if (x < x0 || x > x0 + 15 || z < z0 || z > z0 + 15) continue;
                int ring = Math.max(Math.abs(x - mx), Math.abs(z - mz));
                for (int y = LANDING - 4; y <= LANDING; y++) set(level, p.set(x, y, z), Blocks.BLACKSTONE.defaultBlockState());
                for (int y = LANDING + 1; y < LANDING + 6; y++) set(level, p.set(x, y, z), Blocks.AIR.defaultBlockState());
                if (ring == 3 && (x + z & 1) == 0) set(level, p.set(x, LANDING + 1, z), Blocks.POLISHED_BLACKSTONE_WALL.defaultBlockState());
                if (ring >= 2) set(level, p.set(x, PLATE - 7, z), Blocks.DEEPSLATE_TILES.defaultBlockState());   // lookout
            }
        for (int y = LANDING + 1; y < PLATE; y++) {
            at(level, p, x0, z0, mx, y, mz, Blocks.POLISHED_BASALT.defaultBlockState());
            at(level, p, x0, z0, mx, y, mz + 1, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.SOUTH));
            if (y % 16 == 0) at(level, p, x0, z0, mx + 1, y, mz, Blocks.SHROOMLIGHT.defaultBlockState());
        }
        BlockPos chest = new BlockPos(mx - 2, PLATE - 6, mz);
        if (chest.getX() >= x0 && chest.getX() <= x0 + 15 && chest.getZ() >= z0 && chest.getZ() <= z0 + 15) {
            level.setBlock(chest, Blocks.CHEST.defaultBlockState(), 2);
            RandomizableContainer.setBlockEntityLootTable(level, RandomSource.create(chest.asLong()), chest, LOOT);
        }
        sign(level, c, x0, z0, mx + 1, mz + 2);
    }

    private static void sign(WorldGenLevel level, HangingCities.City c, int x0, int z0, int x, int z) {
        if (x < x0 || x > x0 + 15 || z < z0 || z > z0 + 15) return;
        BlockPos pos = new BlockPos(x, LANDING + 1, z);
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

    private static StructureTemplate[] templates(WorldGenLevel level) {
        StructureTemplate[] t = towers;
        if (t == null) {
            synchronized (HangingCityFeature.class) {
                t = towers;
                if (t == null) {
                    t = new StructureTemplate[4];
                    for (int i = 0; i < t.length; i++) {
                        try (InputStream in = HangingCityFeature.class.getResourceAsStream("/data/elysium_atlas/structure/nether/hanging_" + i + ".nbt")) {
                            t[i] = new StructureTemplate();
                            t[i].load(level.registryAccess().lookupOrThrow(Registries.BLOCK), NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap()));
                        } catch (IOException e) {
                            throw new UncheckedIOException(e);
                        }
                    }
                    towers = t;
                }
            }
        }
        return t;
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
