package dev.elysium.pottery;

import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;

public final class PotItem extends BlockItem {
    /** Where on the block below the pot is being put, while it is. Client and server run on threads of their own. */
    private static final ThreadLocal<Vec3> SPOT = new ThreadLocal<>();

    public PotItem(Block block, Properties p) { super(block, p); }

    static Vec3 spot() { return SPOT.get(); }

    @Override public InteractionResult place(BlockPlaceContext c) {
        SPOT.set(c.getClickLocation());
        try { return super.place(c); } finally { SPOT.remove(); }
    }
}
