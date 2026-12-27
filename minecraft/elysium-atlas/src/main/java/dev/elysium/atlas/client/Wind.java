package dev.elysium.atlas.client;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.fabricmc.loader.api.FabricLoader;

/**
 * The wind that carries campfire smoke. It is only for the eye: it blows mostly eastward, swings slowly over minutes and
 * gusts over seconds, and neighbouring fires feel nearly the same air. All of it comes from the game's clock and the
 * place, so there is nothing to save or send.
 */
public final class Wind {
    /** Blocks a tick in a full gust. Smoke climbs about 0.07, so this leans it past halfway over. */
    private static final double FULL = 0.065;

    /** Living Wind already blows the pack's leaves and grass; when it is there, smoke goes the same way. */
    private static final MethodHandle LIVING_X = living("windXAt"), LIVING_Z = living("windZAt");

    private Wind() {}

    private static MethodHandle living(String name) {
        if (!FabricLoader.getInstance().isModLoaded("livingwind_client")) return null;
        try {
            return MethodHandles.publicLookup().findStatic(Class.forName("com.macatmovie.livingwind.api.ClientWindApi"), name,
                    MethodType.methodType(float.class, double.class, double.class, double.class));
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    /**
     * Keeps Living Wind's hands off what we move ourselves: it would push the smoke twice, and it would blow the
     * bonfire's sparks away from the gate they point at.
     */
    static void claim() {
        if (!FabricLoader.getInstance().isModLoaded("livingwind_client")) return;
        try {
            Class<?> api = Class.forName("com.macatmovie.livingwind.api.ParticleWindApi");
            api.getMethod("registerImmuneParticleClass", Class.class).invoke(null, EmberMote.class);
            api.getMethod("registerImmuneParticleClass", Class.class).invoke(null, net.minecraft.client.particle.CampfireSmokeParticle.class);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Living Wind changed its API", e);
        }
    }

    /** The wind at a place and time as {eastward, southward} speed in blocks a tick. */
    public static double[] at(long time, double x, double y, double z, float rain) {
        if (LIVING_X != null && LIVING_Z != null) {
            try {
                double wx = (float) LIVING_X.invokeExact(x, y, z), wz = (float) LIVING_Z.invokeExact(x, y, z);
                double force = Math.hypot(wx, wz);
                // a light air still bends smoke, so there is a floor under what the leaves feel
                if (force > 1.0E-4) {
                    double speed = FULL * Math.min(1.2, 0.35 + force);
                    return new double[] {wx / force * speed, wz / force * speed};
                }
            } catch (Throwable e) {
                throw new IllegalStateException("Living Wind changed its API", e);
            }
        }
        double place = (x + z) / 160.0;
        double angle = (noise(1, time / 2400.0 + place / 4) - 0.5) * 2.4;          // up to about 70 degrees off east
        double strength = 0.25 + 0.75 * noise(2, time / 160.0 + place);
        double speed = FULL * strength * (1 + 0.6 * rain);
        return new double[] {Math.cos(angle) * speed, Math.sin(angle) * speed};
    }

    /** Smooth noise in 0..1 along one line, different for each seed. */
    private static double noise(int seed, double t) {
        long i = (long) Math.floor(t);
        double f = t - i;
        double a = dot(seed, i), b = dot(seed, i + 1);
        return a + (b - a) * f * f * (3 - 2 * f);
    }

    private static double dot(int seed, long i) {
        long h = (i + seed * 0x632BE59BD9B4E019L) * 0x9E3779B97F4A7C15L;
        h = (h ^ (h >>> 29)) * 0xBF58476D1CE4E5B9L;
        return ((h ^ (h >>> 32)) >>> 11) * 0x1.0p-53;
    }
}
