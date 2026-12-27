package dev.elysium.earth.compat;

import net.fabricmc.loader.api.FabricLoader;
import com.teamtea.eclipticseasons.client.util.ClientCon;
import com.teamtea.eclipticseasons.common.core.biome.WeatherManager;
import java.lang.ref.WeakReference;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;

/** Notices when the season has changed how the land looks, so the near cubes and the far terrain are made to show it. */
public final class SeasonView {
    /** The far terrain's table of looks. */
    public interface Looks { void elysium$season(); }

    /** Ticks between two changes shown, as a snowfall raises the cover every few seconds. */
    private static final int EVERY = 200;
    /** Steps of snow cover (0 to 100) and of the snow line (blocks) worth meshing again for. */
    private static final int COVER_STEP = 10, LINE_STEP = 32;

    private static final Set<Holder<Biome>> SEEN = ConcurrentHashMap.newKeySet();
    private static volatile WeakReference<Looks> looks = new WeakReference<>(null);
    private static long shown;
    private static int wait;

    private SeasonView() {}

    // For mods that change how land looks for another reason than the season, such as /grass.
    static { FabricLoader.getInstance().getObjectShare().put("elysium:far_colours", (Runnable) () -> { shown = 0; wait = 0; }); }

    public static void seen(Holder<Biome> biome) { SEEN.add(biome); }
    public static void looks(Looks table) { looks = new WeakReference<>(table); SEEN.clear(); }

    /** Once a client tick: whether everything is to be drawn afresh. */
    public static boolean changed() {
        if (wait-- > 0) return false;
        long now = ClientCon.nowSolarTerm.ordinal() * 31L + ClientCon.progress / 10;
        now = now * 31 + line() / LINE_STEP;
        long cover = 0;
        for (Holder<Biome> biome : SEEN) cover += (biome.hashCode() | 1L) * (depth(biome) / COVER_STEP);
        now = now * 31 + cover;
        if (now == shown) return false;
        shown = now;
        wait = EVERY;
        Looks far = looks.get();
        if (far != null) far.elysium$season();
        return true;
    }

    /** The line where the camera is, which serves for all that is in sight. */
    private static int line() {
        var eye = Minecraft.getInstance().gameRenderer.mainCamera().blockPosition();
        return SnowLine.get(false, eye.getX(), eye.getZ());
    }

    private static int depth(Holder<Biome> biome) { return WeatherManager.getSnowDepthAtBiome(Minecraft.getInstance().level, biome.value()); }

    /** The part of the ground under snow, 0 to 1. */
    public static float cover(Holder<Biome> biome, int y) {
        if (biome == null || !biome.value().hasPrecipitation()) return 0;
        seen(biome);
        int line = line();
        float height = line == SnowLine.NONE ? 0 : Mth.clamp((y - line) / 120F + 0.5F, 0, 1);
        return Math.max(height, Mth.clamp(depth(biome) / 100F, 0, 1));
    }
}
