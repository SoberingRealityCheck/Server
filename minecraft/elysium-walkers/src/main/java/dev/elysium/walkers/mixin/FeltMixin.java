package dev.elysium.walkers.mixin;

import dev.elysium.walkers.Felt;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.physics.force.*;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import it.unimi.dsi.fastutil.objects.Object2ObjectMap;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Sable gathers every force on a body before it applies them: this is where a walker feels what lifts it. */
@Mixin(value = ServerSubLevel.class, remap = false)
abstract class FeltMixin implements Felt {
    @Shadow(remap = false) private Object2ObjectMap<ForceGroup, QueuedForceGroup> queuedForceGroups;
    @Unique private boolean elysium_walkers$asked;
    @Unique private double elysium_walkers$up;

    @Inject(method = "applyQueuedForces", at = @At("HEAD"), remap = false)
    private void elysium_walkers$feel(SubLevelPhysicsSystem physics, RigidBodyHandle handle, double dt, CallbackInfo done) {
        if (!elysium_walkers$asked || queuedForceGroups == null) return;
        Vector3d all = new Vector3d();
        for (QueuedForceGroup group : queuedForceGroups.values()) all.add(group.getForceTotal().getLocalForce());
        elysium_walkers$up += ((ServerSubLevel) (Object) this).logicalPose().orientation().transform(all).y;
    }

    @Override public double elysium_walkers$lift() {
        double up = elysium_walkers$up;
        elysium_walkers$asked = true;
        elysium_walkers$up = 0;
        return up;
    }
}
