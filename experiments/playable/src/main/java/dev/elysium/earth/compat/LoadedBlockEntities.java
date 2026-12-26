package dev.elysium.earth.compat;

import io.github.pirut.chunks3.CubicLevel;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Collection;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerBlockEntityEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * Mods that watch chunks take in their block entities see none of a cubic level's. Tell them as cubes do:
 * Balm, for Waystones (a waystone forgot which it was once its cube had been unloaded), and Lootr, which turns loot
 * chests into its own then and otherwise only notices one when somebody opens it.
 */
public final class LoadedBlockEntities {
    private LoadedBlockEntities() {}

    private interface Listener { void loaded(BlockEntity entity, Level level) throws Throwable; }

    public static void register() {
        if (!Limits.ON) return;
        listen("balm", () -> {
            Class<?> levels = Class.forName("net.blay09.mods.balm.fabric.world.level.block.entity.internal.BlockEntityOnLoadCallback");
            MethodHandle later = MethodHandles.publicLookup().findVirtual(levels, "balm$scheduleBlockEntityOnLoad", MethodType.methodType(void.class, Collection.class));
            return (entity, level) -> later.invoke(level, List.of(entity));
        });
        listen("lootr", () -> {
            Class<?> ticker = Class.forName("noobanidus.mods.lootr.common.block.entity.BlockEntityTicker");
            MethodHandle add = MethodHandles.publicLookup().findStatic(ticker, "addEntity", MethodType.methodType(void.class, BlockEntity.class, Level.class, ChunkPos.class));
            return (entity, level) -> add.invoke(entity, level, ChunkPos.containing(entity.getBlockPos()));
        });
    }

    private interface Finder { Listener find() throws ReflectiveOperationException; }

    private static void listen(String mod, Finder finder) {
        if (!FabricLoader.getInstance().isModLoaded(mod)) return;
        Listener listener;
        try { listener = finder.find(); }
        catch (ReflectiveOperationException changed) {
            org.slf4j.LoggerFactory.getLogger("elysium_earth").warn("{} has changed and will not hear of block entities in cubes", mod, changed);
            return;
        }
        ServerBlockEntityEvents.BLOCK_ENTITY_LOAD.register((entity, level) -> {
            if (CubicLevel.of(level) == null) return;
            try { listener.loaded(entity, level); }
            catch (Throwable broken) { throw new RuntimeException(broken); }
        });
    }
}
