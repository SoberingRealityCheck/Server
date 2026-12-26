package io.github.pirut.chunks3.client;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;

/** The real positions of blocks being broken, by the key vanilla files their cracks under (see CubicDestroyProgressMixin). */
public interface CrackPositions {
    @Nullable BlockPos chunks3$crackPosition(long key);
}
