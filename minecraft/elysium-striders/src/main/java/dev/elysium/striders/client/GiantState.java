package dev.elysium.striders.client;

import dev.elysium.striders.Finery;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;

final class GiantState extends LivingEntityRenderState {
    int seed;
    float build;
    /** Hitbox height before build, and the body's own movement on top of it: pixels and radians. */
    float height, lift, roll, pitch, walk;
    boolean saddled, cold, charmed;
    /** 1 molten, 0 cooled, and between the two while it cools. */
    float heat;
    /** Lanterns by the tip they hang from, null where none does, and ribbons by color. */
    final BlockModelRenderState[] lanterns = new BlockModelRenderState[Finery.LANTERNS];
    final int[] ribbons = new int[Finery.RIBBONS];
    int ribbonCount;
    Identifier coat;
    /** Soles, in the model's pixels before the model is set on its feet: across (left is +), up from the animal's feet, back. */
    final float[][] soles = new float[4][3];
    /** How far along its step each foot is; 1 is down. */
    final float[] steps = new float[4];
}
