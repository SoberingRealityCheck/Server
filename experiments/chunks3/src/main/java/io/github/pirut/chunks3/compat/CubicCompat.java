package io.github.pirut.chunks3.compat;

import io.github.pirut.chunks3.Cubic;
import io.github.pirut.chunks3.client.ClientCubeWorld;
import net.minecraft.client.Minecraft;

/** Client side of the cubic world's map snapshots. */
public final class CubicCompat {
    private static boolean inCubic;

    private CubicCompat() {}

    public static void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        boolean now = minecraft.level != null && Cubic.isCubic(minecraft.level.dimension());
        if (now != inCubic) {
            inCubic = now;
            if (!now) CubicMaps.leave();
        }
        ClientCubeWorld world = ClientCubeWorld.current();
        if (world != null) CubicMaps.tick(world);
    }

    public static void logout() {
        inCubic = false;
        CubicMaps.leave();
    }
}
