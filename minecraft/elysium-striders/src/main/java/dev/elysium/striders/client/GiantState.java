package dev.elysium.striders.client;

import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;

final class GiantState extends LivingEntityRenderState {
    int seed;
    float build;
    /** Hitbox height before build, and the body's own movement on top of it: pixels and radians. */
    float height, lift, roll, pitch, walk;
    boolean saddled, cold;
    Identifier coat;
    /** Soles, in the model's pixels before the model is set on its feet: across (left is +), up from the animal's feet, back. */
    final float[][] soles = new float[4][3];
    /** How far along its step each foot is; 1 is down. */
    final float[] steps = new float[4];
}
