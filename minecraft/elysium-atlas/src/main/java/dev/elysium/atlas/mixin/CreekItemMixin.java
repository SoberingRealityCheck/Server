package dev.elysium.atlas.mixin;

import dev.elysium.atlas.Atlas;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Water barely slows a dropped item, so a long straight current would fling it downstream. Cap it at a drift. */
@Mixin(ItemEntity.class)
public class CreekItemMixin {
    private static final double MAX = 1.5 / 20;     // blocks per tick

    @Inject(method = "tick", at = @At("TAIL"))
    private void elysium_atlas$drift(CallbackInfo ci) {
        ItemEntity item = (ItemEntity) (Object) this;
        if (!Atlas.active() || !item.isInWater() || item.level().dimension() != Level.OVERWORLD) return;
        if (Atlas.get().creekFlow == null || Atlas.get().creekFlow.flow(item.getBlockX(), item.getBlockZ()) == null) return;
        Vec3 v = item.getDeltaMovement();
        double speed = Math.hypot(v.x, v.z);
        if (speed > MAX) item.setDeltaMovement(v.x * MAX / speed, v.y, v.z * MAX / speed);
    }
}
