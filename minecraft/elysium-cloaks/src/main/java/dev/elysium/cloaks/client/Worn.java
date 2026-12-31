package dev.elysium.cloaks.client;

import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3f;

/** What the back slot adds to a player's render state. */
public interface Worn {
    Back elysium$back();

    final class Back {
        public ItemStack stack = ItemStack.EMPTY;
        /** The cloth as it hangs this frame, or null. */
        Cloth.Frame cloth;
        int color;
        /** A folded glider. */
        final ItemStackRenderState folded = new ItemStackRenderState();
        final Vector3f breeze = new Vector3f();
    }
}
