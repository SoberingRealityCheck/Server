package dev.elysium.atlas.client;

import dev.elysium.atlas.RegionRain;
import dev.elysium.atlas.nether.Lethe;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.minecraft.client.color.block.BlockTintSources;
import net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderingRegistry;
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
        ModelLayerRegistry.registerModelLayer(StarBirdRenderer.LAYER, StarBirdModel::layer);
        EntityRendererRegistry.register(dev.elysium.atlas.nether.StarBirds.TYPE, StarBirdRenderer::new);
        FabricLoader.getInstance().getModContainer("elysium_atlas").ifPresent(c ->
                ResourceLoader.registerBuiltinPack(Identifier.fromNamespaceAndPath("elysium_atlas", "regional_leaves"), c,
                        PackActivationType.ALWAYS_ENABLED));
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
