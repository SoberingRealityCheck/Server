package io.github.pirut.chunks3.client;

import net.minecraft.world.phys.Vec3;

/**
 * Lighter leaves on trees some way off. Vanilla draws every face between two leaf blocks, so a forest is mostly faces
 * deep inside its crowns, seen only through the gaps in the leaves before them. From {@link #FROM} blocks on, a cube is
 * meshed without the faces between leaves; the crown's own outline keeps its gaps. A cube is meshed again when the
 * camera has come or gone {@link #SLACK} blocks past that distance, so walking to and fro there costs nothing.
 */
public final class FarLeaves {
    /** Blocks from the camera; 0 draws every face at any distance. */
    static final int FROM = Integer.getInteger("chunks3.leaves.far", 0);
    /** Fills the gaps in far leaves too, as the game's own setting for solid leaves does. */
    static final boolean SOLID = Boolean.getBoolean("chunks3.leaves.solid");
    private static final int SLACK = 16;

    /** Whether the cube this thread is meshing leaves out the faces between leaves. */
    private static final ThreadLocal<boolean[]> LIGHT = ThreadLocal.withInitial(() -> new boolean[1]);

    private FarLeaves() {}

    static void meshing(boolean light) { LIGHT.get()[0] = light; }
    public static boolean hidden() { return FROM > 0 && LIGHT.get()[0]; }

    static boolean light(int cx, int cy, int cz, Vec3 camera) { return FROM > 0 && distance(cx, cy, cz, camera) > FROM; }

    /** Whether a cube with leaves is due to be meshed the other way. */
    static boolean stale(boolean light, int cx, int cy, int cz, Vec3 camera) {
        double distance = distance(cx, cy, cz, camera);
        return light ? distance < FROM - SLACK : distance > FROM + SLACK;
    }

    private static double distance(int cx, int cy, int cz, Vec3 camera) {
        return Math.sqrt(camera.distanceToSqr((cx << 4) + 8, (cy << 4) + 8, (cz << 4) + 8));
    }
}
