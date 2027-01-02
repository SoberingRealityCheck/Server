package dev.elysium.earth.gen;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.elysium.atlas.EndFall;
import dev.elysium.atlas.CreekFlow;
import dev.elysium.atlas.GroundRules;
import dev.elysium.atlas.flora.Ground;
import dev.elysium.atlas.flora.NicheSelectorFeature;
import dev.elysium.atlas.gate.Gates;
import dev.elysium.atlas.nether.NetherMap;
import dev.elysium.atlas.nether.PortalMemory;
import dev.elysium.atlas.site.Sites;
import dev.elysium.earth.WorldFrame;
import dev.elysium.earth.gen.Regions.Pick;
import dev.elysium.earth.town.Decay;
import dev.elysium.earth.town.Flora;
import dev.elysium.earth.town.Towns;
import dev.elysium.teton.TectonicDetail;
import io.github.pirut.chunks3.Edition;
import io.github.pirut.chunks3.gen.FarColumn;
import io.github.pirut.chunks3.gen.CubeGenerator;
import io.github.pirut.chunks3.gen.SurfaceGenerator;
import io.github.pirut.chunks3.portal.CubicPortals;
import it.unimi.dsi.fastutil.HashCommon;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HugeMushroomBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.structure.BuiltinStructureSets;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.placement.PlacementModifier;
import net.minecraft.world.level.levelgen.placement.RepeatingPlacement;
import net.minecraft.world.phys.Vec3;

/**
 * The Earth at one block to the metre, wherever elevation tiles reach. {@link Land} gives the ground and the water,
 * {@link Regions} the ecoregion and with it biomes, soil and plants, {@link GroundRules} and any {@link AreaRule} what
 * slopes, heights and shores are made of. Chunks3's SurfaceGenerator builds caves, ores, structures and the far view.
 */
public final class EarthGenerator extends SurfaceGenerator implements Ground {
    private static final List<AreaRule> RULES = new CopyOnWriteArrayList<>(List.of(LayeredRock.load("jemez"), LavaFlows.load("taos_gorge"), BareLava.load("mauna_loa"), GraniteDomes.load("llano_domes"), LakeShores.load("great_lakes_shores")));

    /** Adds rules for one area. Call before a level loads; rules added first are asked first. */
    public static void addRule(AreaRule rule) { RULES.add(rule); }

    /**
     * The generator for a level. Tiles are kept in -Delysium.earth.tiles or config/earth_tiles. If config/earth_tiles.json
     * names a tile service, {"url": ..., "token": ...}, what the folder lacks is fetched from there as players get to it.
     */
    public static CubeGenerator create(ServerLevel level, Path folder) {
        String set = System.getProperty("elysium.earth.tiles");
        Path config = FabricLoader.getInstance().getConfigDir(), tiles = set != null ? Path.of(set) : config.resolve("earth_tiles");
        Path service = config.resolve("earth_tiles.json");
        if (Files.exists(service)) try {
            JsonObject at = JsonParser.parseString(Files.readString(service)).getAsJsonObject();
            return create(level, folder, new HttpTiles(tiles, at.get("url").getAsString(), at.get("token").getAsString(), set == null));
        } catch (IOException | RuntimeException broken) {
            throw new IllegalStateException("cannot use " + service.toAbsolutePath(), broken);
        }
        if (!Files.isDirectory(tiles)) throw new IllegalStateException("no elevation tiles in " + tiles.toAbsolutePath() + " and no " + service.getFileName());
        return create(level, folder, new TileSource.Folder(tiles));
    }

    /** Whether this game has elevation tiles or a service to fetch them from. Without either, no world can be opened here. */
    public static boolean mapped() {
        String set = System.getProperty("elysium.earth.tiles");
        Path config = FabricLoader.getInstance().getConfigDir();
        return Files.exists(config.resolve("earth_tiles.json")) || Files.isDirectory(set != null ? Path.of(set) : config.resolve("earth_tiles"));
    }

    public static CubeGenerator create(ServerLevel level, Path folder, TileSource tiles) {
        EarthGenerator made = new EarthGenerator(level.getSeed(), level.registryAccess().lookupOrThrow(Registries.BIOME), tiles,
                level.holderLookup(Registries.BLOCK), SeaLevel.of(folder));
        Ground.LEVELS.put(level, made);
        Path nether = DimensionType.getStorageFolder(Level.NETHER, level.getServer().getWorldPath(LevelResource.ROOT)).resolve("explored");
        try { made.nether.remember(nether, Edition.of(level.getServer(), made)); }
        catch (IOException failure) { throw new IllegalStateException("cannot read " + nether, failure); }
        NetherMap.use(made.nether);
        CubicPortals.remember(PortalMemory::origin);
        Sites.use(made.sites);
        Gates.use(made.gates);
        EndFall.use(made.new Below());
        CreekFlow.earth(level.dimension(), made::flow);
        return made;
    }

    private final Land land;
    private final String edition;
    private final Current current;
    private final CoverTiles covers;
    private final Regions regions;
    private final Seas seas;
    private final TectonicDetail crags;
    private final Noise noise;
    private final Tors tors;
    private final SoilProvinces provinces = new SoilProvinces();
    private final EarthSites sites;
    private final OldRoads roads;
    private final EarthNether nether = new EarthNether();
    private final EarthGates gates;
    private final EarthCourts courts;
    private final EarthTether tether;
    private final EarthWorkshops workshops;
    private final EarthDigs digs;
    private final EarthCastles castles;
    private final EarthCapitals capitals;
    private final EarthMasts masts;
    private final EarthPower power;
    private final EarthDams dams;
    private final EarthCrossings crossings;
    private final EarthDishes dishes;
    private final EarthCauseways causeways;
    private final Haunts haunts;
    private final DeepCities deepCities;
    private final Towns towns;
    private final TownLand townLand;
    private final ThreadLocal<Land.Sample> samples = ThreadLocal.withInitial(Land.Sample::new);

    private EarthGenerator(long seed, Registry<Biome> biomes, TileSource tiles, HolderGetter<Block> blocks, int sea) {
        super(seed, biomes, RandomSource.create(seed));
        edition = tiles.edition();
        land = new Land(tiles, sea, seed, this::dryness);
        current = new Current(land);
        covers = new CoverTiles(tiles, seed);
        regions = new Regions(biomes, seed);
        crags = new TectonicDetail(seed);
        noise = new Noise(seed);
        seas = new Seas(biomes, noise);
        sites = new EarthSites(land, blocks, seed);
        add(sites);
        roads = new OldRoads(noise);
        deepCities = new DeepCities(noise, STRUCTURES.get("ancient_cities_from").getAsDouble());
        townLand = new TownLand();
        towns = new Towns(tiles, townLand, seed);
        towns.known(this::knownBeforeDigs);
        add(towns);
        tors = new Tors(noise, new TorPlace());
        add(new DeepMinds(deepCities, noise, this::surfaceY));
        gates = new EarthGates(land, noise, roads, nether, () -> towns, () -> tether(), (x, z) -> corner(Math.floorDiv(x + PLACE / 2, PLACE), Math.floorDiv(z + PLACE / 2, PLACE)).decay, sites.spots(), arrival(), seed);
        add(gates);
        tether = new EarthTether(land, noise, (x, z) -> corner(Math.floorDiv(x + PLACE / 2, PLACE), Math.floorDiv(z + PLACE / 2, PLACE)).decay, sites, (x, z, reach) -> older("tether", x, z, reach), seed);
        courts = new EarthCourts(land, noise, (x, z) -> corner(Math.floorDiv(x + PLACE / 2, PLACE), Math.floorDiv(z + PLACE / 2, PLACE)).decay,
                this::free, this::knownBeforeDigs, seed);
        add(courts);
        workshops = new EarthWorkshops(land, noise, roads, (x, z) -> corner(Math.floorDiv(x + PLACE / 2, PLACE), Math.floorDiv(z + PLACE / 2, PLACE)).decay,
                (x, z, reach) -> clearOfAll(x, z, reach) && !castles().seated(x, z, reach), seed);
        add(workshops);
        digs = new EarthDigs(land, noise, (x, z) -> corner(Math.floorDiv(x + PLACE / 2, PLACE), Math.floorDiv(z + PLACE / 2, PLACE)).decay,
                (x, z, reach) -> clearOfAll(x, z, reach) && workshops.about(x - reach - 60, z - reach - 60, x + reach + 60, z + reach + 60).isEmpty() && !castles().within(x, z, reach) && !capitals().within(x, z, reach) && !masts().within(x, z, reach + 20),
                (x, z, reach) -> castles().seated(x, z, reach), this::knownBeforeDigs, seed);
        add(digs);
        castles = new EarthCastles(land, noise, (x, z) -> corner(Math.floorDiv(x + PLACE / 2, PLACE), Math.floorDiv(z + PLACE / 2, PLACE)).decay, this::clearOfAll,
                (x, z, reach) -> clearOfAll(x, z, reach) && workshops.about(x - reach - 100, z - reach - 100, x + reach + 100, z + reach + 100).isEmpty(),
                (x, z) -> gates.nearness(x, z, EarthCastles.SHADOW), this::older, seed);
        add(castles);
        add(tether);
        capitals = new EarthCapitals(land, noise, (x, z) -> corner(Math.floorDiv(x + PLACE / 2, PLACE), Math.floorDiv(z + PLACE / 2, PLACE)).decay, castles::strength,
                (x, z, reach) -> clearOfAll(x, z, reach) && !castles.seated(x, z, EarthCapitals.off()) && workshops.about(x - reach - 100, z - reach - 100, x + reach + 100, z + reach + 100).isEmpty(), this::older, this::wild, seed);
        add(capitals);
        masts = new EarthMasts(land, noise, (x, z) -> corner(Math.floorDiv(x + PLACE / 2, PLACE), Math.floorDiv(z + PLACE / 2, PLACE)).decay,
                (x, z, reach) -> clearOfAll(x, z, 40) && !capitals.within(x, z, 60) && (!castles.seated(x, z, reach) || castles.spots(x, z, reach).stream().allMatch(c -> Math.hypot(c.x() - x, c.z() - z) > c.wide() + OldTower.WIDE + 12))
                        && workshops.about(x - 160, z - 160, x + 160, z + 160).isEmpty(), (x, z, reach) -> older("old towers", x, z, reach), this::surfaceY, seed);
        add(masts);
        power = new EarthPower(new PowerLand("power"), noise);
        add(power);
        dams = new EarthDams(new PowerLand("dams"), noise, seed);
        add(dams);
        crossings = new EarthCrossings(new PowerLand("crossings"), noise, this::knownBeforeDigs, seed);
        add(crossings);
        dishes = new EarthDishes(new PowerLand("dishes"), noise);
        add(dishes);
        causeways = new EarthCauseways(new PowerLand("causeways"), roads, noise, land.sea);
        add(causeways);
        haunts = new Haunts(new HauntLand(), masts, crossings, noise, arrival());
    }

    /** What the haunts of old machines ask. */
    private final class HauntLand implements Haunts.World {
        private final PowerLand by = new PowerLand("machines");
        @Override public Land.Sample land(int level, double x, double z) { Land.Sample s = samples.get(); land.at(level, x, z, s); return s; }
        @Override public int surface(int x, int z) { return surfaceY(x, z); }
        @Override public int water(int x, int z) { return waterY(x, z); }
        @Override public boolean unbuilt(int x, int z) { return by.unbuilt(x, z) && !sites.within(x, z, 60); }
        @Override public boolean wild(int x, int z, int reach) { return clearOfAll(x, z, reach) && !castles.seated(x, z, reach) && !capitals.within(x, z, reach); }
        @Override public boolean older(int x, int z, int reach) { return by.older(x, z, reach); }
        @Override public double town(int x, int z) { return towns.inside(x, z); }
        @Override public boolean green(int x, int z) { return towns.open(x, z); }
    }
    /** Where old machines may live. */
    public Haunts haunts() { return haunts; }

    /** What the old world's wind and solar farms ask. They came last, so they give way to all else. */
    private final class PowerLand implements EarthPower.World {
        private final String kind;
        PowerLand(String kind) { this.kind = kind; }
        @Override public int surface(int x, int z) { return surfaceY(x, z); }
        @Override public double land(int level, double x, double z) {
            Land.Sample s = samples.get();
            land.at(level, x, z, s);
            return s.ground;
        }
        @Override public double water(int level, double x, double z) {
            Land.Sample s = samples.get();
            land.at(level, x, z, s);
            return s.water;
        }
        @Override public Decay decay(int x, int z) { return townLand.decay(x, z); }
        @Override public double dark(int x, int z) { return gates.nearness(x, z, EarthCastles.SHADOW); }
        @Override public boolean free(int x, int z) { return towns.inside(x, z) < 0.8 && !sites.within(x, z, 60) && !tether.within(x, z, 30); }
        @Override public boolean clear(int x, int z) {
            return roads.nearest(x, z, 14) == null && unbuilt(x, z);
        }
        @Override public boolean unbuilt(int x, int z) { return !gates.dug(x, z) && !courts.within(x, z, 10) && !workshops.within(x, z, 30) && !castles.within(x, z, 14) && !capitals.within(x, z, 14) && !masts.within(x, z, 14) && !tether.within(x, z, 20); }
        @Override public boolean older(int x, int z, int reach) { return EarthGenerator.this.older(kind, x, z, reach); }
        @Override public boolean bare(int x, int z, int reach) { return EarthGenerator.this.older("grown turbines", x, z, reach); }
    }

    /** The old world's wind and solar farms. */
    public EarthPower power() { return power; }
    /** The old world's great dams, and the keeps on them. */
    public EarthDams dams() { return dams; }
    /** Where old highways went over each other, and who held the bridges. */
    public EarthCrossings crossings() { return crossings; }
    /** The old world's great radio dishes. */
    public EarthDishes dishes() { return dishes; }
    /** Where the old world lifted its highways over the rising sea. */
    public EarthCauseways causeways() { return causeways; }

    /** Whether no town, highway, gate or site has a claim on the ground within so many blocks: what a sunken court asks. */
    private boolean free(int x, int z, int reach) {
        for (int k = 0; k < 9; k++) if (towns.inside(x + (k % 3 - 1) * reach, z + (k / 3 - 1) * reach) > 0.4) return false;
        return roads.nearest(x, z, reach + 40) == null && !sites.within(x, z, reach + 100) && gates.about(x - 1500, z - 1500, x + 1500, z + 1500).isEmpty() && !tether.within(x, z, reach) && !openSea(x, z);
    }

    /** Whether people had been here before there was anything to brush out of the ground: there all stays as it was. */
    private boolean knownBeforeDigs(int x, int z, int reach) { return older("digs", x, z, reach); }

    /** Whether a workshop or a castle may stand here: out of the towns, off the highways, and in no court, gate or site. */
    private boolean clearOfAll(int x, int z, int reach) {
        for (int k = 0; k < 9; k++) if (towns.inside(x + (k % 3 - 1) * reach, z + (k / 3 - 1) * reach) > 0.15) return false;
        return roads.nearest(x, z, reach + 12) == null && !sites.within(x, z, reach + 100) && !courts.within(x, z, reach + 40)
                && gates.about(x - 900, z - 900, x + 900, z + 900).isEmpty() && !tether.within(x, z, reach) && !openSea(x, z);
    }

    /** Where the workshops of the after age stand. */
    public EarthWorkshops workshops() { return workshops; }
    /** Everything to be brushed out of the ground within so many blocks: in buried houses, castles' villages and battlefields, courts and cellars. */
    public java.util.List<Buried> buried(int x, int z, int reach) {
        java.util.List<Buried> all = new java.util.ArrayList<>(digs.finds(x, z, reach));
        all.addAll(castles.finds(x, z, reach));
        all.addAll(capitals.finds(x, z, reach));
        all.addAll(courts.finds(x, z, reach));
        all.addAll(crossings.finds(x, z, reach));
        for (int bz = z - reach >> 11; bz <= z + reach >> 11; bz++) for (int bx = x - reach >> 11; bx <= x + reach >> 11; bx++) all.addAll(towns.silt(bx << 11, bz << 11));
        return all;
    }

    /** Where the buried houses lie. */
    public EarthDigs digs() { return digs; }

    /** Where the capitals of the after age's kingdoms stand. */
    public EarthCapitals capitals() { return capitals; }

    /** Where the radio towers of the old world stand. */
    public EarthMasts masts() { return masts; }

    /** Where the gates to the Nether stand. */
    public EarthGates gates() { return gates; }

    private EarthTether tether() { return tether; }
    EarthCourts courts() { return courts; }
    public EarthCastles castles() { return castles; }

    /** For the map: the castles, villages, halls and battlefields laid out so far. */
    @Override public List<Place> places(int x0, int z0, int x1, int z1) {
        return castles.known(x0, z0, x1, z1).stream().map(k -> new Place(k.kind(), new BlockPos(k.x(), k.y(), k.z()))).toList();
    }
    EarthSites sites() { return sites; }
    OldRoads roads() { return roads; }

    /** Where a fall out of the End comes down. */
    private final class Below implements EndFall.Earth {
        @Override public int[] ground(double lon, double lat) {
            if (lon > -30 || lon < -178 || lat < 6) return null;
            double[] at = WorldFrame.toBlock(lon, lat);
            return Math.abs(at[0] + 600_000) > 5_500_000 || Math.abs(at[1] + 1_000_000) > 5_100_000 ? null : ground((int) at[0], (int) at[1]);
        }
        @Override public int[] ground(int x, int z) {
            try {
                return new int[]{x, Math.max(surfaceY(x, z), waterY(x, z)), z};
            } catch (RuntimeException e) {
                if (missingData(e)) return LATER;
                throw e;
            }
        }
    }

    @Override public String id() { return "earth-v1"; }

    /** The ruined towns, for what else is built: {@link Towns#covers} says where they are. */
    public Towns towns() { return towns; }

    @Override public int buildingFloor(int x, int z) {
        int floor = towns.floor(x, z);
        return floor == Towns.NOTHING ? Integer.MIN_VALUE : floor;
    }

    /** What the towns ask about the land. Heights are of the natural ground, so that asking never comes back here. */
    private final class TownLand implements Towns.Land {
        @Override public double ground(int level, double x, double z) { return surface(level, x, z); }
        @Override public double smooth(double x, double z) { return surface(2, x, z); }
        private double surface(int level, double x, double z) {
            Land.Sample s = samples.get();
            land.at(level, x, z, s);
            // Towns were built by today's shores, so they stand where they stood, and the raised sea fills their streets.
            return Double.isNaN(s.water) || s.drowned ? s.today : s.today + 1;
        }
        @Override public int surfaceY(int x, int z) { return EarthGenerator.this.surfaceY(x, z); }
        @Override public int waterY(int x, int z) { return EarthGenerator.this.waterY(x, z); }
        @Override public boolean wet(double x, double z) {
            Land.Sample s = samples.get();
            land.at(BROAD, x, z, s);
            return !Double.isNaN(s.water) && !s.drowned;
        }
        @Override public int tide(double x, double z) {
            Land.Sample s = samples.get();
            land.at(BROAD, x, z, s);
            return Double.isNaN(s.water) ? Integer.MIN_VALUE : (int) Math.round(s.water);
        }
        @Override public boolean older(String kind, double x, double z, int reach) { return EarthGenerator.this.older(kind, (int) x, (int) z, reach); }
        @Override public double dark(double x, double z) {
            return gates.nearness(x, z, 6000);
        }
        @Override public boolean crushed(double x, double z, double top) { return tether.hits(x, z, top); }
        @Override public double shaken(double x, double z) { return tether.shaken(x, z); }
        @Override public Decay decay(double x, double z) { return corner(Math.floorDiv((int) Math.floor(x) + PLACE / 2, PLACE), Math.floorDiv((int) Math.floor(z) + PLACE / 2, PLACE)).decay; }
        @Override public BlockState soil(int level, double x, double z) {
            int i = (int) Math.floor(x), j = (int) Math.floor(z);
            double[] at = lonLat(i, j);
            Region region = regions.of(regions.belt(ecoregion(i, j, at[0], at[1]), at[0], at[1], surface(level, x, z)));
            return region.desert() ? region.bare() : null;
        }
        @Override public Flora flora(int level, double x, double z) {
            int i = (int) Math.floor(x), j = (int) Math.floor(z);
            double[] at = lonLat(i, j);
            double height = surface(level, x, z);
            Region region = regions.of(regions.belt(ecoregion(i, j, at[0], at[1]), at[0], at[1], height));
            Corner corner = corner(Math.floorDiv(i + PLACE / 2, PLACE), Math.floorDiv(j + PLACE / 2, PLACE));
            BlockState bare = region.bare(), turf = region.desert() ? bare : Blocks.GRASS_BLOCK.defaultBlockState();
            return new Flora(turf, bare.is(Blocks.GRAVEL) ? region.under() : bare, broadleaves(region.biome(at[1], corner.relief, height)));
        }
    }

    // Where a column is --------------------------------------------------------------------------

    private static final int PLACE = 64;
    /** What changes slowly, worked out at the corners of 64-block squares. */
    private record Corner(double lon, double lat, double north, int relief, Decay decay) {}
    private final ConcurrentHashMap<Long, Corner> corners = new ConcurrentHashMap<>();

    /** The biome the country has at a height, without asking what is built there. */
    private net.minecraft.world.level.biome.Biome wild(int x, int z, double height) {
        double[] at = lonLat(x, z);
        int id = regions.belt(ecoregion(x, z, at[0], at[1]), at[0], at[1], height);
        return regions.of(id).biome(at[1], corner(Math.floorDiv(x + PLACE / 2, PLACE), Math.floorDiv(z + PLACE / 2, PLACE)).relief, height).biome().value();
    }

    private Corner corner(int i, int j) {
        long key = HashCommon.mix((long) i << 32 | j & 0xFFFFFFFFL);
        Corner known = corners.get(key);
        if (known != null) return known;
        double x = i * (double) PLACE, z = j * (double) PLACE;
        double[] at = WorldFrame.toLonLat(x, z);
        // Relief over about 3 km, in the classes the biome table was made for.
        double low = Double.MAX_VALUE, high = -Double.MAX_VALUE;
        Land.Sample s = new Land.Sample();
        for (int n = 0; n < 9; n++) {
            land.at(3, x + (n % 3 - 1) * 1500, z + (n / 3 - 1) * 1500, s);
            low = Math.min(low, s.ground); high = Math.max(high, s.ground);
        }
        double relief = high - low;
        Corner made = new Corner(at[0], at[1], WorldFrame.trueNorth(x, z), relief < 155 ? 0 : relief < 775 ? 1 : 2, Decay.at(at[0], at[1]));
        if (corners.size() > 65536) corners.clear();
        corners.put(key, made);
        return made;
    }

    /** The share of ponds without water: most in deserts, few under woods. */
    private double dryness(double x, double z) {
        double[] at = WorldFrame.toLonLat(x, z);
        Region region = regions.of(regions.id(at[0], at[1]));
        return region.desert() ? 0.8 : region.treeCover < 0.2 ? 0.45 : 0.25;
    }

    /** Longitude and latitude, straight between the corners (good to centimetres). */
    private double[] lonLat(int x, int z) {
        int i = Math.floorDiv(x, PLACE), j = Math.floorDiv(z, PLACE);
        Corner a = corner(i, j), b = corner(i + 1, j), c = corner(i, j + 1);
        double u = (x - i * PLACE) / (double) PLACE, v = (z - j * PLACE) / (double) PLACE;
        return new double[]{a.lon + (b.lon - a.lon) * u + (c.lon - a.lon) * v, a.lat + (b.lat - a.lat) * u + (c.lat - a.lat) * v};
    }

    /**
     * The ecoregion of a column. One region passes into the next over a few kilometres: long tongues, then patches some
     * hundred blocks wide, then ragged edges, so that neither the map's kilometre cells nor its border lines show.
     */
    private int ecoregion(int x, int z, double lon, double lat) {
        double east = 1300 * noise.at(x, z, 2100, 1) + 1100 * noise.at(x, z, 420, 2) + 350 * noise.at(x, z, 90, 14) + 60 * (noise.hash(x, z, 3) - 0.5);
        double north = 1300 * noise.at(x, z, 2100, 4) + 1100 * noise.at(x, z, 420, 5) + 350 * noise.at(x, z, 90, 15) + 60 * (noise.hash(x, z, 6) - 0.5);
        double dLat = north / 111_000, dLon = east / (111_000 * Math.max(0.1, Math.cos(Math.toRadians(lat))));
        int id = regions.id(lon + dLon, lat + dLat);
        return id != 0 ? id : regions.id(lon, lat);
    }

    private double wander(int x, int z) { return 70 * noise.at(x, z, 420, 7) + 25 * noise.at(x, z, 60, 8); }

    // Ground -------------------------------------------------------------------------------------

    /** The tile level whose pixels are no wider than a far voxel. */
    private static int tiles(int level) { return Math.min(4, level / 2); }
    private static int scale(int voxel) { return tiles(Integer.numberOfTrailingZeros(voxel)); }
    /** A voxel one block wide: the land around a player. */
    private static final int FINE = 1;

    /**
     * Courts and workshops find their places by looking at the land in detail, squares and squares of it. So only voxels
     * read from tiles as fine as that may ask for them: the far view would otherwise fetch a detailed map to the horizon,
     * where neither would show.
     */
    private static boolean courtsShow(int voxel) { return scale(voxel) <= EarthCourts.COARSE; }
    private static boolean workshopsShow(int voxel) { return scale(voxel) <= EarthWorkshops.COARSE; }
    private static boolean mastsShow(int voxel) { return scale(voxel) <= EarthMasts.COARSE; }

    /** The map's version, which goes up whenever any of it changes; its tiles come anew at the next start. */
    @Override public String edition() { return edition; }

    @Override protected void ground(int x, int z, int[] out) { ground(0, 1, x, z, out); }
    @Override protected void farGround(int level, int x, int z, int[] out) { ground(tiles(level), 1 << level, x, z, out); }

    private void ground(int level, int voxel, int x, int z, int[] out) {
        natural(level, voxel, x, z, out);
        // Buildings stand on level ground; yards slope to it within a few blocks by themselves, as the floor is at middling height.
        if (voxel > 4 || out[1] != DRY) return;
        int floor = towns.floor(x, z);
        if (floor != Towns.NOTHING && !gates.dug(x, z) && !courts.dug(x, z)) out[0] = floor;
    }

    private void natural(int level, int voxel, int x, int z, int[] out) {
        Land.Sample s = samples.get();
        double cx = x + 0.5, cz = z + 0.5;
        land.at(level, cx, cz, s);
        boolean dug = gates.dug(x, z) || courtsShow(voxel) && courts.dug(x, z);
        if (!Double.isNaN(s.water) && !dug) {
            out[1] = (int) Math.round(s.water);
            out[0] = Math.min(out[1] - 1, (int) Math.round(s.ground));
            if (!s.drowned || voxel > 4) return;
            // Buildings keep their level ground floor under water, or stand clear of it.
            int floor = towns.floor(x, z);
            if (floor == Towns.NOTHING) return;
            out[0] = floor;
            if (floor >= out[1]) out[1] = DRY;
            return;
        }
        if (s.ground <= 0.5 && openSea(x, z)) {
            out[1] = land.sea;
            out[0] = (int) Math.round(Math.min(s.ground, -18 - 14 * noise.at(x, z, 700, 51) - 3 * noise.at(x, z, 60, 52)));
            return;
        }
        double height = s.ground, bank = s.bank, near = s.nearest;
        int answered = s.level;
        if (voxel <= 8) height += detail(answered, voxel, cx, cz, height) * Math.clamp((bank - 2) / 12, 0, 1);
        if (voxel <= 4) height = shaped(answered, voxel, x, z, height, bank);
        if (voxel <= 2) height += lumps(answered, x, z) * Math.clamp((bank - 3) / 8, 0, 1);
        if (voxel <= 2 && bank > 6) height = Math.max(height, tors.top(cx, cz));
        if (voxel <= 4) height = graded(answered, x, z, height, bank);
        height = gates.level(x, z, sites.level(x, z, height));
        if (courtsShow(voxel)) height = courts.level(x, z, height);
        if (workshopsShow(voxel)) height = digs.level(x, z, workshops.level(x, z, height));
        if (EarthCastles.shows(scale(voxel))) height = castles.level(EarthCastles.close(scale(voxel)), x, z, height);
        if (EarthCastles.shows(scale(voxel))) height = capitals.level(EarthCastles.close(scale(voxel)), x, z, height);
        if (voxel <= 8) height = tether.level(x, z, height);
        if (mastsShow(voxel)) height = masts.level(x, z, height);
        int y = (int) Math.round(height);
        // Banks stand at least as high as their water.
        if (!Double.isNaN(near) && bank < 1.6 * (1 << 2 * answered) && !dug) y = Math.max(y, (int) Math.round(near));
        out[0] = y;
        out[1] = DRY;
    }

    /**
     * Whether a column without water in the tiles is sea all the same: some seas are missing there, and come as dry land at
     * height 0. Land below the sea has an ecoregion near it; open sea has none for a kilometre and a half around.
     */
    private boolean openSea(int x, int z) {
        double[] at = lonLat(x, z);
        double dLat = 1500 / 111_000.0, dLon = dLat / Math.max(0.1, Math.cos(Math.toRadians(at[1])));
        for (int n = 0; n < 9; n++) if (regions.id(at[0] + (n % 3 - 1) * dLon, at[1] + (n / 3 - 1) * dLat) != 0) return false;
        return true;
    }

    /** The ground where an old highway crosses it: level from side to side, evenly up and down along the way. */
    private double graded(int level, int x, int z, double height, double bank) {
        OldRoads.Place p = bank < 2 ? null : roads.place(x, z);
        if (p == null || towns.covers(x, z)) return height;
        double hold = p.hold() * Math.clamp((bank - 2) / 4, 0, 1) * (1 - roads.slid(p, slopeAt(level, p)));
        if (hold == 0) return height;
        double even = 0;
        for (int n = -2; n <= 2; n++) even += land.surface(level, p.x() + 9 * n * p.dx(), p.z() + 9 * n * p.dz()) * (3 - Math.abs(n)) / 9;
        return height + hold * (even - height);
    }

    /** Degrees of the slope a road crosses. */
    private double slopeAt(int level, OldRoads.Place p) { return Math.toDegrees(Math.atan(tangent(level, p.x(), p.z(), 14))); }

    /**
     * Low lumps on hillsides. Smooth ground crosses each whole metre along one long line, which in blocks reads as a farm
     * terrace; half a metre of unevenness breaks the line into ragged patches. None on flats, nor on cliffs, which have crags.
     */
    private double lumps(int level, int x, int z) {
        double slope = tangent(level, x + 0.5, z + 0.5, 4);
        double much = Math.clamp((slope - 0.03) / 0.08, 0, 1) * Math.clamp((1.1 - slope) / 0.4, 0, 1);
        if (much == 0) return 0;
        // Areas that shape their own ground have lumps of their own.
        double[] at = lonLat(x, z);
        for (AreaRule rule : RULES) if (rule.shapes() && rule.covers(at[0], at[1], 0)) return 0;
        // Steeper ground needs more of it to move a step by the same few blocks.
        return much * ((1 + 1.2 * slope) * (0.7 * noise.at(x, z, 9, 54) + 0.5 * noise.at(x, z, 3.5, 55)) + 1.6 * slope * noise.at(x, z, 21, 56));
    }

    /** What the first area rule with a say makes of a height; the water's edge is left alone. */
    private double shaped(int level, int voxel, int x, int z, double height, double bank) {
        if (bank < 8) return height;
        double[] at = null;
        for (AreaRule rule : RULES) {
            if (!rule.shapes()) continue;
            if (at == null) at = lonLat(x, z);
            if (rule.covers(at[0], at[1], 0)) return rule.height(at[0], at[1], x + 0.5, z + 0.5, height, tangent(level, x + 0.5, z + 0.5, 4), voxel, seed);
        }
        return height;
    }

    /** Crags and joints finer than the survey: all of it where the source is coarse, a little where it is lidar. */
    private double detail(int level, int voxel, double x, double z, double height) {
        double slope = tangent(level, x, z, 6);
        if (slope < 0.15) return 0;
        double metres = land.detail(level, x, z);
        double share = 0.3 + 0.7 * Math.clamp((metres - 1) / 9, 0, 1);
        return share * crags.offset(x, z, slope, 1900 + 1100 * Math.clamp((slope - 0.5) / 0.6, 0, 1), voxel);
    }

    /** Rise per block over 2 x {@code reach} blocks. */
    private double tangent(int level, double x, double z, double reach) {
        double[] g = gradient(level, x, z, reach);
        return Math.hypot(g[0], g[1]);
    }

    private double[] gradient(int level, double x, double z, double reach) {
        reach = Math.max(reach, 1 << 2 * level);
        double east = land.surface(level, x + reach, z), west = land.surface(level, x - reach, z);
        double south = land.surface(level, x, z + reach), north = land.surface(level, x, z - reach);
        return new double[]{(east - west) / (2 * reach), (south - north) / (2 * reach)};
    }

    /** The unit vector downstream, or null where the water stands still. */
    private Vec3 flow(int x, int z) {
        short heading = current.at(x, z);
        double turn = heading / 32767.0 * Math.PI;
        return heading == Current.STILL ? null : new Vec3(Math.cos(turn), 0, Math.sin(turn));
    }

    @Override public void columnSent(ServerPlayer player, int cubeX, int cubeZ) { CreekFlow.send(player, cubeX, cubeZ, this::flow); }

    // Cover --------------------------------------------------------------------------------------

    @Override protected Surface surface(int x, int z, int ground, int water, int slope) { return cover(0, 1, x, z, ground, water); }
    @Override protected Surface farSurface(int level, int x, int z, int ground, int water, int slope) {
        return cover(tiles(level), 1 << level, x, z, ground, water);
    }

    private boolean drowned(int level, int x, int z) {
        Land.Sample s = samples.get();
        land.at(level, x + 0.5, z + 0.5, s);
        return s.drowned;
    }

    private Surface cover(int level, int voxel, int x, int z, int ground, int water) {
        double[] at = lonLat(x, z);
        // Belts follow the height, wandering by some tens of metres so that no contour shows.
        double wander = wander(x, z);
        int id = regions.belt(ecoregion(x, z, at[0], at[1]), at[0], at[1], ground + wander);
        if (water != DRY) {
            // Worked out here, on a worker, so that the server and render threads find it ready.
            if (voxel == 1) current.at(x, z);
            Pick pick = water == land.sea || water < 0 && id == 0 ? seas.at(x, z, at[0], at[1]) : regions.fresh(id);
            if (voxel <= 8 && drowned(level, x, z)) {
                // Streets lie under the water as they were left, less what would not last there.
                BlockState street = towns.cover(x, z, voxel, true);
                if (street != null) return new Surface(pick.biome(), street, DIRT, 0, 0, 0, 0, 0, false);
            }
            BlockState bed = water - ground < 3 ? GRAVEL : noise.even(x, z, 30, 50) < 0.5 ? SAND : water - ground > 12 ? MUD : GRAVEL;
            return new Surface(pick.biome(), bed, water - ground > 12 ? DIRT : GRAVEL, 0, 0, 0, 0, 0, false);
        }
        if (regions.ice(id)) return new Surface(regions.ice.biome(), SNOW_BLOCK, SNOW_BLOCK, 0, 0, 0, 0, 0, false);
        Region region = regions.of(id);
        Corner corner = corner(Math.floorDiv(x + PLACE / 2, PLACE), Math.floorDiv(z + PLACE / 2, PLACE));
        Pick pick = region.biome(at[1], corner.relief, ground + wander);

        Land.Sample s = samples.get();
        land.at(level, x + 0.5, z + 0.5, s);
        double bank = s.bank, nearest = s.nearest, above = Double.isNaN(nearest) ? 1000 : ground - nearest;
        double[] g = gradient(level, x + 0.5, z + 0.5, Math.max(4, voxel));
        double steep = Math.toDegrees(Math.atan(Math.hypot(g[0], g[1])));
        // Downhill from true north: the frame's north is off by up to 17 degrees.
        double facing = Math.toDegrees(Math.atan2(-g[0], g[1])) - corner.north;

        BlockState top = null, under = null;
        double trees = 1;
        SoilProvinces.Province province = provinces.at(id, at[0], at[1], x, z, noise);
        BlockState bare = province != null && province.top() != null ? province.top() : region.bare();
        boolean ruled = false;
        // Beds that run only after rain: sand and gravel in dry country, wet stones and leaves under trees.
        if (s.wash && steep < 35) {
            double mix = noise.even(x, z, 11, 19);
            boolean dry = region.desert() || region.treeCover < 0.2;
            // Desert sand is tan: white sand alone would draw a chalk line through red country,
            // and any sand does on grey fans, whose washes are gravel.
            boolean grey = bare.is(BlockTags.TERRACOTTA) || BuiltInRegistries.BLOCK.getKey(bare.getBlock()).getNamespace().equals("elysium_flora");
            BlockState[] wash = province == null ? null : province.wash();
            top = wash != null ? wash[(int) (mix * 0.999 * wash.length)] : dry ? mix < 0.42 ? grey ? bare : Blocks.PACKED_MUD.defaultBlockState() : mix < 0.66 && !grey ? SAND : mix < 0.88 ? GRAVEL : Blocks.COARSE_DIRT.defaultBlockState()
                    : mix < 0.5 ? GRAVEL : mix < 0.75 ? Blocks.COARSE_DIRT.defaultBlockState() : Blocks.MUD.defaultBlockState();
            under = GRAVEL;
            trees = 0;
            ruled = true;
        } else if (!Double.isNaN(s.bed) && !region.rules.hasPlaya() && steep < 20) {
            // A pond without its water: broad stretches of one earth, pale in open country, with turf creeping in from the shore.
            double patch = noise.even(x, z, 60, 57);
            boolean open = region.desert() || region.treeCover < 0.2;
            if (region.desert() || patch < 0.45 + 0.5 * Math.min(1, s.bed))
                top = open ? patch < 0.12 ? Blocks.PACKED_MUD.defaultBlockState() : Regions.block("elysium_flora:desert_earth") : patch < 0.6 ? Blocks.MUD.defaultBlockState() : Blocks.COARSE_DIRT.defaultBlockState();
            trees = 0;
            ruled = true;
        } else if (!RULES.isEmpty()) {
            Site site = new Site(x, z, at[0], at[1], id, ground, steep, facing, bank, above, voxel, seed);
            for (AreaRule rule : RULES) {
                if (!rule.covers(at[0], at[1], id)) continue;
                AreaRule.Cover cover = rule.at(site);
                if (cover == null) continue;
                top = cover.top(); under = cover.under(); trees = cover.trees();
                ruled = true;
                break;
            }
        }
        Tors.Kind granite = tors.kind(id);
        if (granite != null && !ruled && voxel <= 2 && tors.top(x + 0.5, z + 0.5) > ground - 1) {
            top = under = tors.block(granite, x, ground, z);
            trees = 0; ruled = true;
        }
        if (!ruled && region.rules.hasBadlands()) {
            String soft = badlands(region.rules, level, voxel, x, ground, z);
            if (soft != null) { top = under = Regions.block(soft); trees = 0; ruled = true; }
        }
        if (!ruled) {
            GroundRules.Ground rule = region.rules.at(x, z, at[1], ground, judged(region, level, x, z, steep), facing, bank, above, !Double.isNaN(s.bed) || playa(region, level, x, z));
            if (granite != null && voxel <= 16 && outcrop(granite, level, x, z, ground)) {
                rule = new GroundRules.Ground(null, null, 0.05, 0.1, GroundRules.Kind.ROCK);
            }
            trees = rule.trees();
            // Where the map shows woods, soil holds them, with some of the rock still showing through.
            if ((rule.top() != null || rule.kind() == GroundRules.Kind.ROCK || trees < 1) && steep < 46 && covers.trees(level, x, z) > 0.35 + 0.9 * noise.even(x, z, 9, 13)) trees = Math.max(1, trees);
            else if (rule.kind() == GroundRules.Kind.ROCK) top = under = granite != null && rule.top() == null ? tors.block(granite, x, ground, z) : rock(region, province, x, ground, z);
            else {
                BlockState[] scree = province == null || rule.kind() != GroundRules.Kind.SCREE ? null : province.scree();
                if (scree != null && rule.top() != null) top = scree[voxel > 2 ? 0 : (int) (noise.hash(x, z, 76) * scree.length)];
                else if (rule.top() != null) top = Regions.block(rule.top());
                if (rule.under() != null) under = rule.kind() == GroundRules.Kind.SNOW ? SNOW_BLOCK : rock(region, province, x, ground - 2, z);
            }
        }
        // What satellites see where no rule had a say: glaciers and lasting snow, and ground too bare for soil.
        if (top == null) switch (covers.kind(level, x, z)) {
            case CoverTiles.SNOW -> { if (steep < 50) { top = under = SNOW_BLOCK; trees = 0; } }
            case CoverTiles.BARE -> {
                double mix = noise.even(x, z, 14, 11);
                // On a desert's flats bare ground is earth; its rock comes through as the land steepens.
                double rock = region.desert() ? 0.4 * Math.clamp((steep - 12) / 16, 0, 1) : 0.4;
                if (mix < 0.75) { top = mix < rock ? rock(region, province, x, ground, z) : bare; if (!lones.containsKey(id)) trees *= 0.3; }
            }
            default -> {}
        }
        // Water's edge: gravel and sand bars where the bank is low, broken up along the shore, and narrow in the woods. Marsh and mangrove grow to the water.
        if (top == null && bank < (region.treeCover > 0.5 ? 1 : 2) + 3.5 * noise.even(x, z, 40, 18) && above < 2 && noise.even(x, z, 22, 9) < (region.treeCover > 0.5 ? 0.25 : 0.45) && !CoverTiles.soaked(covers.kind(level, x, z))) {
            // White sand belongs to dry country and the sea; bars under mountain woods are stones.
            boolean stony = region.treeCover > 0.5 && nearest > 60;
            // Ponds that come and go have no waves to wash sand clean: their rims are mud.
            if (land.pondBy(level, x + 0.5, z + 0.5, bank)) top = Blocks.MUD.defaultBlockState();
            else top = stony || noise.even(x, z, 9, 10) < 0.5 ? GRAVEL : SAND;
            trees = 0;
        }
        // Deserts are not bare all over: turf holds where satellites see grassland, thinly under shrubs, and in the washes' woods.
        if (top == null && region.desert()) {
            double turf = switch (covers.kind(level, x, z)) { case CoverTiles.GRASS -> 0.55; case CoverTiles.SHRUBS -> 0.16; default -> 0.05; };
            double woods = covers.trees(level, x, z);
            if (woods > 0) turf = Math.max(turf, 0.8 * woods);
            if (province != null) turf *= province.turf();
            if (noise.even(x, z, 34, 16) * 0.7 + noise.even(x, z, 7, 17) * 0.3 < turf) top = Blocks.GRASS_BLOCK.defaultBlockState();
        }
        // Soil patches are smaller than a far voxel, where they would only speckle.
        if (top == null) {
            // Turf wears through here and there: broad stretches with hardly a patch, others with many, more where it is
            // steep or shaded and few in open grass. Deserts have their soils all over.
            double worn = 1;
            if (!region.desert() && voxel <= 2) {
                double stretch = noise.even(x, z, 170, 53);
                worn = 1.7 * stretch * stretch * (covers.kind(level, x, z) == CoverTiles.GRASS ? 0.5 : 1) * (0.7 + Math.min(1, steep / 25));
            }
            if (province != null && region.desert()) top = province.top(x, z, voxel > 2 ? null : noise);
            if (top == null) top = region.top(x, z, voxel > 2 ? null : noise, worn);
        }
        // Needle litter lies under trees, not out in the open.
        if (top.is(Blocks.PODZOL) && covers.trees(level, x, z) < 0.2 + 0.3 * noise.even(x, z, 9, 18)) top = Blocks.GRASS_BLOCK.defaultBlockState();
        if (province != null && covers.trees(level, x, z) < 0.15) trees *= province.trees();
        BlockState subsoil = province != null && province.under() != null ? province.under() : region.under();
        if (under == null) under = subsoil;
        // Highways run between towns; inside them the town lays the streets.
        boolean crushed = voxel <= 8 && tether.broken(x, z);
        OldRoads.Place way = voxel > 32 || crushed || towns.covers(x, z) ? null : roads.place(x, z);
        OldRoads.Trace road = way == null || roads.slid(way, slopeAt(level, way)) > 0.4 ? null : roads.at(way, x, z, voxel, top, corner.decay, gates.leads(x, z));
        if (road != null) {
            if (road.top() != null) { top = road.top(); under = road.under(); }
            trees *= road.trees();
        }
        BlockState town = towns.cover(x, z, voxel, false);
        // Of streets under the tether only broken stone is left.
        if (crushed) { if (town != null && noise.even(x, z, 9, 7305) < 0.45) top = noise.hash(x, z, 7306) < 0.5 ? GRAVEL : Blocks.COARSE_DIRT.defaultBlockState(); }
        else if (town != null) { top = town; if (voxel == 1 && !town.is(Blocks.GRASS_BLOCK)) under = GRAVEL; }
        if (sites.clear(x, z)) trees = 0;
        if (voxel <= 8) trees *= tether.trees(x, z);
        // Dead ground lies around a highway, not over it.
        BlockState dead = road != null && road.top() != null && !gates.dug(x, z) ? null : gates.ground(x, z, top);
        if (dead != null) { top = dead; if (voxel == 1) under = dead.is(Blocks.COARSE_DIRT) ? subsoil : Blocks.COBBLED_DEEPSLATE.defaultBlockState(); }
        trees *= gates.trees(x, z);
        BlockState court = courtsShow(voxel) ? courts.ground(x, z, top) : null;
        if (court != null) { top = court; if (voxel == 1) under = court.is(Blocks.MOSS_BLOCK) ? subsoil : court; }
        if (courtsShow(voxel)) trees *= courts.trees(x, z);
        if (workshopsShow(voxel)) trees *= workshops.trees(x, z) * digs.trees(x, z);
        BlockState yard = workshopsShow(voxel) ? workshops.ground(x, z) : null;
        if (workshopsShow(voxel) && yard == null) yard = digs.ground(x, z);
        if (EarthCastles.shows(scale(voxel))) trees *= castles.trees(EarthCastles.close(scale(voxel)), x, z) * capitals.trees(EarthCastles.close(scale(voxel)), x, z);
        if (mastsShow(voxel)) {
            trees *= masts.trees(x, z);
            if (yard == null) yard = masts.ground(x, z);
        }
        if (voxel <= 8) {
            trees *= dishes.trees(x, z);
            if (yard == null && town == null && road == null) yard = dishes.cover(voxel, x, z);
        }
        if (yard != null) top = yard;
        BlockState keep = EarthCastles.shows(scale(voxel)) ? castles.ground(EarthCastles.close(scale(voxel)), x, z) : null;
        if (keep == null && EarthCastles.shows(scale(voxel))) keep = capitals.ground(EarthCastles.close(scale(voxel)), x, z);
        if (keep != null) { top = keep; if (voxel == 1) under = keep; }
        BlockState dam = voxel <= 8 && town == null ? dams.cover(x, z) : null;
        if (dam != null) { top = under = dam; trees = 0; }
        if (voxel <= 16 && town == null && power.field(x, z)) {
            // The ground was levelled and kept bare for so long that few trees have come up.
            trees *= 0.3;
            BlockState panels = power.cover(voxel, x, z), gravel = panels == null && keep == null && road == null ? power.way(x, z) : null;
            if (panels != null) top = panels; else if (gravel != null) top = gravel;
        }
        return new Surface(pick.biome(), top, under, (int) Math.round(100 * Math.min(3, trees)), 0, 0, 0, 0, false);
    }

    /**
     * Warp stations hold the End portals ({@link EarthSites}), gates lead to the Nether ({@link EarthGates}), and buried
     * computers stand in for ancient cities ({@link DeepMinds}).
     */
    @Override protected boolean wants(Holder<StructureSet> set) { return !set.is(BuiltinStructureSets.STRONGHOLDS) && !set.is(BuiltinStructureSets.RUINED_PORTALS) && !set.is(BuiltinStructureSets.ANCIENT_CITIES); }

    /** Fewer structures on the surface than vanilla's grids give (data/structures.json), and none where a site stands. */
    @Override protected boolean keeps(Holder<StructureSet> set, boolean deep, int chunkX, int chunkZ) {
        if (deep) return true;
        String name = set.getRegisteredName();
        // Those who still live here are few (EarthCastles' villages): vanilla's and the mods' stay only where players had been.
        if (GONE.contains(name) && !older("villages", (chunkX << 4) + 8, (chunkZ << 4) + 8, 160)) return false;
        return noise.hash(chunkX, chunkZ, 70 + (name.hashCode() & 0xFFFFF)) < kept(name) && !sites.within((chunkX << 4) + 8, (chunkZ << 4) + 8, 150)
                && !courts.within((chunkX << 4) + 8, (chunkZ << 4) + 8, 40) && !workshops.within((chunkX << 4) + 8, (chunkZ << 4) + 8, 60)
                && !digs.within((chunkX << 4) + 8, (chunkZ << 4) + 8, 20)
                && !castles.within((chunkX << 4) + 8, (chunkZ << 4) + 8, 40) && !capitals.within((chunkX << 4) + 8, (chunkZ << 4) + 8, 40) && !masts.within((chunkX << 4) + 8, (chunkZ << 4) + 8, 60) && !tether.within((chunkX << 4) + 8, (chunkZ << 4) + 8, 0);
    }

    /** Only under the great cities. */
    @Override protected double deepDark(int x, int z) { return deepCities.level(x, z); }

    /** Where the deep dark lies. */
    public DeepCities deepCities() { return deepCities; }

    private static final JsonObject STRUCTURES = structures();
    private static JsonObject structures() {
        try (var in = new java.io.InputStreamReader(EarthGenerator.class.getResourceAsStream("/elysium_earth/structures.json"), java.nio.charset.StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(in).getAsJsonObject();
        } catch (IOException broken) {
            throw new java.io.UncheckedIOException(broken);
        }
    }

    /** The sets that no longer stand on land nobody had visited. */
    private static final java.util.Set<String> GONE = STRUCTURES.getAsJsonArray("gone").asList().stream().map(com.google.gson.JsonElement::getAsString).collect(java.util.stream.Collectors.toSet());

    /** The share of its places a surface structure set keeps. */
    public static double kept(String set) {
        var share = STRUCTURES.getAsJsonObject("keep").get(set);
        return (share != null ? share : STRUCTURES.get("surface")).getAsDouble();
    }

    private @org.jspecify.annotations.Nullable String badlands(GroundRules rules, int level, int voxel, int x, int ground, int z) {
        double close = 0;
        for (int i = 0; i < 5; i++) {
            double[] g = gradient(level, x + (i == 1 ? 32 : i == 2 ? -32 : 0) + 0.5, z + (i == 3 ? 32 : i == 4 ? -32 : 0) + 0.5, Math.max(6, voxel));
            close += Math.toDegrees(Math.atan(Math.hypot(g[0], g[1]))) / 5;
        }
        // Each side by itself: straight across a crest or saddle the two sides cancel, and a mountain top looks gentle.
        double here = land.surface(level, x + 0.5, z + 0.5);
        double across = Math.max(Math.abs(land.surface(level, x + 125.5, z + 0.5) - here), Math.abs(land.surface(level, x - 124.5, z + 0.5) - here));
        double along = Math.max(Math.abs(land.surface(level, x + 0.5, z + 125.5) - here), Math.abs(land.surface(level, x + 0.5, z - 124.5) - here));
        double broad = Math.toDegrees(Math.atan(Math.hypot(across, along) / 125));
        return rules.badlands(x, ground, z, close - broad, broad);
    }

    // Rock ---------------------------------------------------------------------------------------

    @Override protected boolean ownRock() { return true; }

    /** The voxel size of the far column this thread is making, so that its rock is looked up at that scale; 1 for real blocks. */
    private final ThreadLocal<int[]> drawn = ThreadLocal.withInitial(() -> new int[]{1});

    @Override public void farColumn(int level, int columnX, int columnZ, FarColumn out) {
        int[] voxel = drawn.get();
        voxel[0] = 1 << level;
        try { super.farColumn(level, columnX, columnZ, out); } finally { voxel[0] = 1; }
    }

    @Override protected BlockState rock(int x, int y, int z) {
        double[] at = lonLat(x, z);
        int id = ecoregion(x, z, at[0], at[1]);
        // Only asked near the surface, so the block's own height stands in for the ground's.
        if (regions.belted(id)) id = regions.belt(id, at[0], at[1], y + wander(x, z));
        for (AreaRule rule : RULES) {
            if (!rule.covers(at[0], at[1], id)) continue;
            BlockState state = rule.rock(at[0], at[1], x, y, z, seed);
            if (state != null) return state;
        }
        Tors.Kind granite = tors.kind(id);
        int voxel = drawn.get()[0];
        if (granite != null && (voxel <= 2 && tors.top(x + 0.5, z + 0.5) > y - 1 || voxel <= 16 && outcrop(granite, scale(voxel), x, z, y))) return tors.block(granite, x, y, z);
        return rock(regions.of(id), provinces.at(id, at[0], at[1], x, z, noise), x, y, z);
    }

    /**
     * Whether real ground is a pile of granite boulders: rough at the scale of a boulder, over a wider patch than one.
     * Lidar holds their shapes; coarser surveys smooth them away, and there {@link Tors} makes its own.
     */
    private boolean outcrop(Tors.Kind kind, int level, int x, int z, int ground) {
        double height = Math.clamp((ground - kind.above()) / 100, 0, 1);
        if (height == 0) return false;
        double rough = 0;
        for (int i = 0; i < 5; i++) {
            double reach = Math.max(9, 2 << 2 * level);
            rough += Math.toDegrees(Math.atan(tangent(level, x + 0.5 + (i == 1 ? reach : i == 2 ? -reach : 0), z + 0.5 + (i == 3 ? reach : i == 4 ? -reach : 0), 2))) / 5;
        }
        double share = height * Math.clamp((rough - kind.outcrop()[0]) / (kind.outcrop()[1] - kind.outcrop()[0]), 0, 1);
        return share > 0 && share > noise.even(x, z, 7, 89);
    }

    /** Where boulder piles may stand. */
    private final class TorPlace implements Tors.Place {
        @Override public double ground(double x, double z) { return land.surface(0, x, z); }
        @Override public double slope(double x, double z) { return tangent(0, x, z, 15); }
        @Override public double survey(double x, double z) { return land.detail(0, x, z); }
        @Override public int ecoregion(int x, int z) { double[] at = lonLat(x, z); return EarthGenerator.this.ecoregion(x, z, at[0], at[1]); }
        @Override public boolean taken(int x, int z) {
            Land.Sample s = new Land.Sample();
            land.at(0, x + 0.5, z + 0.5, s);
            return !Double.isNaN(s.water) || s.wash || !Double.isNaN(s.bed) || s.bank < 14 || towns.covers(x, z) || roads.place(x, z) != null;
        }
    }

    private BlockState rock(Region region, SoilProvinces.Province province, int x, int y, int z) {
        BlockState bed = null;
        if (province != null && province.column() != null) {
            double[] at = lonLat(x, z);
            bed = province.column().at(at[0], at[1], x, y, z, noise);
        } else if (province != null && province.strata() != null) bed = Region.bed(province.strata(), province.bed(), x, y, z, noise);
        if (bed == null) bed = region.bed(x, y, z, noise);
        if (bed != null) return bed;
        BlockState block = Regions.block(region.rules.rockAt(x, y, z));
        // Vanilla's pink granite is right for the red cliffs of low basins; up on the mountains it weathers tan.
        Tors.Kind granite = block.is(Blocks.GRANITE) ? tors.kind(region.id) : null;
        return granite != null && y + 60 * noise.at(x, z, 150, 87) > granite.above() ? tors.block(granite, x, y, z) : block;
    }

    // Trees --------------------------------------------------------------------------------------

    @Override protected boolean biomeFeatures() { return true; }
    @Override protected boolean plantsItself(Holder<PlacedFeature> feature) { return Pick.isTrees(feature); }

    /** No giant mushrooms, which come with the dark forest biomes some regions build on. */
    @Override protected boolean grows(BlockState state) { return !(state.getBlock() instanceof HugeMushroomBlock); }

    private enum Layer { DEADWOOD, SHRUBS, BOULDERS, OTHER }

    /** Fallen trunks and stumps lie in woods, thinning out past their edge; shrubs follow the ground rules and keep out of meadows,
     * where boulders are few too. */
    @Override protected boolean allows(Holder<PlacedFeature> feature, int cx, int cz) {
        boolean built = towns.built((cx << 4) + 8, (cz << 4) + 8);
        Layer layer = layers.computeIfAbsent(feature, f -> {
            String path = f.unwrapKey().map(k -> k.identifier().getPath()).orElse("");
            return path.contains("windfall") || path.contains("fallen") || path.contains("stump") ? Layer.DEADWOOD
                    : path.contains("/shrubs") ? Layer.SHRUBS : path.contains("boulders") ? Layer.BOULDERS : Layer.OTHER;
        });
        // Grass and flowers grow in towns as they do around them; what is bulky stays out of most yards.
        if (built && layer != Layer.OTHER && Math.floorMod(mix(cx, 0x544FL, cz), 100) < 70) return false;
        if (layer == Layer.OTHER) return true;
        int x = (cx << 4) + 8, z = (cz << 4) + 8;
        double woods = covers.trees(FINE, x, z);
        double chance = switch (layer) {
            case SHRUBS -> shrubs(x, z, woods);
            case BOULDERS -> boulders(x, z) * (lakeBed(x, z) ? 0.02 : meadow(x, z, woods) ? 0.08 : 1);
            default -> Double.isNaN(woods) ? 1 : 0.02 + 1.2 * woods;
        };
        long mix = mix(cx, 0x4C4F47L + layer.ordinal(), cz);
        return Math.floorMod(mix, 1000) < 1000 * chance;
    }

    /** The slope for the ground rules: gentler where satellites see plants and the region's soil holds on steep hills. */
    private double judged(Region region, int level, int x, int z, double slope) {
        int kind = covers.kind(level, x, z);
        return kind == CoverTiles.BARE || kind == CoverTiles.SNOW ? slope : region.rules.plantedSlope(slope);
    }

    /** Which share of the region's loose boulders lie on this bedrock: they are all of one rock. */
    private double boulders(int x, int z) {
        double[] at = lonLat(x, z);
        int id = regions.belt(ecoregion(x, z, at[0], at[1]), at[0], at[1], surfaceY(x, z) + wander(x, z));
        SoilProvinces.Province province = provinces.at(id, at[0], at[1], x, z, noise);
        return province == null ? 1 : province.boulders();
    }

    /** How likely a patch of shrubs is here, 0..1: what the region's rules say, and few where satellites see open grass. */
    private double shrubs(int x, int z, double woods) {
        double[] at = lonLat(x, z);
        int ground = surfaceY(x, z);
        int id = regions.belt(ecoregion(x, z, at[0], at[1]), at[0], at[1], ground + wander(x, z));
        Region region = regions.of(id);
        SoilProvinces.Province province = provinces.at(id, at[0], at[1], x, z, noise);
        Land.Sample s = samples.get();
        land.at(0, x + 0.5, z + 0.5, s);
        double bank = s.bank, above = Double.isNaN(s.nearest) ? 1000 : ground - s.nearest;
        double[] g = gradient(0, x + 0.5, z + 0.5, 4);
        double facing = Math.toDegrees(Math.atan2(-g[0], g[1])) - corner(Math.floorDiv(x + PLACE / 2, PLACE), Math.floorDiv(z + PLACE / 2, PLACE)).north;
        double chance = region.rules.at(x, z, at[1], ground, judged(region, FINE, x, z, Math.toDegrees(Math.atan(Math.hypot(g[0], g[1])))), facing, bank, above, false).shrubs() * (province == null ? 1 : province.shrubs());
        return meadow(x, z, woods) ? 0.12 * chance : chance;
    }

    /**
     * A dry lake bed: bare ground, level over half a kilometre. Desert fans look flat too, but fall a degree or more.
     * The edge wavers, so salt runs out in tongues.
     */
    private boolean playa(Region region, int level, int x, int z) {
        if (!region.rules.hasPlaya()) return false;
        // Shifted a few metres this way and that, so that salt and brush meet raggedly instead of along the map's pixels.
        int east = (int) Math.round(12 * noise.even(x, z, 5, 61) + 14 * noise.even(x, z, 17, 62) - 13);
        int south = (int) Math.round(12 * noise.even(x, z, 5, 63) + 14 * noise.even(x, z, 17, 64) - 13);
        if (covers.kind(level, x + east, z + south) != CoverTiles.BARE) return false;
        double[] g = gradient(level, x + 0.5, z + 0.5, 250);
        return Math.toDegrees(Math.atan(Math.hypot(g[0], g[1]))) < 0.15 + 0.35 * noise.even(x, z, 90, 23);
    }

    private boolean lakeBed(int x, int z) {
        double[] at = lonLat(x, z);
        return playa(regions.of(ecoregion(x, z, at[0], at[1])), FINE, x, z);
    }

    /** Open grass on gentle ground, as satellites see it. */
    private boolean meadow(int x, int z, double woods) {
        if (!(woods < 0.15) || covers.kind(FINE, x, z) != CoverTiles.GRASS) return false;
        double[] g = gradient(0, x + 0.5, z + 0.5, 8);
        return Math.hypot(g[0], g[1]) < 0.12;
    }
    private final ConcurrentHashMap<Holder<PlacedFeature>, Layer> layers = new ConcurrentHashMap<>();

    @Override protected boolean ownTrees(int cx, int cz, TreePlanter planter) {
        int x0 = cx << 4, z0 = cz << 4;
        Set<Pick> picks = new LinkedHashSet<>();
        for (int n = 0; n < 16; n++) {
            int x = x0 + (n & 3) * 4 + 1, z = z0 + (n >> 2) * 4 + 1;
            Pick pick = Pick.of(coverAt(x, z, surfaceY(x, z), waterY(x, z)).biome());
            if (pick.trees() != null) picks.add(pick);
        }
        Set<PlacedFeature> done = new LinkedHashSet<>();
        for (Pick pick : picks) {
            if (!done.add(pick.trees().value())) continue;
            RandomSource random = RandomSource.create(mix(cx, 0x5452L + pick.trees().unwrapKey().map(k -> k.identifier().hashCode()).orElse(0), cz));
            for (int n = tries(pick, random, x0 + 8, z0 + 8); n > 0; n--) {
                int x = x0 + random.nextInt(16), z = z0 + random.nextInt(16);
                if (waterY(x, z) != DRY) continue;
                Surface surface = coverAt(x, z, surfaceY(x, z), DRY);
                Holder<PlacedFeature> here = Pick.of(surface.biome()).trees();
                if (here == null || here.value() != pick.trees().value()) continue;
                // Rules thin trees here; where they thicken them, by more attempts than the usual one.
                double share = surface.trees() / 100.0 * towns.trees(x, z);
                for (; share > 0; share--) {
                    if (random.nextDouble() >= share) break;
                    if (random.nextDouble() > presence(pick, this, FINE, x, z)) continue;
                    NicheSelectorFeature.Entry entry = NicheSelectorFeature.species(config(pick), this, seed, x, z, random);
                    if (entry == null) continue;
                    planter.plant(x, z, entry.feature().value(), random.nextLong());
                    break;
                }
            }
        }
        return true;
    }

    private static NicheSelectorFeature.Config config(Pick pick) { return (NicheSelectorFeature.Config) pick.trees().value().feature().value().config(); }

    /** How often a trees layer tries per chunk column: its counts, up to where it spreads the tries out. */
    private static int attempts(PlacedFeature trees, RandomSource random) {
        int n = 1;
        for (PlacementModifier modifier : trees.placement()) {
            if (!(modifier instanceof RepeatingPlacement repeat)) break;
            int sum = 0;
            for (int i = 0; i < n; i++) sum += (int) repeat.getPositions(null, random, BlockPos.ZERO).count();
            n = sum;
        }
        return n;
    }

    /** Tries per chunk column that make a wood, for the woods of regions whose own layer is thinner than that. */
    private static final double WOOD = 6.5;

    private int tries(Pick pick, RandomSource random, int x, int z) {
        double wood = wood(pick, this, x, z);
        return wood == WOOD && usualTries(pick) >= wood ? attempts(pick.trees().value(), random) : (int) (wood + random.nextDouble());
    }

    /** The mean of {@link #tries(Pick, RandomSource, int, int)}, near enough. */
    private double tries(Pick pick, Ground ground, int x, int z) {
        double wood = wood(pick, ground, x, z);
        return wood == WOOD ? Math.max(WOOD, usualTries(pick)) : wood;
    }

    private final ConcurrentHashMap<PlacedFeature, Optional<GroundRules>> woods = new ConcurrentHashMap<>();

    /** {@link #WOOD}, the least a wood gets, or exactly what the region's rules say, which may change with the height. */
    private double wood(Pick pick, Ground ground, int x, int z) {
        GroundRules rules = woods.computeIfAbsent(pick.trees().value(), t -> pick.trees().unwrapKey().map(key -> {
            String[] path = key.identifier().getPath().split("/");
            return path.length < 2 || !path[1].matches("\\d+") ? null : regions.of(Integer.parseInt(path[1])).rules;
        })).orElse(null);
        return rules == null ? WOOD : rules.treesPerChunk(WOOD, rules.woodsVary() ? ground.elevation(x, z) : 0);
    }

    private final ConcurrentHashMap<PlacedFeature, Double> density = new ConcurrentHashMap<>();

    /** The mean number of tries per chunk column that the layer itself makes. */
    private double usualTries(Pick pick) {
        return density.computeIfAbsent(pick.trees().value(), t -> {
            RandomSource random = RandomSource.create(1);
            int sum = 0;
            for (int i = 0; i < 64; i++) sum += attempts(t, random);
            return sum / 64.0;
        });
    }

    private final ConcurrentHashMap<PlacedFeature, BlockState[]> broadleaves = new ConcurrentHashMap<>();
    private static final java.util.regex.Pattern NEEDLES = java.util.regex.Pattern.compile("spruce|pine|fir|cedar|juniper|hemlock|larch|redwood|sequoia|cypress|tamarack|yew|palm|joshua|yucca|cactus");

    /** Leaves of the broadleaved trees a biome grows, which also climb its ruins: up to twelve, in proportion to how common each is. */
    private BlockState[] broadleaves(Pick pick) {
        if (pick.trees() == null) return new BlockState[0];
        return broadleaves.computeIfAbsent(pick.trees().value(), t -> {
            java.util.LinkedHashMap<BlockState, Double> found = new java.util.LinkedHashMap<>();
            double sum = 0;
            for (NicheSelectorFeature.Entry entry : config(pick).entries()) {
                BlockState crown = crownOf(entry.feature().value());
                if (crown == null || !(crown.getBlock() instanceof LeavesBlock) || NEEDLES.matcher(BuiltInRegistries.BLOCK.getKey(crown.getBlock()).getPath()).find()) continue;
                found.merge(crown.setValue(LeavesBlock.PERSISTENT, true), (double) entry.weight(), Double::sum);
                sum += entry.weight();
            }
            java.util.List<BlockState> leaves = new java.util.ArrayList<>();
            for (var one : found.entrySet()) for (long n = Math.max(1, Math.round(12 * one.getValue() / sum)); n > 0; n--) leaves.add(one.getKey());
            return leaves.toArray(BlockState[]::new);
        });
    }

    @Override protected BlockState farCanopy(Surface surface, int x, int z, int v) {
        Pick pick = Pick.of(surface.biome());
        if (pick.trees() == null || surface.trees() <= 0) return null;
        Ground ground = v < 16 ? this : new Afar(scale(v), v);
        double tries = tries(pick, ground, x, z);
        // Crowns overlap at random: 1 - e^-(trees per column x columns a tree darkens). Trees standing 8 blocks tall show
        // their sides as well, so fewer of them look as dense as leaves lying flat on wider voxels.
        double trees = tries * surface.trees() / 100 * presence(pick, ground, v, x, z) / 256, covered = 1 - Math.exp(-trees * (v == 8 ? 34 : 80));
        RandomSource random = RandomSource.create(mix(x, v, z));
        if (random.nextDouble() >= Math.min(0.97, covered)) return null;
        NicheSelectorFeature.Entry entry = NicheSelectorFeature.species(config(pick), ground, seed, x, z, random);
        BlockState crown = entry == null ? null : crownOf(entry.feature().value());
        return crown != null && crown.getBlock() instanceof LeavesBlock ? crown : null;
    }

    /**
     * How much of a trees layer's full density stands at a spot. Where there is a map of real tree cover it decides where
     * woods and openings are, and the region's landscape only varies the density inside them.
     */
    private double presence(Pick pick, Ground ground, int voxel, int x, int z) {
        double usual = NicheSelectorFeature.presence(config(pick), ground, seed, x, z);
        double real = covers.trees(scale(voxel), x, z);
        double usualTrees = tries(pick, ground, x, z), open = Double.isNaN(real) ? usual * usualTries(pick) / usualTrees : Math.max(Math.pow(real, 0.8) * (0.6 + 0.4 * usual), scattered(pick, ground, voxel, x, z));
        // Woods have moved into the towns since the map was made: groves where nobody mows any more, open ground between
        // them, and nowhere so thick that small ruins are lost to sight. Counted in trees per chunk column, because three
        // full-grown crowns already close over one, however many the region's own woods would crowd in.
        double inside = towns.inside(x, z);
        if (inside <= 0.25) return open;
        double grove = Math.clamp(1.7 * noise.even(x, z, 55, 20) - 0.45, 0, 1), trees = 2 * Math.min(Double.isNaN(real) ? 0.2 : real, 0.4) + 3 * Math.max(0.12, townLand.decay(x, z).green()) * grove;
        // The last houses stand in woods that thin out towards the town.
        return open + (Math.min(1, trees / usualTrees) - open) * Math.min(1, 1 + Math.log(inside) / Math.log(4));
    }

    /**
     * Lone trees in open country. The cover map only counts as wooded what is at least a tenth under crowns, so it shows
     * pinon-juniper and savanna as shrubs or grass. Regions that are thinly wooded by nature keep some trees there.
     */
    private double scattered(Pick pick, Ground ground, int voxel, int x, int z) {
        int kind = covers.kind(scale(voxel), x, z);
        if (kind != CoverTiles.SHRUBS && kind != CoverTiles.GRASS && kind != CoverTiles.BARE) return 0;
        double[] at = lonLat(x, z);
        int id = regions.belt(ecoregion(x, z, at[0], at[1]), at[0], at[1], ground.elevation(x, z) + wander(x, z));
        double cover = regions.of(id).treeCover;
        if (cover > THIN) return 0;
        Lone lone = lones.getOrDefault(id, Lone.USUAL);
        double share = kind == CoverTiles.SHRUBS ? lone.shrubs : kind == CoverTiles.GRASS ? lone.grass : lone.bare;
        // Loose groups with gaps between them, about 15 blocks of ground to a crown.
        double trees = cover * share * 2 * noise.even(x, z, 45, 12) * 256 / 15;
        return Math.min(1, trees / tries(pick, ground, x, z));
    }
    private static final double THIN = 0.2;

    /** How many lone trees open country keeps, by what satellites see there: data/lone_trees.json. */
    private record Lone(double shrubs, double grass, double bare) {
        static final Lone USUAL = new Lone(0.35, 0.25, 0.1);
        static Map<Integer, Lone> load() {
            Map<Integer, Lone> all = new HashMap<>();
            for (var e : JsonParser.parseString(Regions.text("lone_trees.json")).getAsJsonObject().entrySet()) {
                if (!e.getValue().isJsonObject()) continue;
                JsonObject o = e.getValue().getAsJsonObject();
                all.put(Integer.parseInt(e.getKey()), new Lone(o.get("shrubs").getAsDouble(), o.get("grass").getAsDouble(), o.get("bare").getAsDouble()));
            }
            return all;
        }
    }
    private final Map<Integer, Lone> lones = Lone.load();

    // What the plants ask ------------------------------------------------------------------------

    /** Level 1 data for everything grown near a player: the same answer in cubes and in the nearest far voxels, at a sixteenth of the tiles. */
    private static final int BROAD = 1;
    private final Afar broad = new Afar(BROAD, FINE);

    @Override public double elevation(int x, int z) { return broad.elevation(x, z); }
    @Override public double calm(int x, int z) { return broad.calm(x, z); }
    @Override public boolean wet(int x, int z) { return broad.wet(x, z); }
    @Override public double slope(int x, int z) { return broad.slope(x, z); }
    @Override public double latitude(int x, int z) { return broad.latitude(x, z); }
    @Override public double shelter(int x, int z) { return broad.shelter(x, z); }
    @Override public double woods(int x, int z) { return covers.trees(CoverTiles.FINEST, x, z); }
    @Override public int cover(int x, int z) { return covers.kind(CoverTiles.FINEST, x, z); }
    @Override public double bank(int x, int z) { return sample(BROAD, x, z).bank; }

    /** By the map's own border, without the ragged edge the plants have, so that a stray patch is not another region. */
    @Override public int ecoregion(int x, int z) {
        double[] at = lonLat(x, z);
        int id = regions.id(at[0], at[1]);
        if (regions.ice(id)) return 0;
        if (!regions.belted(id)) return id;
        try {
            return regions.belt(id, at[0], at[1], elevation(x, z));
        } catch (RuntimeException late) {
            if (!missingData(late)) throw late;
            return 0;
        }
    }

    /**
     * The ground as the tiles of one level tell it. Woods seen from afar ask the level their own voxels are made from:
     * asking level 1 for them fetched every 4 m tile within the view, thousands of them, before a new place was drawn.
     */
    private final class Afar implements Ground {
        private final int level, voxel;
        Afar(int level, int voxel) { this.level = level; this.voxel = voxel; }

        @Override public double elevation(int x, int z) { return sample(level, x, z).ground; }
        @Override public double calm(int x, int z) { return Math.clamp(sample(level, x, z).bank / 30, 0, 1); }
        @Override public boolean wet(int x, int z) { Land.Sample s = sample(level, x, z); return s.bank < 6 && !(s.ground > s.nearest + 1.5); }
        @Override public double slope(int x, int z) { return tangent(level, x + 0.5, z + 0.5, Math.max(4, voxel)); }
        @Override public double latitude(int x, int z) { return lonLat(x, z)[1]; }
        @Override public double shelter(int x, int z) {
            double here = land.surface(level, x, z);
            double around = (land.surface(level, x + 40, z) + land.surface(level, x - 40, z) + land.surface(level, x, z + 40) + land.surface(level, x, z - 40)) / 4;
            return Math.clamp((around - here) / 3, -1, 1);
        }
    }

    /** The mapped share of ground under trees over a square, NaN without a map. For checks. */
    double realTrees(int x, int z, int side) {
        double sum = 0;
        for (int i = 0; i < 64; i++) sum += covers.trees(FINE, x + (i & 7) * side / 8, z + (i >> 3) * side / 8);
        return Math.round(sum / 64 * 1000) / 1000.0;
    }

    /** Whether the ecoregion map has sea here. For checks. */
    boolean atSea(int x, int z) { double[] at = lonLat(x, z); return regions.id(at[0], at[1]) == 0; }

    private Land.Sample sample(int level, int x, int z) {
        Land.Sample s = samples.get();
        land.at(level, x + 0.5, z + 0.5, s);
        return s;
    }

    // The rest -----------------------------------------------------------------------------------

    @Override protected int shoreLevel() { return land.sea; }
    @Override protected boolean emeralds(int maxGround) { return maxGround > 2200; }

    /**
     * Mountains are told by the lowest and highest land within some 3 km, not by height over the sea: one has to rise 150 blocks
     * to count a little and 400 to count in full, and its top begins a bit over half way up.
     */
    private static final int RISE_NODE = 1024, RISE_REACH = 3072, RISE_STEP = 256, RISE_LEVEL = 6;
    private final java.util.concurrent.ConcurrentHashMap<Long, int[]> rises = new java.util.concurrent.ConcurrentHashMap<>();

    @Override protected double peak(int x, int z, int ground) {
        int nx = Math.floorDiv(x, RISE_NODE), nz = Math.floorDiv(z, RISE_NODE);
        double tx = (x - nx * RISE_NODE) / (double) RISE_NODE, tz = (z - nz * RISE_NODE) / (double) RISE_NODE;
        int[] a = rise(nx, nz), b = rise(nx + 1, nz), c = rise(nx, nz + 1), d = rise(nx + 1, nz + 1);
        double foot = net.minecraft.util.Mth.lerp2(tx, tz, a[0], b[0], c[0], d[0]), top = net.minecraft.util.Mth.lerp2(tx, tz, a[1], b[1], c[1], d[1]);
        double up = ground - foot;
        if (up <= 150) return 0;
        return step(up, 150, 400) * step(up / Math.max(top - foot, up), 0.55, 0.88);
    }
    private static double step(double v, double from, double to) { return net.minecraft.util.Mth.smoothstep(Math.clamp((v - from) / (to - from), 0, 1)); }

    /** The lowest and highest land or sea around a place, from the coarse map alone, so the same whatever players have visited. */
    private int[] rise(int nx, int nz) {
        long key = it.unimi.dsi.fastutil.HashCommon.mix(((long) nx << 32) | (nz & 0xFFFFFFFFL));
        int[] kept = rises.get(key);
        if (kept != null) return kept;
        int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
        int[] at = new int[2];
        for (int dz = -RISE_REACH; dz <= RISE_REACH; dz += RISE_STEP) for (int dx = -RISE_REACH; dx <= RISE_REACH; dx += RISE_STEP) {
            farGround(RISE_LEVEL, nx * RISE_NODE + dx, nz * RISE_NODE + dz, at);
            int y = Math.max(at[0], at[1]);
            low = Math.min(low, y);
            high = Math.max(high, y);
        }
        if (rises.size() > 16384) rises.clear();
        rises.put(key, kept = new int[]{low, high});
        return kept;
    }
    @Override public int seaLevel() { return land.sea; }
    /** Denali is 6,190 m. */
    @Override public int highestGenerated() { return 6400; }
    @Override public boolean missingData(Throwable failure) {
        for (Throwable t = failure; t != null; t = t.getCause()) if (t instanceof TileSource.Missing) return true;
        return false;
    }

    /** -Delysium.earth.arrival=x,z, else the bare top of Buckman Mesa, 26 km north-west of Santa Fe, above the Rio Grande. */
    @Override public int[] arrival() {
        String set = System.getProperty("elysium.earth.arrival");
        if (set == null) return new int[]{-548_023, 434_667};
        String[] parts = set.split(",");
        return new int[]{Integer.parseInt(parts[0].trim()), Integer.parseInt(parts[1].trim())};
    }

    /** The way a new world's players first look: north-east from Buckman Mesa, over the nearest gate to the valley and the hills beyond. */
    public float arrivalYaw() { return System.getProperty("elysium.earth.arrival") == null ? -125 : 0; }

    @Override public String place(int x, int z) {
        double[] at = WorldFrame.toLonLat(x, z);
        return String.format(java.util.Locale.ROOT, "%.5f, %.5f", at[1], at[0]);
    }

    @Override public String describe(BlockPos feet) {
        double[] at = WorldFrame.toLonLat(feet.getX(), feet.getZ());
        int id = regions.id(at[0], at[1]);
        return place(feet.getX(), feet.getZ()) + ", " + feet.getY() + " m above sea level, " + (id == 0 ? "sea" : regions.of(id).name);
    }
}
