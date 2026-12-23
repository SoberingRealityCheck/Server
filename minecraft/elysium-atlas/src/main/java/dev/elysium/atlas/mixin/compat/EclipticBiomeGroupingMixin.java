package dev.elysium.atlas.mixin.compat;

import dev.elysium.atlas.Variants;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Ecliptic Seasons keeps one weather entry per registry biome and syncs their snow depths to the client as a
 * byte array capped at 1024 entries. With ~2,400 regional variants the registry is ~2,700 biomes, and joining
 * fails ("ByteArray with size 2684 is bigger than allowed 1024"). After Ecliptic builds (or extends) a level's
 * list, drop the variants from it and bind each variant to its parent's entry, so a variant shares its parent's
 * weather, rain and snow depth (the atlas gives variants their parent's climate). Both sides compute the same
 * list from the same synced registry, so packet indices line up. Optional: skipped when Ecliptic is absent.
 * Ecliptic's types are reached by reflection so the build needs no Ecliptic jar.
 */
@Pseudo
@Mixin(targets = "com.teamtea.eclipticseasons.common.core.biome.WeatherManager", remap = false)
abstract class EclipticBiomeGroupingMixin {
    private static final Logger LOG = LoggerFactory.getLogger("elysium_atlas");
    private static Field listsF, idF, locationF;
    private static Method setBindId, esSet;
    private static boolean reflected, logged;

    @Inject(method = "createLevelBiomeWeatherList", at = @At("TAIL"), require = 0)
    private static void elysium_atlas$groupOnCreate(Level level, CallbackInfo ci) {
        elysium_atlas$compact(level);
    }

    @Inject(method = "informUpdateBiomes", at = @At("TAIL"), require = 0)
    private static void elysium_atlas$groupOnUpdate(RegistryAccess access, boolean client, CallbackInfo ci) {
        Map<Level, ?> lists = elysium_atlas$lists();
        if (lists == null) return;
        for (Level level : new ArrayList<>(lists.keySet())) elysium_atlas$compact(level);
    }

    @SuppressWarnings("unchecked")
    private static Map<Level, ?> elysium_atlas$lists() {
        if (!elysium_atlas$reflect()) return null;
        try { return (Map<Level, ?>) listsF.get(null); } catch (ReflectiveOperationException e) { return null; }
    }

    @SuppressWarnings("unchecked")
    private static void elysium_atlas$compact(Level level) {
        Map<Level, Object> lists = (Map<Level, Object>) elysium_atlas$lists();
        if (lists == null || level == null) return;
        Object raw = lists.get(level);
        if (!(raw instanceof List<?> list)) return;
        try {
            ArrayList<Object> kept = new ArrayList<>();
            Map<Identifier, Integer> index = new HashMap<>();
            for (Object bw : list) {
                Identifier loc = (Identifier) locationF.get(bw);
                if (loc != null && Variants.parentOf(loc) != null) continue;
                if (loc != null && index.containsKey(loc)) continue;
                idF.setInt(bw, kept.size());
                if (loc != null) index.put(loc, kept.size());
                kept.add(bw);
            }
            if (kept.size() == list.size()) return;
            int bound = 0;
            for (Holder.Reference<Biome> h : level.registryAccess().lookupOrThrow(Registries.BIOME).listElements().toList()) {
                Identifier id = h.key().identifier(), parent = Variants.parentOf(id);
                Integer i = index.get(parent != null ? parent : id);
                if (i == null) continue;
                setBindId.invoke(h.value(), i);
                bound++;
            }
            lists.put(level, kept);
            esSet.invoke(level, kept);
            if (!logged) {
                logged = true;
                LOG.info("Ecliptic Seasons: grouped {} biome weather entries into {} (variants share their parent's), {} biomes bound",
                        list.size(), kept.size(), bound);
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            LOG.warn("Ecliptic Seasons biome grouping failed; joining may fail with more than 1024 biomes", e);
        }
    }

    private static synchronized boolean elysium_atlas$reflect() {
        if (reflected) return listsF != null;
        reflected = true;
        try {
            ClassLoader cl = EclipticBiomeGroupingMixin.class.getClassLoader();
            Class<?> wm = Class.forName("com.teamtea.eclipticseasons.common.core.biome.WeatherManager", false, cl);
            Class<?> bw = Class.forName("com.teamtea.eclipticseasons.common.core.biome.WeatherManager$BiomeWeather", false, cl);
            Class<?> tag = Class.forName("com.teamtea.eclipticseasons.api.misc.IBiomeTagHolder", false, cl);
            Class<?> prov = Class.forName("com.teamtea.eclipticseasons.api.misc.IBiomeWeatherProvider", false, cl);
            listsF = wm.getField("BIOME_WEATHER_LIST");
            idF = bw.getField("id");
            locationF = bw.getField("location");
            setBindId = tag.getMethod("eclipticseasons$setBindId", int.class);
            esSet = prov.getMethod("es$set", ArrayList.class);
            return true;
        } catch (ReflectiveOperationException e) {
            LOG.warn("Ecliptic Seasons found but its biome weather API changed; biome grouping is off", e);
            listsF = null;
            return false;
        }
    }
}
