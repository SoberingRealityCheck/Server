package dev.elysium.cloaks.client;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import org.joml.Vector3f;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;

/** Living Wind's wind at a place, the same that moves leaves, grass and smoke. Without that mod, a light breeze that turns slowly. */
final class LivingWind {
    /** Blocks a second for a strength of 1, brisk enough that an ordinary day's wind (about 0.5) shows. */
    private static final float SPEED = 7;
    private static final String API = "com.macatmovie.livingwind.api.ClientWindApi";
    private static final MethodHandle HAS = find(API, "hasWindState", 0), X = find(API, "windXAt", 3), Z = find(API, "windZAt", 3),
            OPEN = find("com.macatmovie.livingwind.client.WindShelter", "weatherExposureAt", 3);
    /** For tests: "x,z" in blocks a second instead of the weather's wind. */
    static final String FIXED = "elysium.cloaks.wind";

    private LivingWind() {}

    /** Horizontal wind in blocks a second, none indoors. */
    static Vector3f at(ClientLevel level, double x, double y, double z, Vector3f out) {
        String fixed = System.getProperty(FIXED);
        if (fixed != null) {
            String[] v = fixed.split(",");
            return out.set(Float.parseFloat(v[0]), 0, Float.parseFloat(v[1]));
        }
        try {
            if (HAS != null && X != null && Z != null && OPEN != null) {
                if (!(boolean) HAS.invoke()) return out.set(0);
                float open = Math.clamp((float) OPEN.invoke(x, y, z), 0F, 1F) * SPEED;
                return out.set((float) X.invoke(x, y, z) * open, 0, (float) Z.invoke(x, y, z) * open);
            }
        } catch (Throwable e) {
            throw new IllegalStateException("Living Wind's wind could not be read", e);
        }
        if (!level.canSeeSky(net.minecraft.core.BlockPos.containing(x, y, z))) return out.set(0);
        double turn = Minecraft.getInstance().level.getGameTime() / 1940.0;
        float breeze = 2.2F + 4 * level.getRainLevel(1);
        return out.set(breeze * (float) Math.cos(turn), 0, breeze * (float) Math.sin(turn));
    }

    private static MethodHandle find(String owner, String name, int coordinates) {
        if (!FabricLoader.getInstance().isModLoaded("livingwind_client")) return null;
        Class<?>[] args = new Class<?>[coordinates];
        java.util.Arrays.fill(args, double.class);
        try {
            return MethodHandles.publicLookup().unreflect(Class.forName(owner).getMethod(name, args));
        } catch (ReflectiveOperationException | LinkageError e) {
            System.err.println("[elysium_cloaks] Living Wind has no " + name + "; cloaks move in a light breeze of their own");
            return null;
        }
    }
}
