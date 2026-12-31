package dev.elysium.walkers.mixin;

import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Somebody who left the game while seated aboard a moving structure (a mech, an airship) could never join that world again. Their seat is at the
 * structure's own far-off coordinates, and the structure isn't loaded yet when they join, so sitting down put them out there. The server then
 * told their client to forget the chunks there, which Sable's client refuses: "Network Protocol Error". Sable itself drops the saved seat and
 * sets the player down where it was; its port to this Minecraft version lost that step. The seat or minecart still loads, only without its rider.
 */
@Mixin(ServerPlayer.class)
abstract class RejoinAboardMixin {
    @Inject(method = "loadAndSpawnParentVehicle", at = @At("HEAD"), cancellable = true)
    private void elysium$standWhereTheySat(ValueInput saved, CallbackInfo ci) {
        ValueInput vehicle = saved.child("RootVehicle").map(root -> root.childOrEmpty("Entity")).orElse(null);
        if (vehicle == null) return;
        ServerLevel level = ((ServerPlayer) (Object) this).level();
        SubLevelContainer structures = SubLevelContainer.getContainer(level);
        Vec3 at = vehicle.read("Pos", Vec3.CODEC).orElse(null);
        if (at == null || structures == null || !structures.inBounds(new ChunkPos((int) Math.floor(at.x) >> 4, (int) Math.floor(at.z) >> 4))) return;
        EntityType.loadEntityRecursive(vehicle, level, EntitySpawnReason.LOAD, e -> level.addWithUUID(e) ? e : null);
        ci.cancel();
    }
}
