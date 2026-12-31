package dev.elysium.forage.client;

import dev.birdsandflocks.variant.fabric.mc26_2.bird.Birds;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.LoggerFactory;

public final class ElysiumForageClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        if (!FabricLoader.getInstance().isModLoaded("birdsandflocks")) return;
        try {
            Look.replace();
        } catch (LinkageError e) {                                 // a new version of that mod has moved its classes
            LoggerFactory.getLogger("elysium_forage").warn("Birds and Flocks has changed; ravens keep its own look", e);
        }
    }

    /** Kept apart so that nothing of the other mod is loaded without it. The later registration of a renderer wins. */
    private static final class Look {
        static void replace() { EntityRendererRegistry.register(Birds.RAVEN.type().get(), RavenRenderer::new); }
    }
}
