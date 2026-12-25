package dev.elysium.sentry.client;

import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.phys.Vec3;

public class DroneState extends LivingEntityRenderState {
    int look;
    boolean charging;
    /** This frame's searchlight (null by day). */
    Searchlight.Frame light;
    /** Per gun pod: its angles against the leaning body, in radians. */
    final float[] gunYaw = new float[2], gunPitch = new float[2];
    /** The body's lean in degrees: right side down, and nose down. */
    float bank, tilt;
    /** The eye's angles against the leaning body, in radians. */
    float headYaw, headPitch;
    /** Ticks since it began to take aim. */
    int charged;
    /** Per gun: the true way its barrel points, and where its beam starts (from the entity) and how far it runs. */
    final float[] beamYaw = new float[2], beamPitch = new float[2], beamLength = new float[2];
    final Vec3[] beamFrom = {Vec3.ZERO, Vec3.ZERO};
}
