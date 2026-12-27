package dev.elysium.atlas.client;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.core.Holder;
import java.util.function.BiFunction;
import dev.elysium.atlas.CreekFlow;
import dev.elysium.atlas.CreekFlowPayload;
import dev.elysium.atlas.RegionRain;
import dev.elysium.atlas.nether.Lethe;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderingRegistry;
import net.minecraft.client.color.block.BlockTintSources;
import net.minecraft.client.renderer.block.FluidModel;
import net.minecraft.client.resources.model.sprite.Material;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.fabricmc.fabric.api.resource.v1.pack.PackActivationType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;

/** Client side: the greyscale leaf textures (resourcepacks/regional_leaves) that LeafTints colours. */
public final class ElysiumAtlasClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        // for elysium_grass and elysium_earth, which draw leafless crowns as twigs
        FabricLoader.getInstance().getObjectShare().put("elysium_atlas:bare", (BiFunction<BlockState, Holder<Biome>, Float>) SeasonPalettes::bare);
        ClientPlayNetworking.registerGlobalReceiver(CreekFlowPayload.TYPE,
                (p, ctx) -> CreekFlow.receive(p.chunkX(), p.chunkZ(), p.headings()));
        CreekSounds.register();
        ClientPlayNetworking.registerGlobalReceiver(dev.elysium.atlas.gate.GateSky.Payload.TYPE, (p, ctx) -> GateStains.receive(p));
        ClientTickEvents.END_CLIENT_TICK.register(GateStains::tick);
        ClientTickEvents.END_CLIENT_TICK.register(FlameLight::tick);
        ClientPlayNetworking.registerGlobalReceiver(dev.elysium.atlas.gate.KeySignal.Payload.TYPE, (p, ctx) -> KeySignals.receive(p));
        ClientTickEvents.END_CLIENT_TICK.register(KeySignals::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> { CreekFlow.forgetReceived(); GateStains.forget(); KeySignals.forget(); });
        // ease toward this region's share of the rain over about five seconds
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.level == null || client.player == null) {
                RegionRain.localShare = 1f;
                return;
            }
            float target = RegionRain.reaches(client.level, client.player.blockPosition()) ? 1f : 0f;
            RegionRain.localShare += Math.clamp(target - RegionRain.localShare, -0.01f, 0.01f);
        });
        // vanilla water's own textures, tinted by the biome, so it moves and reflects like any other water
        FluidRenderingRegistry.register(Lethe.SOURCE, Lethe.FLOWING, new FluidModel.Unbaked(
                new Material(Identifier.withDefaultNamespace("block/water_still")),
                new Material(Identifier.withDefaultNamespace("block/water_flow")),
                new Material(Identifier.withDefaultNamespace("block/water_overlay")), BlockTintSources.water()));
        ParticleProviderRegistry.getInstance().register(Lethe.MOTE, sprites ->
                (type, level, x, y, z, xd, yd, zd, random) -> new LetheMote(level, x, y, z, sprites.get(random), random));
        Wind.claim();
        ParticleProviderRegistry.getInstance().register(dev.elysium.atlas.gate.Gates.SPARK, sprites ->
                (type, level, x, y, z, xd, yd, zd, random) -> new EmberMote(level, x, y, z, xd, zd, sprites.get(random), random).scale(3.5f));
        ParticleProviderRegistry.getInstance().register(dev.elysium.atlas.bonfire.Bonfire.EMBER, sprites ->
                (type, level, x, y, z, xd, yd, zd, random) -> new EmberMote(level, x, y, z, xd, zd, sprites.get(random), random));
        ParticleProviderRegistry.getInstance().register(dev.elysium.atlas.gate.KeySignal.LIGHT, sprites ->
                (type, level, x, y, z, size, bright, ticks, random) -> new SignalMote(level, x, y, z, size, bright, ticks, sprites.get(random), random));
        ModelLayerRegistry.registerModelLayer(StarBirdRenderer.LAYER, StarBirdModel::layer);
        EntityRendererRegistry.register(dev.elysium.atlas.nether.StarBirds.TYPE, StarBirdRenderer::new);
        // Built in and always on, so profiles whose options.txt predates a pack still get it. The music mix lives
        // here (not in resourcepacks/) for that reason: without it the Rain World zip replaces all vanilla music.
        FabricLoader.getInstance().getModContainer("elysium_atlas").ifPresent(c -> {
            for (String pack : new String[]{"regional_leaves", "rain_world_mix"})
                ResourceLoader.registerBuiltinPack(Identifier.fromNamespaceAndPath("elysium_atlas", pack), c,
                        PackActivationType.ALWAYS_ENABLED);
        });
        // Sodium reads block colours only from BlockColors.register calls, not through getTintSources (where
        // BlockColorsMixin answers), so without this the greyscale regional leaves render untinted grey-white.
        // Register our sources for every block they cover once the client has started (Sodium builds its table
        // when a world loads, which is later).
        ClientLifecycleEvents.CLIENT_STARTED.register(mc -> {
            var colors = mc.getBlockColors();
            int n = 0;
            for (var block : BuiltInRegistries.BLOCK) {
                var s = colors.getTintSources(block.defaultBlockState());
                if (!s.isEmpty() && s.get(0).getClass().getName().startsWith("dev.elysium.atlas.")) { colors.register(s, block); n++; }
            }
            org.slf4j.LoggerFactory.getLogger("elysium_atlas").info("Registered regional tints for {} blocks", n);
        });
    }
}
