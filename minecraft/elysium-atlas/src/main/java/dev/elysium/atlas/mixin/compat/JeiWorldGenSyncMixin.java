package dev.elysium.atlas.mixin.compat;

import dev.elysium.atlas.Variants;
import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.HolderSet;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * JEI WorldGen sends ore data for every biome to the client in one login query. The packet holds at most
 * 1 MiB, and at about 3.5 KB a biome it overflows past roughly 290 biomes: the client then disconnects while
 * joining ("Failed to decode packet 'clientbound/minecraft:custom_query'"), in singleplayer too. So send only
 * biomes that can generate in this world (the union of every dimension's biome source), and no regional
 * variants: a variant's ores are its parent's, and JEI lists the parent. Biomes a mod registers but no
 * generator places (the flora mods' own biomes, most of the multi-noise pool under the atlas) are dropped.
 * Optional: skipped when JEI WorldGen is absent.
 */
@Pseudo
@Mixin(targets = "de.larsensmods.jeiworldgen.util.OreGenDataBuilder", remap = false)
abstract class JeiWorldGenSyncMixin {
    private static final Logger LOG = LoggerFactory.getLogger("elysium_atlas");
    private static final ThreadLocal<Boolean> elysium_atlas$inner = ThreadLocal.withInitial(() -> false);

    @Inject(method = "fromRaw", at = @At("HEAD"), cancellable = true, require = 0)
    private static void elysium_atlas$onlyGenerated(Map<ResourceKey<Biome>, HolderSet<PlacedFeature>> a, Map<ResourceKey<Biome>, HolderSet<PlacedFeature>> b,
                                                    Set<?> compat, MinecraftServer server, CallbackInfoReturnable<Object> cir) {
        if (elysium_atlas$inner.get()) return;
        Set<ResourceKey<Biome>> generated = new HashSet<>();
        Set<ResourceKey<Biome>> used = generated;
        try {
            for (ServerLevel l : server.getAllLevels())
                l.getChunkSource().getGenerator().getBiomeSource().possibleBiomes().forEach(h -> h.unwrapKey().ifPresent(generated::add));
        } catch (RuntimeException e) {
            used = null;    // keep every non-variant biome
        }
        Map<ResourceKey<Biome>, HolderSet<PlacedFeature>> fa = keep(a, used), fb = keep(b, used);
        Method m = null;
        for (Method x : elysium_atlas$builder().getDeclaredMethods())
            if (x.getName().equals("fromRaw") && x.getParameterCount() == 4) m = x;
        if (m == null) return;
        elysium_atlas$inner.set(true);
        try {
            cir.setReturnValue(m.invoke(null, fa, fb, compat, server));
            LOG.info("JEI WorldGen ore data limited to {} of {} biomes", fa == null ? 0 : fa.size(), a == null ? 0 : a.size());
        } catch (ReflectiveOperationException e) {
            LOG.warn("JEI WorldGen ore data not filtered", e);
        } finally {
            elysium_atlas$inner.set(false);
        }
    }

    private static Class<?> elysium_atlas$builder() {
        try { return Class.forName("de.larsensmods.jeiworldgen.util.OreGenDataBuilder"); }
        catch (ClassNotFoundException e) { throw new IllegalStateException(e); }
    }

    private static Map<ResourceKey<Biome>, HolderSet<PlacedFeature>> keep(Map<ResourceKey<Biome>, HolderSet<PlacedFeature>> features, Set<ResourceKey<Biome>> used) {
        if (features == null) return null;
        Map<ResourceKey<Biome>, HolderSet<PlacedFeature>> out = new LinkedHashMap<>();
        features.forEach((k, v) -> {
            if (!Variants.DEFS.containsKey(k.identifier()) && (used == null || used.contains(k))) out.put(k, v);
        });
        return out;
    }
}
