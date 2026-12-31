package dev.elysium.atlas;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

public final class ElysiumAtlas implements ModInitializer {
    public static final String MOD_ID = "elysium_atlas";

    @Override
    public void onInitialize() {
        TintedBlocks.register();
        net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.clientboundPlay()
                .register(CreekFlowPayload.TYPE, CreekFlowPayload.CODEC);
        net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.clientboundPlay()
                .register(dev.elysium.atlas.gate.GateSky.Payload.TYPE, dev.elysium.atlas.gate.GateSky.Payload.CODEC);
        net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.clientboundPlay()
                .register(dev.elysium.atlas.gate.KeySignal.Payload.TYPE, dev.elysium.atlas.gate.KeySignal.Payload.CODEC);
        dev.elysium.atlas.gate.KeySignal.register();
        dev.elysium.atlas.geo.Vents.register();
        dev.elysium.atlas.orbit.Lifts.register();
        Registry.register(BuiltInRegistries.FEATURE, Identifier.fromNamespaceAndPath(MOD_ID, "geo"),
                new dev.elysium.atlas.geo.GeoFeature(net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration.CODEC));
        Registry.register(BuiltInRegistries.DENSITY_FUNCTION_TYPE, Identifier.fromNamespaceAndPath(MOD_ID, "sample"), AtlasDensityFunction.MAP_CODEC);
        Registry.register(BuiltInRegistries.DENSITY_FUNCTION_TYPE, Identifier.fromNamespaceAndPath(MOD_ID, "nether_ground"), dev.elysium.atlas.nether.NetherGround.MAP_CODEC);
        dev.elysium.atlas.nether.PortalMemory.register();
        Registry.register(BuiltInRegistries.BIOME_SOURCE, Identifier.fromNamespaceAndPath(MOD_ID, "nether"), dev.elysium.atlas.nether.NetherBiomeSource.CODEC);
        Registry.register(BuiltInRegistries.FEATURE, Identifier.fromNamespaceAndPath(MOD_ID, "ice_line"),
                new dev.elysium.atlas.nether.IceLineFeature(net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration.CODEC));
        Registry.register(BuiltInRegistries.MATERIAL_CONDITION, Identifier.fromNamespaceAndPath(MOD_ID, "rise"), net.minecraft.world.level.levelgen.ElysiumSurfaceConditions.Rise.CODEC);
        Registry.register(BuiltInRegistries.MATERIAL_CONDITION, Identifier.fromNamespaceAndPath(MOD_ID, "y_band"), net.minecraft.world.level.levelgen.ElysiumSurfaceConditions.YBand.CODEC);
        Registry.register(BuiltInRegistries.MATERIAL_CONDITION, Identifier.fromNamespaceAndPath(MOD_ID, "latitude"), net.minecraft.world.level.levelgen.ElysiumSurfaceConditions.Latitude.CODEC);
        Registry.register(BuiltInRegistries.MATERIAL_CONDITION, Identifier.fromNamespaceAndPath(MOD_ID, "near_channel"), net.minecraft.world.level.levelgen.ElysiumSurfaceConditions.NearChannel.CODEC);
        Registry.register(BuiltInRegistries.MATERIAL_CONDITION, Identifier.fromNamespaceAndPath(MOD_ID, "sea_distance"), net.minecraft.world.level.levelgen.ElysiumSurfaceConditions.SeaDistance.CODEC);
        Registry.register(BuiltInRegistries.BIOME_SOURCE, Identifier.fromNamespaceAndPath(MOD_ID, "atlas"), AtlasBiomeSource.CODEC);
        Registry.register(BuiltInRegistries.FEATURE, Identifier.fromNamespaceAndPath(MOD_ID, "niche_selector"),
                new dev.elysium.atlas.flora.NicheSelectorFeature(dev.elysium.atlas.flora.NicheSelectorFeature.Config.CODEC));
        Registry.register(BuiltInRegistries.FEATURE, Identifier.fromNamespaceAndPath(MOD_ID, "city"),
                new dev.elysium.atlas.city.CityFeature(net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration.CODEC));
        Registry.register(BuiltInRegistries.FEATURE, Identifier.fromNamespaceAndPath(MOD_ID, "sites"),
                new dev.elysium.atlas.site.SiteFeature(net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration.CODEC));
        Registry.register(BuiltInRegistries.FEATURE, Identifier.fromNamespaceAndPath(MOD_ID, "trail"),
                new dev.elysium.atlas.flora.TrailFeature(dev.elysium.atlas.flora.TrailFeature.Config.CODEC));
        Registry.register(BuiltInRegistries.FEATURE, Identifier.fromNamespaceAndPath(MOD_ID, "pond"),
                new dev.elysium.atlas.flora.PondFeature(dev.elysium.atlas.flora.PondFeature.Config.CODEC));
        Registry.register(BuiltInRegistries.FEATURE, Identifier.fromNamespaceAndPath(MOD_ID, "moss_growth"),
                new dev.elysium.atlas.flora.MossGrowthFeature(net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration.CODEC));
        dev.elysium.atlas.flora.ScaledCountPlacement.TYPE = Registry.register(BuiltInRegistries.PLACEMENT_MODIFIER_TYPE,
                Identifier.fromNamespaceAndPath(MOD_ID, "scaled_count"), () -> dev.elysium.atlas.flora.ScaledCountPlacement.CODEC);
        dev.elysium.atlas.flora.DrownedPlacement.TYPE = Registry.register(BuiltInRegistries.PLACEMENT_MODIFIER_TYPE,
                Identifier.fromNamespaceAndPath(MOD_ID, "drowned"), () -> dev.elysium.atlas.flora.DrownedPlacement.CODEC);
        Registry.register(BuiltInRegistries.FEATURE, Identifier.fromNamespaceAndPath(MOD_ID, "hanging_city"),
                new dev.elysium.atlas.nether.HangingCityFeature(net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration.CODEC));
        Registry.register(BuiltInRegistries.FEATURE, Identifier.fromNamespaceAndPath(MOD_ID, "transit_halt"),
                new dev.elysium.atlas.nether.TransitHalts(net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration.CODEC));
        Registry.register(BuiltInRegistries.FEATURE, Identifier.fromNamespaceAndPath(MOD_ID, "star_cavern"),
                new dev.elysium.atlas.nether.StarCavernFeature(net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration.CODEC));
        dev.elysium.atlas.nether.SporeBlocks.register();
        Registry.register(BuiltInRegistries.FEATURE, Identifier.fromNamespaceAndPath(MOD_ID, "loose_rock"),
                new dev.elysium.atlas.nether.LooseRockFeature(net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration.CODEC));
        Registry.register(BuiltInRegistries.FEATURE, Identifier.fromNamespaceAndPath(MOD_ID, "loose_bits"),
                new dev.elysium.atlas.nether.LooseBitsFeature(net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration.CODEC));
        Registry.register(BuiltInRegistries.FEATURE, Identifier.fromNamespaceAndPath(MOD_ID, "spore_field"),
                new dev.elysium.atlas.nether.SporeFieldFeature(net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration.CODEC));
        Registry.register(BuiltInRegistries.FEATURE, Identifier.fromNamespaceAndPath(MOD_ID, "great_roots"),
                new dev.elysium.atlas.nether.GreatRootsFeature(net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration.CODEC));
        dev.elysium.atlas.nether.GreatRootsBlocks.register();
        Registry.register(BuiltInRegistries.FEATURE, Identifier.fromNamespaceAndPath(MOD_ID, "folded_ground"),
                new dev.elysium.atlas.nether.FoldedGroundFeature(net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration.CODEC));
        Registry.register(BuiltInRegistries.FEATURE, Identifier.fromNamespaceAndPath(MOD_ID, "alpha_islands"),
                new dev.elysium.atlas.nether.AlphaIslandsFeature(net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration.CODEC));
        dev.elysium.atlas.nether.AlphaBlocks.register();
        dev.elysium.atlas.gate.TearBlock.register();
        dev.elysium.atlas.road.Asphalt.register();
        dev.elysium.atlas.bonfire.Bonfire.register();
        dev.elysium.atlas.nether.SlagBlocks.register();
        Registry.register(BuiltInRegistries.FEATURE, Identifier.fromNamespaceAndPath(MOD_ID, "slag_terraces"),
                new dev.elysium.atlas.nether.SlagFeature(net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration.CODEC));
        dev.elysium.atlas.nether.StarBirds.register();
        dev.elysium.atlas.nether.Lethe.register();
        dev.elysium.atlas.nether.NetherBiomeSource.spread();
        ServerLifecycleEvents.SERVER_STARTING.register(server -> {
            Variants.bind(server.registryAccess());
            boolean on = usesAtlas(server);
            AtlasFluidPicker.atlasSettings = on && overworldGenerator(server) instanceof NoiseBasedChunkGenerator g ? g.generatorSettings().value() : null;
            Atlas.worldSeed = server.getWorldGenSettings().options().seed();
            Atlas.unload();
            dev.elysium.atlas.nether.NetherMap.use(null);
            dev.elysium.atlas.site.Sites.use(null);
            EndFall.use(null);
            dev.elysium.atlas.gate.Gates.use(null);
            Atlas.setActive(on);
            if (on) {
                String wrong = WorldAtlas.use(server.getWorldPath(LevelResource.ROOT));
                if (wrong != null) throw new IllegalStateException(wrong);   // singleplayer is stopped earlier, on the world list
            } else Atlas.use(null);
            Atlas.setActive(on);
            if (on) attach(server);
        });
        ServerLifecycleEvents.SERVER_STARTED.register(ElysiumAtlas::onStarted);
        RecipeUnlocks.register();
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(dev.elysium.atlas.site.StationAdvancement::tick);
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(dev.elysium.atlas.gate.Gates::tick);
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTickCount() % 40 == 0) dev.elysium.atlas.gate.MapMarks.towers(server);
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            CreekFlow.forgetEarth();
            Atlas.setActive(false);
            Atlas.use(null);
        });
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, env) -> dispatcher.register(
                Commands.literal("atlas").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .then(Commands.literal("here").executes(ElysiumAtlas::here))
                        .then(Commands.literal("changes").executes(ElysiumAtlas::changes))
                        .then(Commands.literal("sites").executes(ElysiumAtlas::sites))
                        .then(Commands.literal("variants").executes(ElysiumAtlas::variants))
                        .then(Commands.literal("probe").then(Commands.argument("lat", DoubleArgumentType.doubleArg(-90, 90))
                                .then(Commands.argument("lon", DoubleArgumentType.doubleArg(-180, 180))
                                        .then(Commands.argument("size", IntegerArgumentType.integer(16, 8192))
                                                .then(Commands.argument("step", IntegerArgumentType.integer(1, 256)).executes(ElysiumAtlas::probe))))))
                        .then(Commands.literal("goto").then(Commands.argument("lat", DoubleArgumentType.doubleArg(-90, 90))
                                .then(Commands.argument("lon", DoubleArgumentType.doubleArg(-180, 180)).executes(ElysiumAtlas::gotoLonLat))))));
    }

    /** Checked before any chunk is generated, from the overworld's level stem. */
    private static ChunkGenerator overworldGenerator(MinecraftServer server) {
        LevelStem stem = server.registryAccess().lookupOrThrow(Registries.LEVEL_STEM).getValue(LevelStem.OVERWORLD);
        return stem == null ? null : stem.generator();
    }

    private static boolean usesAtlas(MinecraftServer server) {
        ChunkGenerator g = overworldGenerator(server);
        return g != null && g.getBiomeSource() instanceof AtlasBiomeSource;
    }

    /** Commands need the atlas; on other worlds they say so instead of throwing. */
    private static Atlas atlasOrFail(CommandContext<CommandSourceStack> c) {
        if (Atlas.active()) return Atlas.get();
        c.getSource().sendFailure(Component.literal("This world does not use the Elysium atlas (level-type elysium_atlas:globe)."));
        return null;
    }

    private static void attach(MinecraftServer server) {
        try {
            Atlas.get().attach(server.getWorldPath(LevelResource.ROOT).resolve("elysium_atlas"), true);
        } catch (IOException e) {
            throw new UncheckedIOException("explored-land record of this world", e);
        }
    }

    /**
     * On first start of an atlas world: move spawn to the atlas spawn point and stamp the world with the atlas's version,
     * profile and global settings. On later starts: say if the atlas changed.
     */
    private static void onStarted(MinecraftServer server) {
        if (!Atlas.active()) return;
        ServerLevel level = server.overworld();
        Atlas a = Atlas.get();
        if (a.profileMaxY > 0 && level.getMaxY() + 1 < a.profileMaxY)
            Atlas.LOG.warn("Atlas profile {} is designed for a world top of Y {}, but this world ends at Y {}. Set max_y in config/tectonic.json.",
                    a.profileName, a.profileMaxY, level.getMaxY() + 1);
        Path stamp = server.getWorldPath(LevelResource.ROOT).resolve("elysium_atlas.properties");
        try {
            if (Files.exists(stamp)) {
                Properties p = WorldAtlas.read(stamp);
                String was = p.getProperty("atlas_version");
                if (!a.version.equals(was) || a.profileHash != null && !a.profileHash.equals(p.getProperty("profile_hash")))
                    Atlas.LOG.info("The atlas has changed since this world was made ({} -> {}). New land meets explored land over a blended "
                            + "border; /atlas changes counts the chunks that differ.", was, a.version);
                if (p.getProperty("compat") == null) {   // world from before "compat": adopt the installed one
                    p.setProperty("compat", a.compat);
                    try (var w = Files.newBufferedWriter(stamp)) { p.store(w, "Written by elysium_atlas. Do not edit."); }
                }
                return;
            }
            Properties p = new Properties();
            int y = level.getChunk(a.spawnX >> 4, a.spawnZ >> 4).getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, a.spawnX & 15, a.spawnZ & 15) + 1;
            level.setRespawnData(LevelData.RespawnData.of(Level.OVERWORLD, new BlockPos(a.spawnX, y, a.spawnZ), 0, 0));
            p.setProperty("atlas_version", a.version);
            if (a.profileHash != null) { p.setProperty("profile", a.profileName); p.setProperty("profile_hash", a.profileHash); }
            p.setProperty("compat", a.compat);
            p.setProperty("spawn", a.spawnX + " " + y + " " + a.spawnZ);
            try (var w = Files.newBufferedWriter(stamp)) { p.store(w, "Written by elysium_atlas. Do not edit."); }
            Atlas.LOG.info("Atlas world: spawn set to {} {} {}", a.spawnX, y, a.spawnZ);
        } catch (IOException e) {
            Atlas.LOG.error("Could not read or write {}", stamp, e);
        }
    }

    /** How much explored land the installed atlas would build differently. */
    private static int changes(CommandContext<CommandSourceStack> c) {
        Atlas a = atlasOrFail(c);
        if (a == null) return 0;
        int[] n = a.exploredChanges();
        if (n == null) return 0;
        c.getSource().sendSuccess(() -> Component.literal(n[0] + " explored chunks on record from earlier sessions, " + n[1]
                + " differ from the installed atlas"), false);
        return 1;
    }

    /** Where each superstructure stands in this world. */
    private static int sites(CommandContext<CommandSourceStack> c) {
        Atlas a = atlasOrFail(c);
        if (a == null) return 0;
        var list = dev.elysium.atlas.site.Sites.of(a);
        for (var s : list)
            c.getSource().sendSuccess(() -> Component.literal(s.id() + ": " + s.centreX() + " " + s.baseY() + " " + s.centreZ()), false);
        if (list.isEmpty()) c.getSource().sendSuccess(() -> Component.literal("No sites fall inside this atlas."), false);
        return list.size();
    }

    /** Audit: what each biome variant lacks compared with its parent (tags, spawns, carvers, features). */
    private static int variants(CommandContext<CommandSourceStack> c) {
        var reg = c.getSource().getServer().registryAccess().lookupOrThrow(Registries.BIOME);
        int problems = 0;
        for (Variants.Def d : Variants.DEFS.values()) {
            var v = reg.get(d.id()).orElse(null); var p = reg.get(d.parent()).orElse(null);
            if (v == null || p == null) { problems++; c.getSource().sendFailure(Component.literal(d.id() + ": not registered (or parent " + d.parent() + " missing)")); continue; }
            var missing = p.tags().filter(t -> !v.is(t)).map(t -> t.location().toString()).toList();
            boolean spawns = v.value().getMobSettings() == p.value().getMobSettings();
            var pf = p.value().getGenerationSettings().features(); var vf = v.value().getGenerationSettings().features();
            int lost = 0;
            for (int s = 0; s < pf.size(); s++)
                for (var f : pf.get(s)) {
                    boolean removed = f.unwrapKey().map(k -> d.removeFeatures().contains(k.identifier())).orElse(false);
                    if (!removed && (s >= vf.size() || !vf.get(s).contains(f))) lost++;
                }
            boolean ok = missing.isEmpty() && spawns && lost == 0;
            if (!ok) problems++;
            String msg = String.format("%s <- %s [%d units]: tags %s, spawns %s, features %s", d.id(), d.parent(), d.regions().size(),
                    missing.isEmpty() ? "ok" : "missing " + missing, spawns ? "ok" : "DIFFER", lost == 0 ? "ok" : lost + " parent features missing");
            if (!ok) c.getSource().sendFailure(Component.literal(msg));
            else if (Variants.DEFS.size() <= 40) c.getSource().sendSuccess(() -> Component.literal(msg), false);
        }
        int n = problems;
        c.getSource().sendSuccess(() -> Component.literal(Variants.DEFS.size() + " variants, " + n + " with problems"), false);
        return n == 0 ? 1 : 0;
    }

    private static int here(CommandContext<CommandSourceStack> c) {
        Atlas a = atlasOrFail(c);
        if (a == null) return 0;
        var pos = c.getSource().getPosition();
        double[] ll = a.toLonLat(pos.x, pos.z);
        int b = a.biome(pos.x, pos.z);
        var col = a.column((int) Math.floor(pos.x), (int) Math.floor(pos.z));
        String msg = String.format("%.4f, %.4f | atlas Y %.1f | carved Y %.1f | water %s | relief %.0f m | atlas biome %s | %s",
                ll[1], ll[0], a.heightOrOcean(pos.x, pos.z), col.height(), col.fluid() == Water.NO_FLUID ? "none" : "below Y " + col.fluid(),
                a.relief(pos.x, pos.z), b >= 0 ? a.palette.get(b) : "none", a.version)
                + (a.regions == null ? "" : " | region " + a.regions.name(a.regions.at(pos.x, pos.z)));
        c.getSource().sendSuccess(() -> Component.literal(msg), false);
        String eco = a.regions == null ? null : Ecoregions.describe(a.regions.name(a.regions.at(pos.x, pos.z)));
        if (eco != null) c.getSource().sendSuccess(() -> Component.literal(eco), false);
        return 1;
    }

    /**
     * Samples the generator's terrain height (before features) and biome on a grid around a point and writes
     * world/atlas_probe/<lat>_<lon>.csv. Checks the atlas -> Tectonic -> terrain path without generating chunks.
     */
    private static int probe(CommandContext<CommandSourceStack> c) {
        Atlas a = atlasOrFail(c);
        if (a == null) return 0;
        double lat = DoubleArgumentType.getDouble(c, "lat"), lon = DoubleArgumentType.getDouble(c, "lon");
        int size = IntegerArgumentType.getInteger(c, "size"), step = IntegerArgumentType.getInteger(c, "step");
        ServerLevel level = c.getSource().getServer().overworld();
        var gen = level.getChunkSource().getGenerator();
        var rs = level.getChunkSource().randomState();
        double[] b = a.toBlock(lon, lat);
        int x0 = (int) Math.round(b[0]) - size / 2, z0 = (int) Math.round(b[1]) - size / 2;
        Path out = c.getSource().getServer().getWorldPath(LevelResource.ROOT).resolve("atlas_probe").resolve(String.format("%.3f_%.3f.csv", lat, lon));
        long t0 = System.nanoTime();
        int n = 0;
        double err = 0, maxErr = 0;
        try {
            Files.createDirectories(out.getParent());
            try (var w = Files.newBufferedWriter(out)) {
                w.write("x,z,floor_y,surface_y,atlas_y,carved_y,fluid_y,biome\n");
                for (int z = z0; z < z0 + size; z += step) {
                    for (int x = x0; x < x0 + size; x += step) {
                        int floor = gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, level, rs);
                        int surf = gen.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, level, rs);
                        double ay = a.heightOrOcean(x, z);
                        var col = a.column(x, z);
                        var biome = gen.getBiomeSource().getNoiseBiome(x >> 2, (Math.max(surf, floor) - 1) >> 2, z >> 2, rs.sampler());
                        w.write(x + "," + z + "," + floor + "," + surf + "," + String.format("%.2f", ay) + "," + String.format("%.2f", col.height()) + "," + (col.fluid() == Water.NO_FLUID ? "" : col.fluid()) + "," + biome.unwrapKey().map(k -> k.identifier().toString()).orElse("?") + "\n");
                        double e = Math.abs(floor - col.height());
                        err += e; maxErr = Math.max(maxErr, e); n++;
                    }
                }
            }
        } catch (IOException e) {
            c.getSource().sendFailure(Component.literal("probe failed: " + e));
            return 0;
        }
        String msg = String.format("probe %d columns in %.1f s: mean |floor - carved atlas| %.2f, max %.1f -> %s", n, (System.nanoTime() - t0) / 1e9, err / n, maxErr, out);
        Atlas.LOG.info(msg);
        c.getSource().sendSuccess(() -> Component.literal(msg), false);
        return 1;
    }

    private static int gotoLonLat(CommandContext<CommandSourceStack> c) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        Atlas a = atlasOrFail(c);
        if (a == null) return 0;
        double[] b = a.toBlock(DoubleArgumentType.getDouble(c, "lon"), DoubleArgumentType.getDouble(c, "lat"));
        var player = c.getSource().getPlayerOrException();
        ServerLevel level = c.getSource().getServer().overworld();
        int bx = (int) Math.floor(b[0]), bz = (int) Math.floor(b[1]);
        int y = level.getChunk(bx >> 4, bz >> 4).getHeight(Heightmap.Types.MOTION_BLOCKING, bx & 15, bz & 15) + 1;
        player.teleportTo(level, bx + 0.5, y, bz + 0.5, java.util.Set.of(), player.getYRot(), player.getXRot(), true);
        c.getSource().sendSuccess(() -> Component.literal(String.format("Teleported to %d %d %d", bx, y, bz)), true);
        return 1;
    }
}
