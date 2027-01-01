package dev.elysium.earthtest;

import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import dev.elysium.atlas.gate.Gates;
import dev.elysium.atlas.gate.TearBlock;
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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;

/**
 * Crossing the continent: -Dearthtest.travel=PLACES.json. Where gates stand, one woken and walked through both ways, the way
 * through the Nether that eyes of ender point out, and the gate beside the warp station woken from below. Then how far apart each kind of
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


    private BlockPos ground(int x, int z) {
        return new BlockPos(x, on(() -> Math.max(cubes().generator().surfaceY(x, z), cubes().generator().waterY(x, z))) + 1, z);
    }

    private Gates.Gate nearest(dev.elysium.earth.gen.EarthGates gates, BlockPos to) {
        return gates.about(to.getX() - 60_000, to.getZ() - 60_000, to.getX() + 60_000, to.getZ() + 60_000).stream()
                .min(java.util.Comparator.comparingDouble(g -> Math.hypot(g.x() - to.getX(), g.z() - to.getZ()))).orElseThrow();
    }

    private boolean asleep(ServerLevel in, BlockPos tear) { return in.getBlockState(tear).is(TearBlock.TEAR) && !in.getBlockState(tear).getValue(TearBlock.OPEN); }

    /** Clear of the tear, in front of it. */
    private BlockPos side(ServerLevel in, BlockPos tear) {
        goTo(tear);
        return on(() -> in.getBlockState(tear).getOptionalValue(TearBlock.AXIS).orElse(Direction.Axis.X)) == Direction.Axis.X ? tear.south(4) : tear.east(4);
    }

    private BlockPos halt(Gates.Gate g) {
        return on(() -> {
            for (int y = 31; y < 110; y++) if (nether().getBlockState(new BlockPos(g.haltX(), y, g.haltZ())).is(TearBlock.TEAR)) return new BlockPos(g.haltX(), y, g.haltZ());
            return null;
        });
    }

    /** Hearths about a tear, burning or cold. */
    private int hearths(ServerLevel in, BlockPos tear, boolean burning) {
        return on(() -> {
            int n = 0;
            for (BlockPos p : BlockPos.betweenClosed(tear.offset(-12, -3, -12), tear.offset(12, 5, 12))) if (in.getBlockState(p).is(burning ? dev.elysium.atlas.bonfire.Bonfire.KINDLED : Blocks.CAMPFIRE)) n++;
            return n;
        });
    }

    /** Where the shared map marks something of the atlas mod's, or null. */
    private BlockPos marked(ServerLevel in, String path) {
        return on(() -> {
            var mark = folk.sisby.surveyor.landmark.WorldLandmarks.of(in).get(folk.sisby.surveyor.landmark.WorldLandmarks.GLOBAL, net.minecraft.resources.Identifier.fromNamespaceAndPath("elysium_atlas", path));
            return mark == null ? null : mark.get(folk.sisby.surveyor.landmark.component.LandmarkComponentTypes.POS);
        });
    }

    private static String mark(Gates.Gate g) { return "gate/" + g.haltX() + "/" + g.haltZ(); }

    /** Whether the sky over a gate is stained for somebody beside it. */
    private static boolean stained(dev.elysium.earth.gen.EarthGates gates, Gates.Gate g) {
        return dev.elysium.atlas.gate.GateSky.about(gates, g.x(), g.z()).stains().stream().anyMatch(s -> Math.hypot(s.x() - g.x(), s.z() - g.z()) < 600);
    }

    /** Offers Estus Ash to a tear until it wakes. Returns how many times it took; the player is in creative and keeps the ash. */
    private int offer(ServerLevel in, BlockPos tear) {
        ItemStack ash = new ItemStack(Items.GLOWSTONE_DUST, 16);
        int n = 0;
        for (; n < 12 && on(() -> asleep(in, tear)); n++) use(in, tear, ash);
        return n;
    }

    private void use(ServerLevel in, BlockPos on, ItemStack stack) {
        on(() -> {
            player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, stack);
            return player.gameMode.useItemOn(player, in, stack, net.minecraft.world.InteractionHand.MAIN_HAND,
                    new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(on), Direction.SOUTH, on, false));
        });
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
            // alpha islands are too rare to be counted on here
            for (String ours : new String[]{"hanging_city", "ice_line", "slag_terraces", "spore_field"}) check("our own " + ours + " is there", biomes.containsKey("elysium_atlas:" + ours), "");
        });

        var gates = ((dev.elysium.earth.gen.EarthGenerator) on(() -> cubes().generator())).gates();
        section("where gates stand", () -> {
            StringBuilder list = new StringBuilder("halt_x\thalt_z\tx\tz\n");
            long before = System.currentTimeMillis();
            var all = gates.about(-6_000_000, -6_000_000, 5_000_000, 4_000_000);
            log(all.size() + " gates in North America, found in " + (System.currentTimeMillis() - before) + " ms");
            for (Gates.Gate g : all) list.append(g.haltX()).append('\t').append(g.haltZ()).append('\t').append(g.x()).append('\t').append(g.z()).append('\n');
            Files.writeString(Path.of("gates.tsv"), list);
            check("some thousands", all.size() > 1000 && all.size() < 10_000, all.size());
            BlockPos spawn = on(() -> level().getRespawnData().pos());
            double first = all.stream().mapToDouble(g -> Math.hypot(g.x() - spawn.getX(), g.z() - spawn.getZ())).min().orElse(1e9);
            check("one a walk from the spawn", first < 3500, (int) first + " blocks");
            before = System.currentTimeMillis();
            Gates.Gate told = on(() -> Gates.nearestAsleep(server, spawn.getX(), spawn.getZ())).get(30, java.util.concurrent.TimeUnit.SECONDS);
            check("a fire can ask for the nearest asleep", told != null && told.equals(nearest(gates, spawn)), told + " in " + (System.currentTimeMillis() - before) + " ms");
            double tower = all.stream().mapToDouble(g -> Math.hypot(g.x() - station.x(), g.z() - station.z())).min().orElse(0);
            check("none next to the warp station", tower > 5000, (int) tower + " blocks");
            check("no ruined portals", on(() -> cubes().generator().locate(s -> s instanceof net.minecraft.world.level.levelgen.structure.structures.RuinedPortalStructure, HOME.getX(), HOME.getZ(), 100)) == null, "");
        });

        section("obsidian frames stay dark", () -> {
            BlockPos a = ground(HOME.getX(), HOME.getZ());
            goTo(a.offset(0, 0, 3)); pad(a, 6, 8); frame(level(), a, true);
            ticks(20);
            check("on the Earth", !on(() -> level().getBlockState(a).is(Blocks.NETHER_PORTAL)), at(a));
            BlockPos b = new BlockPos(500, 110, 5207);
            step(nether(), b.offset(0, 0, 3)); ticks(40); frame(nether(), b, true); ticks(20);
            check("in the Nether", !on(() -> nether().getBlockState(b).is(Blocks.NETHER_PORTAL)), "");
        });

        BlockPos[] from = new BlockPos[1];
        section("a gate near the spawn, there and back", () -> {
            Gates.Gate g = nearest(gates, on(() -> level().getRespawnData().pos()));
            goTo(ground(g.x(), g.z()));
            BlockPos tear = on(() -> gates.tear(g));
            check("its hall is dug", tear != null, g);
            BlockPos beside = side(level(), tear);
            goTo(beside);
            from[0] = beside;
            log("tear " + tear + ", rim " + on(() -> cubes().generator().surfaceY(tear.getX() + 38, tear.getZ())) + ", floor " + on(() -> cubes().generator().surfaceY(tear.getX(), tear.getZ())));
            check("the tear sleeps", on(() -> asleep(level(), tear)), at(tear));
            check("stands clear in front of it", on(() -> !player.isInWall()), at(beside));
            step(level(), tear); ticks(120);
            check("asleep it leads nowhere", on(() -> player.level().dimension() == Level.OVERWORLD), "");
            step(level(), beside);
            use(level(), tear, new ItemStack(Items.FLINT_AND_STEEL));
            check("flint and steel do nothing", on(() -> asleep(level(), tear)), "");
            int cold = hearths(level(), tear, false);
            check("its hearths are cold", cold >= 3 && hearths(level(), tear, true) == 0, cold);
            ItemStack core = on(() -> new ItemStack(level().registryAccess().lookupOrThrow(Registries.ITEM).getTagOrEmpty(net.minecraft.tags.TagKey.create(Registries.ITEM,
                    net.minecraft.resources.Identifier.parse("elysium_atlas:old_world_common"))).iterator().next()));
            use(level(), tear, core);
            check("an old world part does nothing", on(() -> asleep(level(), tear)) && core.getCount() == 1, core);
            // One at a hearth itself, as at a campfire, the rest at the tear.
            BlockPos hearth = on(() -> BlockPos.betweenClosedStream(tear.offset(-12, -3, -12), tear.offset(12, 5, 12)).filter(q -> level().getBlockState(q).is(Blocks.CAMPFIRE)).findFirst().orElseThrow().immutable());
            use(level(), hearth, new ItemStack(Items.GLOWSTONE_DUST));
            check("a hearth burns for one Estus Ash and the tear sleeps on", hearths(level(), tear, true) == 1 && on(() -> level().getBlockState(hearth).is(dev.elysium.atlas.bonfire.Bonfire.KINDLED) && asleep(level(), tear)), at(hearth));
            check("asleep it stains the sky and is on no map", stained(gates, g) && marked(level(), mark(g)) == null, marked(level(), mark(g)));
            int more = offer(level(), tear);
            check("the last hearth wakes it", more == cold - 1 && on(() -> level().getBlockState(tear).getValue(TearBlock.OPEN) && level().getBlockState(tear.above(4)).getOptionalValue(TearBlock.OPEN).orElse(true)), more + " more, " + hearths(level(), tear, true) + " burn");
            check("awake it leaves the sky", !stained(gates, g), "");
            check("the map has it, but not the halt nobody has seen", tear.equals(marked(level(), mark(g))) && marked(nether(), mark(g)) == null, marked(level(), mark(g)) + " " + marked(nether(), mark(g)));
            check("the nearest asleep is another now", !g.equals(on(() -> Gates.nearestAsleep(server, g.x(), g.z())).get(30, java.util.concurrent.TimeUnit.SECONDS)), "");
            worst = 0;
            step(level(), tear);
            check("goes to the Nether", moved(Level.NETHER), on(player::blockPosition));
            check("the world does not stop for it", worst < 1500, worst + " ms");
            BlockPos there = on(player::blockPosition);
            check("to its own halt", Math.abs(there.getX() - g.haltX()) <= 1 && Math.abs(there.getZ() - g.haltZ()) <= 5, there + " halt " + g);
            check("on its feet", on(() -> !player.isInWall() && nether().getBlockState(there.below()).isSolid()), "");
            BlockPos down = halt(g);
            check("whose tear is open and hearths burn", down != null && on(() -> nether().getBlockState(down).getValue(TearBlock.OPEN)) && hearths(nether(), down, false) == 0 && hearths(nether(), down, true) == 3, down);
            ticks(320);
            check("and which the Nether's map has now", down.equals(marked(nether(), mark(g))), marked(nether(), mark(g)));
            step(nether(), down);
            check("comes back", moved(Level.OVERWORLD), "");
            check("to where it left", on(() -> player.blockPosition().closerThan(beside, 6) && !player.isInWall()), on(player::blockPosition) + " gate " + beside);
        });

        section("the orbital key shows a signal", () -> {
            // The test's player stands on open ground and looks at the sky.
            goTo(from[0]);
            ItemStack key = new ItemStack(Items.ENDER_EYE, 3);
            var did = on(() -> { player.setXRot(-60); player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, key); return key.use(level(), player, net.minecraft.world.InteractionHand.MAIN_HAND); });
            ticks(5);
            check("no eye flies and none is used up", key.getCount() == 3 && on(() -> level().getEntitiesOfClass(net.minecraft.world.entity.projectile.EyeOfEnder.class, player.getBoundingBox().inflate(64)).isEmpty()), did);
            check("the key rests a while", on(() -> player.getCooldowns().isOnCooldown(key)), "");
        });

        section("the gate nearest the station, woken from below", () -> {
            Gates.Gate g = gates.nearStations().getFirst();
            check("eyes of ender point to it", g.haltX() == halt.x() && g.haltZ() == halt.z(), g);
            step(nether(), new BlockPos(halt.x(), 80, halt.z() + 4));
            ticks(60);
            BlockPos down = halt(g);
            check("its halt stands", down != null, halt);
            if (down == null) return;
            check("asleep", on(() -> asleep(nether(), down)), "");
            step(nether(), down.south(3));
            int ash = offer(nether(), down);
            check("three Estus Ash wake it from below", ash == 3 && !on(() -> asleep(nether(), down)), ash);
            ticks(25);
            check("the Nether's map has it, the Earth's not before anyone comes out there", down.equals(marked(nether(), mark(g))) && marked(level(), mark(g)) == null, marked(nether(), mark(g)) + " " + marked(level(), mark(g)));
            worst = 0;
            step(nether(), down);
            check("leads out", moved(Level.OVERWORLD), on(player::blockPosition));
            check("the world does not stop while the land there is made", worst < 1500, worst + " ms");
            ticks(60);
            BlockPos up = on(() -> gates.tear(g));
            check("the tear above is open too, its hearths burning", on(() -> level().getBlockState(up).getOptionalValue(TearBlock.OPEN).orElse(false)) && hearths(level(), up, false) == 0 && hearths(level(), up, true) >= 3, at(up));
            check("and the map has it now", up.equals(marked(level(), mark(g))), marked(level(), mark(g)));
            String tower = "warp_tower/" + station.x() + "/" + station.z();
            check("the tower is on no map yet", marked(level(), tower) == null, "");
            BlockPos out = on(player::blockPosition);
            double far = Math.hypot(out.getX() - station.x(), out.getZ() - station.z());
            check("some kilometres from the station", far > 5000 && far < 11_000 && on(() -> !player.isInWall()), out + ", " + (int) far + " blocks off");
            // The tower itself is made only once somebody comes near.
            goTo(ground(station.x(), station.z() + 700));
            ticks(100);
            check("in sight of the tower it is on no map", marked(level(), tower) == null, marked(level(), tower));
            goTo(ground(station.x(), station.z() + 90));
            ticks(50);
            check("at its foot the map has it", marked(level(), tower) != null, marked(level(), tower));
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

        if (!Boolean.getBoolean("earthtest.travel.only")) section("structures", this::structures);
    }

    /** The mean distance between structures of each kind if all land were like the listed places. */
    private void structures() throws Exception {
        JsonArray places = JsonParser.parseString(Files.readString(Path.of(PLACES))).getAsJsonArray();
        var gen = on(() -> cubes().generator());
        List<Holder<Biome>> biomes = new java.util.ArrayList<>();
        for (var p : places) {
            int x = p.getAsJsonArray().get(1).getAsInt(), z = p.getAsJsonArray().get(2).getAsInt();
            biomes.add(dev.elysium.earth.Land.await(gen, () -> gen.biome(x, gen.surfaceY(x, z), z)));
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

    /** Vanilla's ancient cities are gone, and a buried computer is under every great city. */
    private void ancientCities() throws Exception {
        var gen = on(() -> cubes().generator());
        if (!(gen instanceof dev.elysium.earth.gen.EarthGenerator earth)) return;
        var ancient = on(() -> level().registryAccess().lookupOrThrow(Registries.STRUCTURE).getOrThrow(net.minecraft.world.level.levelgen.structure.BuiltinStructures.ANCIENT_CITY));
        var first = earth.deepCities().all().getFirst();
        check("no vanilla ancient city", gen.locate(s -> s == ancient.value(), first.x(), first.z(), 60) == null, first.name());
        for (var deep : earth.deepCities().all().stream().limit(Integer.getInteger("earthtest.travel.cities.most", 1000)).toList()) {
            int plates = 0, sculk = 0, shriekers = 0, chests = 0, machines = 0, highest = Integer.MIN_VALUE, ground = Integer.MAX_VALUE;
            String top = "";
            List<Integer> silver = new java.util.ArrayList<>();
            int base = dev.elysium.earth.Land.await(gen, () -> earth.surfaceY(deep.x(), deep.z()));
            for (int cx = (deep.x() >> 4) - 5; cx <= (deep.x() >> 4) + 5; cx++) for (int cz = (deep.z() >> 4) - 5; cz <= (deep.z() >> 4) + 5; cz++) {
                int x = cx, z = cz;
                ground = Math.min(ground, dev.elysium.earth.Land.await(gen, () -> earth.surfaceY(x << 4, z << 4)));
                for (int cy = (base >> 4) - 14; cy <= base >> 4; cy++) {
                    int y = cy;
                    List<CompoundTag> at = new java.util.ArrayList<>();
                    var cube = dev.elysium.earth.Land.await(gen, () -> { at.clear(); return gen.generate(x, y, z, at, new java.util.ArrayList<>()); });
                    if (cube == null) continue;
                    for (int i = 0; i < 4096; i++) {
                        var state = cube.getBlockState(i & 15, i >> 8, i >> 4 & 15);
                        // Roofs in the ruined town above are tiled too.
                        if ((state.is(Blocks.DEEPSLATE_TILES) || state.is(Blocks.POLISHED_BLACKSTONE)) && (cy << 4) + (i >> 8) < earth.surfaceY((cx << 4) + (i & 15), (cz << 4) + (i >> 4 & 15))) { plates++; if ((cy << 4) + (i >> 8) > highest) { highest = (cy << 4) + (i >> 8); top = state + " at " + ((cx << 4) + (i & 15)) + " " + highest + " " + ((cz << 4) + (i >> 4 & 15)); } }
                        else if (state.is(Blocks.SCULK)) sculk++;
                        else if (state.is(Blocks.SCULK_SHRIEKER)) shriekers++;
                    }
                    for (CompoundTag t : at) {
                        if (t.getStringOr("id", "?").equals("minecraft:chest")) chests++;
                        if (t.getStringOr("id", "?").equals("minecraft:barrel") && t.toString().contains("thinking_machine")) machines++;
                        for (var item : t.getListOrEmpty("Items")) if (item instanceof CompoundTag i && i.getStringOr("id", "").equals("minecraft:prismarine_crystals")) silver.add(i.getIntOr("count", 0));
                    }
                }
            }
            check(deep.name() + " has a computer below", plates > 5000 && sculk > 500 && machines >= 2 && ground - highest > 15,
                    plates + " plates, " + sculk + " sculk, " + shriekers + " shriekers, " + chests + " chests, " + machines + " thinking machines, top " + (ground - highest) + " under the lowest ground, " + top);
            check(deep.name() + " has one cache of silver", silver.size() == 1 && silver.getFirst() >= 5 && silver.getFirst() <= 8, silver);
        }
        // Here with every mod's own shapes, which the tool that looks at computers without the game does not have.
        for (long seed = 1; seed <= 12; seed++) {
            var left = new dev.elysium.earth.gen.Mind(seed, 120).left();
            check("nothing floats in computer " + seed, left.isEmpty(), left.size() + " groups" + (left.isEmpty() ? "" : ", one at " + java.util.Arrays.toString(left.getFirst().getFirst())));
        }
    }
}
