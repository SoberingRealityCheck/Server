package dev.elysium.earthtest;

import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import dev.elysium.atlas.nether.NetherMap;
import dev.elysium.atlas.nether.TransitHalts;
import dev.elysium.atlas.site.Sites;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;

/**
 * Crossing the continent: -Dearthtest.travel=PLACES.json. A portal near Santa Fe, the walk through the Nether that eyes of
 * ender point out, the halt beneath the warp station and the way out to it and back. Then how far apart each kind of
 * structure stands, judged by the biomes at the places in the file ([name, x, z]).
 */
public final class TravelTest extends SurvivalTest {
    private static final String PLACES = System.getProperty("earthtest.travel", "");
    private static final BlockPos HOME = new BlockPos(-530_591, 0, 454_199);

    @Override public void onInitialize() {
        if (System.getProperty("earthtest") == null || PLACES.isEmpty()) return;
        start(this::travel);
    }
    @Override boolean wanted() { return true; }

    private ServerLevel nether() { return server.getLevel(Level.NETHER); }

    private void frame(ServerLevel in, BlockPos p, boolean build) {
        on(() -> {
            if (build) for (int i = -1; i <= 2; i++) for (int k = -1; k <= 3; k++)
                in.setBlock(p.offset(i, k, 0), (i == -1 || i == 2 || k == -1 || k == 3 ? Blocks.OBSIDIAN : Blocks.AIR).defaultBlockState(), 2);
            in.setBlockAndUpdate(p, Blocks.FIRE.defaultBlockState());
            return null;
        });
    }

    private void step(ServerLevel in, BlockPos p) { on(() -> player.teleportTo(in, p.getX() + 0.5, p.getY(), p.getZ() + 0.5, Set.of(), 0, 0, true)); }

    private boolean moved(net.minecraft.resources.ResourceKey<Level> to) { return until(1200, () -> player.level().dimension() == to); }

    /** Out of the portal for a while, or it does not take the player again. */
    private void rest(BlockPos beside) {
        step((ServerLevel) on(player::level), beside);
        ticks(320);
    }

    private BlockPos ground(int x, int z) {
        return new BlockPos(x, on(() -> Math.max(cubes().generator().surfaceY(x, z), cubes().generator().waterY(x, z))) + 1, z);
    }

    private void travel() {
        player = join("Traveller");
        run("gamemode creative");
        Sites.Spot station = Sites.nearestStation(HOME.getX(), HOME.getZ()), halt = TransitHalts.nearest(0, 0);

        if (Boolean.getBoolean("earthtest.travel.structures")) { section("structures", this::structures); return; }
        if (Boolean.getBoolean("earthtest.travel.cities")) { section("ancient cities", this::ancientCities); return; }
        section("eyes of ender", () -> {
            log("station " + station + ", halt " + halt);
            BlockPos eye = on(() -> level().findNearestMapStructure(StructureTags.EYE_OF_ENDER_LOCATED, HOME, 100, false));
            check("points to the station from Santa Fe", eye != null && eye.getX() == station.x() && eye.getZ() == station.z(), eye);
            BlockPos below = on(() -> nether().findNearestMapStructure(StructureTags.EYE_OF_ENDER_LOCATED, new BlockPos(-2650, 60, 2270), 100, false));
            check("points to the halt in the Nether", below != null && below.getX() == halt.x() && below.getZ() == halt.z(), below);
        });

        section("Nether scale and map", () -> {
            check("200 blocks to one", on(() -> net.minecraft.world.level.dimension.DimensionType.getTeleportationScale(level().dimensionType(), nether().dimensionType())) == 1 / 200.0, "");
            int land = 0, river = 0;
            for (int z = 1000; z < 3000; z += 10) for (int x = -3000; x < 0; x += 10) { land++; if (NetherMap.get().ground(x, z) > 0.5) river++; }
            check("ground runs through the lava", river > land / 50 && river < land / 2, 100.0 * river / land + "% ground");
            check("sea is ground", NetherMap.get().ground(15_000, 1000) > 0.95, NetherMap.get().ground(15_000, 1000));
            Map<String, Integer> biomes = new TreeMap<>();
            var source = nether().getChunkSource().getGenerator().getBiomeSource();
            for (int z = -3000; z < 3000; z += 25) for (int x = -6000; x < 6000; x += 25)
                biomes.merge(source.getNoiseBiome(x >> 2, 12, z >> 2, nether().getChunkSource().randomState().sampler()).getRegisteredName(), 1, Integer::sum);
            log("Nether biomes: " + biomes);
            check("our own biomes are there", biomes.keySet().stream().filter(b -> b.startsWith("elysium_atlas:")).count() >= 5, "");
        });

        BlockPos a = ground(HOME.getX(), HOME.getZ()), b = ground(HOME.getX() + 900, HOME.getZ());
        BlockPos[] arrival = new BlockPos[1];
        section("two portals 900 blocks apart share a Nether portal", () -> {
            // Beside the frames: one lit around the player would take them before the step into it.
            goTo(b.offset(0, 0, 3)); pad(b, 6, 8); frame(level(), b, true);
            goTo(a.offset(0, 0, 3)); pad(a, 6, 8); frame(level(), a, true);
            check("lights", until(40, () -> level().getBlockState(a).is(Blocks.NETHER_PORTAL)), at(a));
            step(level(), a);
            check("goes to the Nether", moved(Level.NETHER), on(() -> player.blockPosition() + " in " + level().getBlockState(player.blockPosition())
                    + ", portal " + level().getBlockState(a) + ", cooldown " + player.getPortalCooldown() + ", removed " + player.isRemoved()));
            arrival[0] = on(player::blockPosition);
            check("arrives at a 200th", Math.abs(arrival[0].getX() - a.getX() / 200) <= 17 && Math.abs(arrival[0].getZ() - a.getZ() / 200) <= 17, arrival[0]);
            rest(arrival[0].offset(0, 0, 3));
            step(nether(), arrival[0]);
            check("comes back", moved(Level.OVERWORLD), "");
            check("by the first portal", on(() -> player.blockPosition().closerThan(a, 6)), on(player::blockPosition) + " portal " + a);
            rest(b.offset(0, 0, 3));
            step(level(), b);
            check("the second leads to the Nether", moved(Level.NETHER), on(player::blockPosition));
            BlockPos second = on(player::blockPosition);
            check("to the same place", second.closerThan(arrival[0], 8), second);
            rest(second.offset(0, 0, 3));
            step(nether(), second);
            moved(Level.OVERWORLD);
            check("and back to the second", on(() -> player.blockPosition().closerThan(b, 6)), on(player::blockPosition) + " portal " + b);
        });

        section("the halt and the station", () -> {
            step(nether(), new BlockPos(halt.x(), 80, halt.z() + 4));
            ticks(60);
            BlockPos frame = on(() -> {
                for (int y = 33; y < 60; y++) if (nether().getBlockState(new BlockPos(halt.x() - 1, y, halt.z())).is(Blocks.OBSIDIAN)) return new BlockPos(halt.x(), y + 1, halt.z());
                return null;
            });
            check("a dark frame stands there", frame != null && on(() -> nether().getBlockState(frame)).isAir(), frame);
            if (frame == null) return;
            frame(nether(), frame, false);
            check("it lights", until(40, () -> nether().getBlockState(frame).is(Blocks.NETHER_PORTAL)), "");
            step(nether(), frame);
            check("leads out", moved(Level.OVERWORLD), "");
            BlockPos out = on(player::blockPosition);
            double far = Math.hypot(out.getX() - station.x(), out.getZ() - station.z());
            check("beside the station", far > 60 && far < 400 && on(() -> !player.isInWall()), out + ", " + (int) far + " blocks off");
            List<Sites.Site> known = on(Sites::stations);
            check("the station has ground", known.size() == 1, known);
            Sites.Site s = known.getFirst();
            log("land " + on(() -> cubes().generator().surfaceY(s.centreX() + 200, s.centreZ())) + ", pad " + on(() -> cubes().generator().surfaceY(s.centreX(), s.centreZ())) + ", base " + s.baseY());
            Map<String, Integer> blocks = new TreeMap<>(), tags = new TreeMap<>();
            var gen = on(() -> cubes().generator());
            int full = 0;
            for (int cx = s.x0() >> 4; cx <= s.x0() + s.sx() >> 4; cx++) for (int cz = s.z0() >> 4; cz <= s.z0() + s.sz() >> 4; cz++)
                for (int cy = s.y0() >> 4; cy <= s.y0() + s.sy() >> 4; cy++) {
                    List<CompoundTag> at = new java.util.ArrayList<>();
                    var cube = gen.generate(cx, cy, cz, at, new java.util.ArrayList<>());
                    for (int i = 0; i < 4096; i++) { var state = cube.getBlockState(i & 15, i >> 8, i >> 4 & 15); if (!state.isAir()) full++;
                        if (state.is(Blocks.END_PORTAL_FRAME) || state.is(Blocks.TRIAL_SPAWNER)) blocks.merge(state.getBlock().toString(), 1, Integer::sum); }
                    for (CompoundTag t : at) tags.merge(t.getStringOr("id", "?"), 1, Integer::sum);
                }
            log("station blocks " + full + " " + blocks + " " + tags);
            check("End portal ring", blocks.getOrDefault("Block{minecraft:end_portal_frame}", 0) == 12, blocks);
            check("machines guard it", blocks.getOrDefault("Block{minecraft:trial_spawner}", 0) > 5, "");
            check("the far view shows it", on(() -> gen.skyTopY(s.centreX(), s.centreZ())) > s.baseY() + 20, on(() -> gen.skyTopY(s.centreX(), s.centreZ())));
        });

        section("falling out of the End", () -> {
            ServerLevel end = server.getLevel(Level.END);
            on(() -> player.teleportTo(end, 2000, -40, 0, Set.of(), 0, 0, true));
            check("lands on the Earth", moved(Level.OVERWORLD), on(player::blockPosition));
        });

        section("structures", this::structures);
    }

    /** The mean distance between structures of each kind if all land were like the listed places. */
    private void structures() throws Exception {
        JsonArray places = JsonParser.parseString(Files.readString(Path.of(PLACES))).getAsJsonArray();
        var gen = on(() -> cubes().generator());
        List<Holder<Biome>> biomes = new java.util.ArrayList<>();
        for (var p : places) {
            int x = p.getAsJsonArray().get(1).getAsInt(), z = p.getAsJsonArray().get(2).getAsInt();
            biomes.add(gen.biome(x, gen.surfaceY(x, z), z));
        }
        StringBuilder out = new StringBuilder("set\tspacing_blocks\tfrequency\tshare_of_places\tmean_km\n");
        for (Holder.Reference<StructureSet> set : (Iterable<Holder.Reference<StructureSet>>) level().registryAccess().lookupOrThrow(Registries.STRUCTURE_SET).listElements()::iterator) {
            if (!(set.value().placement() instanceof RandomSpreadStructurePlacement spread)) continue;
            long ok = biomes.stream().filter(b -> set.value().structures().stream().anyMatch(s -> s.structure().value().biomes().contains(b))).count();
            int asked = 40_000, there = 0;
            var state = level().getChunkSource().getGeneratorState();
            for (int i = 0; i < asked; i++) {
                var chunk = spread.getPotentialStructureChunk(state.getLevelSeed(), (i % 200) * spread.spacing(), (i / 200) * spread.spacing());
                if (spread.isStructureChunk(state, chunk.x(), chunk.z())) there++;
            }
            boolean deep = List.of("minecraft:mineshafts", "minecraft:trial_chambers", "minecraft:ancient_cities").contains(set.getRegisteredName());
            double frequency = Math.round(1000.0 * there / asked * (deep ? 1 : dev.elysium.earth.gen.EarthGenerator.kept(set.getRegisteredName()))) / 1000.0, share = ok / (double) biomes.size();
            out.append(set.getRegisteredName()).append('\t').append(spread.spacing() * 16).append('\t').append(frequency).append('\t').append(Math.round(share * 1000) / 1000.0)
                    .append('\t').append(share * frequency == 0 ? "-" : Math.round(spread.spacing() * 16 / Math.sqrt(share * frequency) / 100) / 10.0).append('\n');
        }
        Files.writeString(Path.of("structures.tsv"), out);
        Map<String, Integer> counts = new TreeMap<>();
        for (Holder<Biome> b : biomes) counts.merge(b.getRegisteredName(), 1, Integer::sum);
        Files.writeString(Path.of("biomes.txt"), counts.toString().replace(", ", "\n"));
        check("structures measured", true, biomes.size() + " places");
    }

    /** Where the nearest ancient city stands from places all over the land, asked as /locate asks. */
    private void ancientCities() throws Exception {
        JsonArray places = JsonParser.parseString(Files.readString(Path.of(PLACES))).getAsJsonArray();
        var ancient = on(() -> level().registryAccess().lookupOrThrow(Registries.STRUCTURE).getOrThrow(net.minecraft.world.level.levelgen.structure.BuiltinStructures.ANCIENT_CITY));
        var gen = on(() -> cubes().generator());
        int near = 0, asked = 0;
        for (int i = 0; i < places.size() && asked < 20; i += places.size() / 20, asked++) {
            int x = places.get(i).getAsJsonArray().get(1).getAsInt(), z = places.get(i).getAsJsonArray().get(2).getAsInt();
            BlockPos found = gen.locate(s -> s == ancient.value(), x, z, 200);
            if (found != null) near++;
            log(x + " " + z + ": " + (found == null ? "none near" : (int) Math.hypot(found.getX() - x, found.getZ() - z) + " blocks away"));
        }
        check("no ancient cities out in the country", near == 0, near + " near " + asked + " places");
        if (!(gen instanceof dev.elysium.earth.gen.EarthGenerator earth)) return;
        int have = 0, built = 0;
        for (var deep : earth.deepCities().all()) {
            BlockPos found = gen.locate(s -> s == ancient.value(), deep.x(), deep.z(), 60);
            if (found == null) { log("none under " + deep); continue; }
            have++;
            if (built++ % 10 != 0) continue;
            // Blocks of the city itself, how deep its roof lies under the lowest ground above it, and its chests.
            int bricks = 0, sculk = 0, chests = 0, highest = Integer.MIN_VALUE, ground = Integer.MAX_VALUE, base = earth.surfaceY(found.getX(), found.getZ());
            for (int cx = (found.getX() >> 4) - 8; cx <= (found.getX() >> 4) + 8; cx++) for (int cz = (found.getZ() >> 4) - 8; cz <= (found.getZ() >> 4) + 8; cz++) {
                ground = Math.min(ground, earth.surfaceY(cx << 4, cz << 4));
                for (int cy = (base >> 4) - 16; cy <= base >> 4; cy++) {
                    List<CompoundTag> at = new java.util.ArrayList<>();
                    var cube = gen.generate(cx, cy, cz, at, new java.util.ArrayList<>());
                    if (cube == null) continue;
                    for (int i = 0; i < 4096; i++) {
                        var state = cube.getBlockState(i & 15, i >> 8, i >> 4 & 15);
                        if (state.is(Blocks.DEEPSLATE_TILES) || state.is(Blocks.DEEPSLATE_BRICKS) || state.is(Blocks.REINFORCED_DEEPSLATE)) { bricks++; highest = Math.max(highest, (cy << 4) + (i >> 8)); }
                        else if (state.is(Blocks.SCULK)) sculk++;
                    }
                    for (CompoundTag t : at) if (t.getStringOr("id", "?").contains("chest")) chests++;
                }
            }
            check(deep.name() + " has a city below", bricks > 1000 && sculk > 500 && ground - highest > 25, found + ", " + bricks + " bricks, " + sculk + " sculk, " + chests + " chests, roof " + (ground - highest) + " under the lowest ground");
        }
        check("one under every metro area", have == earth.deepCities().all().size(), have + " of " + earth.deepCities().all().size());
    }
}
