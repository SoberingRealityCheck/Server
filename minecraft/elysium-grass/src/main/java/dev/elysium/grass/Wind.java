package dev.elysium.grass;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector4f;

/**
 * The wind that moves the grass, worked out once a frame and handed to both
 * renderers: Sodium's own shader and Iris shader packs. Strength, direction and
 * gusts are Living Wind's, so grass agrees with its leaves, smoke and sound.
 * Without that mod there is a light breeze that turns slowly.
 */
public final class Wind {
    /** The gust pattern repeats after this many blocks: 256 cells of 32 and of 12 blocks both fit. */
    private static final double REPEAT = 24576;
    private static final MethodHandle STRENGTH = find("strengthAt", double.class, double.class, double.class);
    private static final MethodHandle X = find("globalWindX"), Z = find("globalWindZ"), HAS = find("hasWindState");
    private static final MethodHandle GUST = find("com.macatmovie.livingwind.client.ClientWindState", "gustStrength");
    /** For recording a clip on a slow machine: seconds that each frame counts for. */
    private static final double STEP = Double.parseDouble(System.getProperty("elysium.grass.step", "0"));

    public static final Vector4f lie = new Vector4f(), gust = new Vector4f(), place = new Vector4f();
    private static double driftX, driftZ, seconds;
    private static float windX, windZ, gusts;
    private static long last;

    private Wind() {}

    /** Once a frame, on the render thread, before the terrain is drawn. */
    public static void update() {
        Minecraft client = Minecraft.getInstance();
        if (client.level == null) return;
        long now = System.nanoTime();
        double dt = STEP > 0 ? STEP : Math.clamp((now - last) / 1e9, 0.0, 0.1);
        last = now;
        if (client.isPaused()) dt = 0;
        Vec3 eye = client.gameRenderer.mainCamera().position();

        float x, z, g;
        try {
            if (HAS != null && X != null && Z != null && STRENGTH != null && (boolean) HAS.invoke()) {
                x = ((Number) X.invoke()).floatValue();
                z = ((Number) Z.invoke()).floatValue();
                float length = (float) Math.sqrt(x * x + z * z);
                // the mod's own figure for this spot: weaker in shelter, stronger up high
                float here = Math.clamp(((Number) STRENGTH.invoke(eye.x, eye.y, eye.z)).floatValue(), 0F, 2.5F);
                x = length < 1e-4F ? 0F : x / length * here;
                z = length < 1e-4F ? 0F : z / length * here;
                g = GUST == null ? 0F : Math.clamp(((Number) GUST.invoke()).floatValue(), 0F, 1.5F);
            } else {
                double turn = seconds / 97.0;
                float breeze = 0.45F + 0.8F * client.level.getRainLevel(1F);
                x = breeze * (float) Math.cos(turn);
                z = breeze * (float) Math.sin(turn);
                g = 0.3F;
            }
        } catch (Throwable e) {
            throw new IllegalStateException("Living Wind's wind could not be read", e);
        }
        // settle over about a second, so a change of wind never makes a field jump
        float ease = (float) (1 - Math.exp(-dt / 1.2));
        windX += (x - windX) * ease;
        windZ += (z - windZ) * ease;
        gusts += (g - gusts) * ease;
        float strength = (float) Math.sqrt(windX * windX + windZ * windZ);
        double speed = strength < 1e-3F ? 0 : (2.5 + 5.0 * strength) / strength; // blocks a second, over the vector's length
        driftX = wrap(driftX + windX * speed * dt);
        driftZ = wrap(driftZ + windZ * speed * dt);
        seconds += dt;
        lie.set((float) wrap(eye.x - driftX), (float) wrap(eye.z - driftZ), windX, windZ);
        // the seconds wrap where both sines in the shader have just finished a turn
        gust.set(gusts, (float) (seconds % (20 * Math.PI)), 1F, 0F);
        Tread.update(client, eye, dt);
        place.set((float) wrap(eye.x), (float) wrap(eye.z), Tread.count, ElysiumGrass.settings.part ? 1F : 0F);
    }

    private static double wrap(double v) {
        return v - REPEAT * Math.floor(v / REPEAT);
    }

    private static MethodHandle find(String name, Class<?>... args) {
        return find("com.macatmovie.livingwind.api.ClientWindApi", name, args);
    }

    private static MethodHandle find(String owner, String name, Class<?>... args) {
        if (!FabricLoader.getInstance().isModLoaded("livingwind_client")) return null;
        try {
            var method = Class.forName(owner).getMethod(name, args);
            return MethodHandles.publicLookup().unreflect(method);
        } catch (ReflectiveOperationException | LinkageError e) {
            ElysiumGrass.LOG.warn("Living Wind has no {}; the grass moves in a light breeze of its own", name);
            return null;
        }
    }
}
