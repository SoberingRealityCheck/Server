package dev.elysium.earth.compat;

import net.minecraft.world.phys.shapes.VoxelShape;

/** Two shapes joined lately and what came of it. Shapes never change, so any thread may use another's. */
public record JoinedShapes(VoxelShape first, VoxelShape second, VoxelShape joined) {
    private static final JoinedShapes[] LATELY = new JoinedShapes[1 << 13];

    private static int slot(VoxelShape first, VoxelShape second) {
        int hash = (System.identityHashCode(first) * 31 + System.identityHashCode(second)) * 0x9E3779B9;
        return hash >>> 19;
    }

    public static JoinedShapes of(VoxelShape first, VoxelShape second) {
        JoinedShapes at = LATELY[slot(first, second)];
        return at != null && at.first == first && at.second == second ? at : null;
    }

    public static void keep(VoxelShape first, VoxelShape second, VoxelShape joined) {
        LATELY[slot(first, second)] = new JoinedShapes(first, second, joined);
    }
}
