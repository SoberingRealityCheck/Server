package io.github.pirut.chunks3test.cubic;

import dev.elysium.teton.Elevation;
import dev.elysium.teton.Material;
import dev.elysium.teton.PlaceholderElevation;
import dev.elysium.teton.TectonicDetail;
import dev.elysium.teton.TetonTerrain;
import dev.elysium.teton.TileElevation;
import dev.elysium.teton.Zones;
import io.github.pirut.chunks3.Cubic;
import io.github.pirut.chunks3.far.Far;
import io.github.pirut.chunks3.gen.CubeGenerator;
import io.github.pirut.chunks3.gen.FarColumn;
import io.github.pirut.chunks3.gen.FarSurfacePacket;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.IdMap;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import io.github.pirut.chunks3.mc.Mc;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * Chunks3's view of {@link TetonTerrain}: cubes, ground heights and far-terrain columns.
 * Called from many worker threads at once. The far voxel rules follow Chunks3's SurfaceGenerator.
 */
public final class TetonGenerator implements CubeGenerator {
    private static final int DRY = Integer.MIN_VALUE;
    /** Solid ground kept under the lowest surface in the finer far columns. */
    private static final int FINE_DEPTH = 32;
    /** Far levels up to this one (4-block voxels) take their cover from the core. */
    private static final int EXACT_COVER_LEVELS = 2;

    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private static final BlockState STONE = Blocks.STONE.defaultBlockState();
    private static final BlockState WATER = Blocks.WATER.defaultBlockState();
    private static final BlockState LOG = Blocks.SPRUCE_LOG.defaultBlockState();
    private static final BlockState LEAF = Blocks.SPRUCE_LEAVES.defaultBlockState()
            .setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true);
    /** Height a forest adds to ground seen from too far to hold single trees. */
    private static final int CANOPY = 12;
    /** Indexed by {@link Material#ordinal}. */
    private static final BlockState[] STATES = new BlockState[Material.values().length];
    static {
        for (Material material : Material.values()) {
            STATES[material.ordinal()] = switch (material) {
                case AIR -> AIR;
                case ROCK -> STONE;
                case SNOW -> Blocks.SNOW_BLOCK.defaultBlockState();
                case GRASS -> Blocks.GRASS_BLOCK.defaultBlockState();
                case DIRT -> Blocks.DIRT.defaultBlockState();
                case WATER -> WATER;
                case LOG -> Blocks.SPRUCE_LOG.defaultBlockState();
                case LEAVES -> LEAF;
            };
        }
    }

    private final TetonTerrain terrain;
    /** Indexed by {@link Zones.Zone#ordinal}. */
    private final List<Holder<Biome>> biomes = new ArrayList<>();
    private final Zones zones;
    private final IdMap<Holder<Biome>> biomeIds;
    private final String fingerprint;
    private final ThreadLocal<byte[]> cubeBuffer = ThreadLocal.withInitial(() -> new byte[4096]);

    TetonGenerator(long seed, Registry<Biome> biomes) {
        for (Zones.Zone zone : Zones.Zone.values()) {
            this.biomes.add(biomes.getOrThrow(ResourceKey.create(Registries.BIOME,
                    Identifier.fromNamespaceAndPath("chunks3test", "teton_" + zone.name().toLowerCase(java.util.Locale.ROOT)))));
        }
        this.biomeIds = biomes.asHolderIdMap();
        Source source = source();
        Path tiles = source.directory();
        Elevation elevation = source.elevation();
        if (tiles == null) {
            Cubic.LOGGER.warn("Teton: no tile directory (-Dteton.tiles or config/teton_tiles); using PLACEHOLDER terrain");
            this.fingerprint = "placeholder|" + seed;
        } else {
            Cubic.LOGGER.info("Teton: terrain tiles from {}, far ring {}", tiles,
                    source().elevation() instanceof dev.elysium.teton.NestedElevation ? "loaded" : "not found");
            this.fingerprint = tiles.toAbsolutePath() + "|" + newest(tiles) + "|" + seed;
        }
        this.zones = new Zones(elevation, seed);
        this.terrain = new TetonTerrain(elevation, new TectonicDetail(seed), seed);
    }

    /** The elevation in use: its directory is null for the placeholder. */
    private record Source(Path directory, Elevation elevation) {}

    private static Source source;

    /** Loaded once, so arrival points and every level read the same tiles. */
    private static synchronized Source source() {
        if (source != null) return source;
        Path directory = tileDirectory();
        if (directory == null) return source = new Source(null, new PlaceholderElevation());
        // A tile directory that is there but broken fails loudly rather than falling back.
        try {
            TileElevation near = new TileElevation(directory);
            // The coarse surrounding raster is either inside the tile directory or next to it.
            Path far = directory.resolve("far");
            if (!Files.isDirectory(far)) far = directory.toAbsolutePath().resolveSibling("far");
            return source = new Source(directory, Files.isDirectory(far)
                    ? new dev.elysium.teton.NestedElevation(near, new TileElevation(far)) : near);
        } catch (IOException failure) {
            throw new UncheckedIOException("Teton: could not load tiles from " + directory, failure);
        }
    }

    private static Path tileDirectory() {
        String set = System.getProperty("teton.tiles");
        if (set != null) {
            Path path = Path.of(set);
            if (!Files.isDirectory(path)) throw new IllegalStateException("-Dteton.tiles is not a directory: " + path);
            return path;
        }
        Path path = FabricLoader.getInstance().getConfigDir().resolve("teton_tiles");
        return Files.isDirectory(path) ? path : null;
    }

    /** Newest change under the tile directory, so far columns kept on disk are dropped when tiles change. */
    private static long newest(Path directory) {
        try (Stream<Path> files = Files.walk(directory)) {
            return files.mapToLong(path -> path.toFile().lastModified()).max().orElse(0);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    // UTM zone 12N metres, used only if the tiles cover them.
    private static final double VIEW_EAST = 526_488, VIEW_NORTH = 4_840_105;     // about Schwabacher Landing
    private static final double SUMMIT_EAST = 515_909, SUMMIT_NORTH = 4_843_139; // the Grand Teton

    private static Elevation fine(Elevation elevation) {
        return elevation instanceof dev.elysium.teton.NestedElevation nested ? nested.near() : elevation;
    }

    /**
     * Where players land, as block x,z: -Dteton.arrival=x,z, else the valley viewpoint (the middle of the
     * raster if the tiles do not cover it).
     */
    static int[] arrivalPoint() {
        int[] set = point("teton.arrival");
        if (set != null) return set;
        if (!(fine(source().elevation()) instanceof TileElevation tiles)) {
            return new int[]{PlaceholderElevation.VIEW_X, PlaceholderElevation.VIEW_Z};
        }
        int[] view = inside(tiles, VIEW_EAST, VIEW_NORTH);
        return view != null ? view : new int[]{(int) (tiles.widthBlocks() / 2), (int) (tiles.depthBlocks() / 2)};
    }

    /** What they face on landing, as block x,z: -Dteton.view=x,z, else the summit; null keeps their own yaw. */
    static int[] viewPoint() {
        int[] set = point("teton.view");
        if (set != null) return set;
        if (!(fine(source().elevation()) instanceof TileElevation tiles)) {
            return new int[]{PlaceholderElevation.SUMMIT_X, PlaceholderElevation.SUMMIT_Z};
        }
        return inside(tiles, SUMMIT_EAST, SUMMIT_NORTH);
    }

    private static int[] inside(TileElevation tiles, double east, double north) {
        double x = east - tiles.e0(), z = tiles.n0() - north;
        if (x < 0 || z < 0 || x >= tiles.widthBlocks() || z >= tiles.depthBlocks()) return null;
        return new int[]{(int) x, (int) z};
    }

    private static int[] point(String property) {
        String text = System.getProperty(property);
        if (text == null) return null;
        String[] parts = text.split(",");
        return new int[]{Integer.parseInt(parts[0].trim()), Integer.parseInt(parts[1].trim())};
    }

    // Cubes ------------------------------------------------------------------------------------

    @Override public String id() { return "teton-v4"; }

    @Override public LevelChunkSection generate(int cubeX, int cubeY, int cubeZ) {
        byte[] cube = cubeBuffer.get();
        terrain.fillCube(cubeX, cubeY, cubeZ, cube);
        boolean uniform = true;
        for (int i = 1; i < 4096 && uniform; i++) uniform = cube[i] == cube[0];
        if (uniform) return section(STATES[cube[0]], cubeX, cubeZ);
        LevelChunkSection section = section(AIR, cubeX, cubeZ);
        for (int i = 0; i < 4096; i++) {
            BlockState state = STATES[cube[i]];
            if (state != AIR) section.setBlockState(i & 15, i >> 8, (i >> 4) & 15, state, false);
        }
        section.recalcBlockCounts();
        return section;
    }

    /** A section of one block throughout, to be written into if wanted. */
    private LevelChunkSection section(BlockState fill, int cubeX, int cubeZ) {
        List<Holder<Biome>> cells = biomes(cubeX << 4, cubeZ << 4, 4);
        var container = Mc.biomes(biomeIds, cells.getFirst());
        for (int cell = 1; cell < 16; cell++) {
            if (cells.get(cell) == cells.getFirst()) continue;
            for (int y = 0; y < 4; y++) container.set(cell & 3, y, cell >> 2, cells.get(cell));
        }
        return new LevelChunkSection(Mc.states(fill), container);
    }

    @Override public Holder<Biome> biome(int x, int y, int z) {
        // The middle of the 4-block cell, as the cubes have it.
        return biomes.get(zones.at((x & ~3) + 2, (z & ~3) + 2).ordinal());
    }

    /** The biomes of 4x4 cells, each {@code width} blocks wide, from a north-west corner; x runs fastest. */
    private List<Holder<Biome>> biomes(int x0, int z0, int width) {
        List<Holder<Biome>> cells = new ArrayList<>(16);
        for (int cell = 0; cell < 16; cell++) {
            cells.add(biomes.get(zones.at(x0 + ((cell & 3) + 0.5) * width, z0 + ((cell >> 2) + 0.5) * width).ordinal()));
        }
        return cells;
    }

    
    // Heights ----------------------------------------------------------------------------------

    @Override public int surfaceY(int x, int z) { return terrain.surfaceY(x, z); }
    @Override public int waterY(int x, int z) { return terrain.waterY(x, z); }
    @Override public int skyTopY(int x, int z) { return Math.max(terrain.surfaceY(x, z), terrain.canopyY(x, z)); }
    /** The core's "lowest surface" is the lowest solid ground, which Chunks3 calls the lowest ground. */
    @Override public int lowestGround(int cubeX, int cubeZ) { return terrain.lowestSurface(cubeX, cubeZ); }
    public int highestSurface(int cubeX, int cubeZ) { return terrain.highestSurface(cubeX, cubeZ); }


    /** Below the lowest ground of the region: the landing search only wants spots above it. */
    @Override public int seaLevel() { return 1500; }

    /** The Grand Teton is 4,199 m. Cubes above this are never made. */
    @Override public int highestGenerated() { return Integer.getInteger("teton.highest", 4600); }

    @Override public int[] arrival() { return arrivalPoint(); }

    @Override public String describe(BlockPos feet) {
        return "Teton: x " + feet.getX() + ", z " + feet.getZ() + ", " + feet.getY() + " m above sea level";
    }

    // Far terrain ------------------------------------------------------------------------------

    
    
    @Override public void farColumn(int level, int columnX, int columnZ, FarColumn out) {
        farColumnCompact(level, columnX, columnZ, out);
        out.sections.addAll(out.packet.materialize(biomeIds));
    }

    /** The column as runs alone: ground and water have no overhangs, so runs hold all of it. */
    private void farColumnCompact(int level, int columnX, int columnZ, FarColumn out) {
        int v = 1 << level, width = 16 * v, x0 = columnX * width, z0 = columnZ * width, half = v >> 1;
        int[] ground = new int[256], water = new int[256], canopy = new int[256];
        int[] crown = new int[256], trunk = new int[256];
        java.util.Arrays.fill(crown, Integer.MIN_VALUE);
        java.util.Arrays.fill(trunk, Integer.MIN_VALUE);
        BlockState[] top = new BlockState[256], under = new BlockState[256];
        int min = Integer.MAX_VALUE, max = Integer.MIN_VALUE;
        for (int cell = 0; cell < 256; cell++) {
            int x = x0 + (cell & 15) * v, z = z0 + (cell >> 4) * v;
            // Takes the cell's north-west block and samples its centre; the footprint leaves out detail
            // smaller than a voxel, which would otherwise alias.
            ground[cell] = terrain.surfaceY(x, z, v);
            water[cell] = terrain.waterY(x + half, z + half);
            min = Math.min(min, ground[cell]);
            max = Math.max(max, Math.max(ground[cell], water[cell]));
        }
        for (int cell = 0; cell < 256; cell++) {
            if (level <= EXACT_COVER_LEVELS) {
                // The same cover as the cubes, so the seam matches.
                int x = x0 + (cell & 15) * v + half, z = z0 + (cell >> 4) * v + half;
                int h = terrain.surfaceY(x, z);
                top[cell] = solid(terrain.material(x, h, z, h));
                under[cell] = v > 2 ? STONE : solid(terrain.material(x, h - 2, z, h));
                // A tree standing in the voxel shows by its trunk's column, else a crown reaching over its middle shows.
                int tx = x, tz = z;
                for (int i = 0; i < v * v; i++) {
                    int bx = x - half + i % v, bz = z - half + i / v, trunkTop = terrain.trunkY(bx, bz);
                    if (trunkTop <= trunk[cell]) continue;
                    trunk[cell] = trunkTop;
                    tx = bx;
                    tz = bz;
                }
                canopy[cell] = terrain.canopyY(tx, tz);
                crown[cell] = terrain.crownY(tx, tz);
                if (crown[cell] == Integer.MAX_VALUE) {
                    // A dead trunk is one block wide: as thick as a voxel it stood out as a brown post.
                    canopy[cell] = trunk[cell] = Integer.MIN_VALUE;
                } else if (v > 2) {
                    // The same for the bare lower trunk: wider voxels show less of it.
                    crown[cell] = ground[cell] + (crown[cell] - ground[cell]) / 2;
                }
            } else {
                BlockState cover = coarseCover(ground, cell, v);
                top[cell] = cover;
                under[cell] = STONE;
                // Spread over the cells in proportion to density, so thin forest stays speckled.
                int x = x0 + (cell & 15) * v + half, z = z0 + (cell >> 4) * v + half;
                double density = terrain.forestDensity(x, z);
                boolean wooded = density > (((x * 0x9E3779B97F4A7C15L ^ z * 0xC2B2AE3D27D4EB4FL) * 0xBF58476D1CE4E5B9L) >>> 40)
                        / (double) (1 << 24);
                canopy[cell] = wooded ? ground[cell] + CANOPY : Integer.MIN_VALUE;
            }
        }
        for (int cell = 0; cell < 256; cell++) max = Math.max(max, canopy[cell]);
        int depth = level <= Far.EDIT_LEVELS ? Math.max(v, FINE_DEPTH) : v;
        int bottom = (min - depth) >> (level + 4), highest = max >> (level + 4);
        bottom = Math.max(bottom, highest - Far.MAX_SECTIONS + 1);
        int rows = (highest - bottom + 1) * 16, base = bottom * width;
        out.bottom = bottom;
        List<List<FarSurfacePacket.Run>> runs = new ArrayList<>(256);
        for (int cell = 0; cell < 256; cell++) {
            out.drops[cell] = drop(level <= EXACT_COVER_LEVELS ? ground[cell] : Math.max(ground[cell], canopy[cell]), water[cell], base, v);
            List<FarSurfacePacket.Run> column = new ArrayList<>(6);
            BlockState current = wooded(canopy[cell], crown[cell], trunk[cell], ground[cell], base, v,
                    voxel(ground[cell], water[cell], base, v, top[cell], under[cell]));
            for (int row = 1; row < rows; row++) {
                BlockState state = wooded(canopy[cell], crown[cell], trunk[cell], ground[cell], base + row * v, v,
                        voxel(ground[cell], water[cell], base + row * v, v, top[cell], under[cell]));
                if (state != current) {
                    column.add(new FarSurfacePacket.Run(row, current));
                    current = state;
                }
            }
            column.add(new FarSurfacePacket.Run(rows, current));
            runs.add(column);
        }
        List<Holder<Biome>> cells = biomes(x0, z0, width / 4);
        out.packet = new FarSurfacePacket(level, bottom, rows, out.drops, cells.getFirst(), cells, runs);
    }

    /**
     * Cover for coarse voxels, from the slope between neighbouring samples. The core's material() builds a
     * whole 1-block column per call, far too much for a voxel 8 or more blocks wide. The thresholds are
     * TetonTerrain's without its patchiness: keep them in step with it.
     */
    private static BlockState coarseCover(int[] ground, int cell, int v) {
        int cx = cell & 15, cz = cell >> 4;
        int west = cx > 0 ? cell - 1 : cell, east = cx < 15 ? cell + 1 : cell;
        int north = cz > 0 ? cell - 16 : cell, south = cz < 15 ? cell + 16 : cell;
        double dx = (ground[east] - ground[west]) / (double) ((east - west) * v);
        double dz = (ground[south] - ground[north]) / (double) ((south - north) / 16 * v);
        double slope = Math.sqrt(dx * dx + dz * dz);
        // Height rising southward means a north face, which holds snow lower.
        double northness = slope > 0 ? dz / slope * Math.min(1, slope) : 0;
        int h = ground[cell];
        if (h > 3200 - 130 * northness && slope < 1.15) return STATES[Material.SNOW.ordinal()];
        if (h < 3000 && slope < 0.8) return STATES[Material.GRASS.ordinal()];
        return STONE;
    }

    /** A voxel with its tree: leaves from the crown's lowest up to the canopy's top, the trunk's log under them. */
    private static BlockState wooded(int canopy, int crown, int trunk, int ground, int y0, int v, BlockState bare) {
        // Coarse voxels have no crown height: there the forest takes over the ground's own voxel, or it would not show.
        boolean open = bare == AIR || crown == Integer.MIN_VALUE;
        if (open && canopy > ground && y0 <= canopy && y0 + v > Math.max(ground, crown)) return LEAF;
        return bare == AIR && trunk > ground && y0 <= trunk ? LOG : bare;
    }

    private static BlockState solid(Material material) {
        return material == Material.AIR || material == Material.WATER ? STONE : STATES[material.ordinal()];
    }

    /** The block a voxel of {@code v} blocks starting at y0 stands for. */
    private static BlockState voxel(int h, int water, int y0, int v, BlockState top, BlockState under) {
        int ceiling = Integer.MAX_VALUE;
        if (water != DRY && water > h) {
            ceiling = Math.floorDiv(water, v) * v;
            if (y0 >= ceiling) return y0 == ceiling ? WATER : AIR;
        }
        if (h < y0) return ceiling == Integer.MAX_VALUE ? AIR : WATER;
        if (h < y0 + v || y0 + v == ceiling) return top;
        return h < y0 + 2 * v || y0 + 2 * v == ceiling ? under : STONE;
    }

    /** How far a voxel stack is lowered so its top lands on the real surface, in 1/DROP_UNIT blocks. */
    private static short drop(int h, int water, int base, int v) {
        double surface = (water != DRY && water > h ? water + Far.WATER_SURFACE : h + 1) - base;
        int row = (int) Math.ceil(surface / v) - 1;
        double drop = (row + 1) * (double) v - surface;
        return (short) Math.clamp(Math.round(drop * Far.DROP_UNIT), 0, v * Far.DROP_UNIT - 1);
    }
}
