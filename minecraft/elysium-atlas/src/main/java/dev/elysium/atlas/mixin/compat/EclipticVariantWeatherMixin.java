package dev.elysium.atlas.mixin.compat;

import dev.elysium.atlas.RegionRain;
import dev.elysium.atlas.Variants;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Ecliptic Seasons rolls rain and snow separately for every biome, so a regional variant could be raining beside
 * its parent in clear weather. When it is a variant's turn, copy the parent's state instead. The biome list stays
 * one entry per registry id (see EclipticSyncLimitMixin). Ecliptic's types are reached by reflection so the build
 * needs no Ecliptic jar. Optional: skipped when Ecliptic is absent.
 */
@Pseudo
@Mixin(targets = "com.teamtea.eclipticseasons.common.core.biome.WeatherManager", remap = false)
abstract class EclipticVariantWeatherMixin {
    private static Map<?, ?> lists;
    private static Field location, effect, depth, lastRain;
    private static Method getRain, setRain, setDepth;
    private static boolean failed;

    @Inject(method = "runWeather", at = @At("HEAD"), cancellable = true, require = 0)
    private static void elysium_atlas$copyParent(ServerLevel level, @Coerce Object weather, RandomSource random, int size,
                                                 CallbackInfo ci) {
        if (failed) return;
        try {
            if (location == null) elysium_atlas$reflect(weather.getClass());
            Identifier id = (Identifier) location.get(weather);
            Identifier parent = id == null ? null : Variants.parentOf(id);
            if (parent == null || !(lists.get(level) instanceof List<?> list)) return;
            // A region sitting out the current rain keeps its own state, so no snow piles up there.
            String[] path = id.getPath().split("/");
            if (level.isRaining() && path.length > 2 && path[0].equals("eco")
                    && !RegionRain.takesPart(level, Integer.parseInt(path[1]))) {
                ci.cancel();
                return;
            }
            Registry<Biome> biomes = level.registryAccess().lookupOrThrow(Registries.BIOME);
            Biome biome = biomes.getValue(parent);
            int i = biome == null ? -1 : biomes.getId(biome);
            if (i < 0 || i >= list.size()) return;
            Object from = list.get(i);
            effect.set(weather, effect.get(from));
            // Through the setter, not the field: it also updates the byte that is sent to clients and drawn as cover.
            setDepth.invoke(weather, depth.get(from));
            lastRain.set(weather, lastRain.get(from));
            setRain.invoke(weather, getRain.invoke(from));
            ci.cancel();
        } catch (ReflectiveOperationException | RuntimeException e) {
            failed = true;
            LoggerFactory.getLogger("elysium_atlas").warn("Ecliptic Seasons: variant weather sharing is off", e);
        }
    }

    private static void elysium_atlas$reflect(Class<?> entry) throws ReflectiveOperationException {
        lists = (Map<?, ?>) entry.getEnclosingClass().getField("BIOME_WEATHER_LIST").get(null);
        effect = entry.getField("effect");
        lastRain = entry.getField("lastRainTime");
        depth = entry.getDeclaredField("snowDepth");
        depth.setAccessible(true);
        setDepth = entry.getMethod("setSnowDepth", float.class);
        getRain = entry.getMethod("getBiomeRain");
        setRain = entry.getMethod("setBiomeRain", getRain.getReturnType());
        location = entry.getField("location");
    }
}
