package io.github.pirut.chunks3.fabric;

import io.github.pirut.chunks3.CubeKey;
import io.github.pirut.chunks3.client.ClientCubeWorld;
import io.github.pirut.chunks3.client.CubicClient;
import io.github.pirut.chunks3.client.FarSettings;
import io.github.pirut.chunks3.client.Flawless;
import io.github.pirut.chunks3.client.PerfExportCommand;
import io.github.pirut.chunks3.compat.CubicCompat;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.loader.api.FabricLoader;
import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * The Fabric client entry point. Level loading, frames, the level's draw stages, fog and the
 * debug screen have no Fabric API events with NeoForge's timing, so mixins in
 * {@code io.github.pirut.chunks3.fabric.mixin} call the engine at those points.
 */
public final class Chunks3FabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        FabricPayloads.registerClient();
        FarSettings.load();
        ClientLifecycleEvents.CLIENT_STARTED.register(client -> Flawless.offer());

        // For client mods that must not need this one: the loaded section at a place (or null; the whole
        // function answers null outside cubic worlds), and a way to have it meshed again.
        FabricLoader.getInstance().getObjectShare().put("chunks3:section", (Function<SectionPos, LevelChunkSection>) at -> {
            var cubes = ClientCubeWorld.current();
            var cube = cubes == null ? null : cubes.cube(CubeKey.pack(at.x(), at.y(), at.z()));
            return cube == null ? null : cube.section;
        });
        FabricLoader.getInstance().getObjectShare().put("chunks3:refresh", (Consumer<SectionPos>) at -> {
            var cubes = ClientCubeWorld.current();
            if (cubes != null) cubes.renderer().refresh(at.x(), at.y(), at.z());
        });

        ClientTickEvents.START_CLIENT_TICK.register(client -> CubicClient.tickStart());
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            CubicClient.tick();
            CubicCompat.tick();
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> CubicCompat.logout());

        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("chunks3", "waiting"), (graphics, delta) -> CubicClient.waiting(graphics));
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> PerfExportCommand.register(dispatcher));
    }
}
