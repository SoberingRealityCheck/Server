package dev.elysium.earth.mixin.compat.seasons.ecliptic;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(targets = "io.github.pirut.chunks3.client.CubeMesher$Snapshot")
public interface CubeSnapshotAccess {
    /** Sky tops of the 3 by 3 columns, or null where not known. */
    @Accessor("tops") int[][] elysium$tops();
}
