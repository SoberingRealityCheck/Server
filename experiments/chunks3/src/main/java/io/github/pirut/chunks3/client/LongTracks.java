package io.github.pirut.chunks3.client;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Map;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;

/**
 * Create draws a curved track from the block at one of its ends, and builds all its vertices anew each frame. It says it may
 * show while that block is out of view, so every curve of a subway was built, behind the camera too: a quarter to two fifths
 * of the render thread's Java time under a city. One wholly out of view is left out where no sky reaches it; under
 * the sky it may still cast a shadow into view. {@code -Dchunks3.tracks.all=true} builds them all again.
 */
final class LongTracks {
    private LongTracks() {}

    private static final boolean ALL = Boolean.getBoolean("chunks3.tracks.all");
    private static Class<?> tracks;
    private static MethodHandle connections, bounds;
    private static boolean asked;

    static boolean unseen(BlockEntity entity, BlockPos pos, Frustum frustum, CubeRenderer cubes) {
        if (ALL) return false;
        if (!asked) find();
        if (tracks == null || !tracks.isInstance(entity)) return false;
        if (cubes.light(pos, LightLayer.SKY) != 0) return false; // lit, or not known yet
        try {
            for (Object curve : ((Map<?, ?>) connections.invoke(entity)).values()) {
                AABB box = (AABB) bounds.invoke(curve);
                if (box == null || !box.inflate(4).contains(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) || frustum.isVisible(box.inflate(2)) || !dark(box, cubes)) return false;
            }
            return true;
        } catch (Throwable changed) {
            tracks = null; // another version of Create: draw all of them
            return false;
        }
    }

    /** Whether no sky reaches the far corners either, as a line may climb out of the ground. */
    private static boolean dark(AABB box, CubeRenderer cubes) {
        for (int n = 0; n < 2; n++) {
            BlockPos end = BlockPos.containing(n == 0 ? box.minX : box.maxX, box.maxY, n == 0 ? box.minZ : box.maxZ);
            if (cubes.light(end, LightLayer.SKY) > 0) return false;
        }
        return true;
    }

    private static void find() {
        asked = true;
        try {
            ClassLoader from = LongTracks.class.getClassLoader();
            Class<?> block = Class.forName("com.zurrtum.create.content.trains.track.TrackBlockEntity", false, from), curve = Class.forName("com.zurrtum.create.content.trains.track.BezierConnection", false, from);
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            connections = lookup.findVirtual(block, "getConnections", MethodType.methodType(Map.class));
            bounds = lookup.findVirtual(curve, "getBounds", MethodType.methodType(AABB.class));
            tracks = block;
        } catch (ReflectiveOperationException | LinkageError without) {
            tracks = null;
        }
    }
}
