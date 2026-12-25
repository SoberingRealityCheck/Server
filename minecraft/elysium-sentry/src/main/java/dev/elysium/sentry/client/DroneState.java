package dev.elysium.sentry.client;

import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;

public class DroneState extends LivingEntityRenderState {
    int look;
    boolean charging;
    /** Tilt of the eye in degrees at night, and this frame's searchlight (null by day). */
    float eyeTilt, eyeTurn;
    Searchlight.Frame light;
    /** Per gun pod (right, left): where its target is, relative to the body, in radians. */
    final float[] gunYaw = new float[2], gunPitch = new float[2];
}
