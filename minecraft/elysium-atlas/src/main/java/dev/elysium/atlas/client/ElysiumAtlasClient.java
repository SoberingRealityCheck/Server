package dev.elysium.atlas.client;

import dev.elysium.atlas.CreekFlow;
import dev.elysium.atlas.CreekFlowPayload;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.fabricmc.fabric.api.resource.v1.pack.PackActivationType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;

/** Client side: the greyscale leaf textures (resourcepacks/regional_leaves) that LeafTints colours. */
public final class ElysiumAtlasClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(CreekFlowPayload.TYPE,
                (p, ctx) -> CreekFlow.receive(p.chunkX(), p.chunkZ(), p.headings()));
        CreekSounds.register();
        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> CreekFlow.forgetReceived());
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
