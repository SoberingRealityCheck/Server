package dev.elysium.gear.mixin;

import dev.elysium.gear.client.Lean;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import org.joml.Vector2f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Running on a wall tips the view away from it. The game's Damage Tilt setting turns this down or off too. */
@Mixin(Camera.class)
public class LeanCameraMixin {
    @ModifyArg(method = "setRotation", index = 2, at = @At(value = "INVOKE", target = "Lorg/joml/Quaternionf;rotationYXZ(FFF)Lorg/joml/Quaternionf;"))
    private float elysium$tip(float yaw, float pitch, float roll) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || client.getCameraEntity() != client.player || !client.options.getCameraType().isFirstPerson()) return roll;
        Vector2f lean = Lean.of(client.player.getId(), client.getDeltaTracker().getGameTimeDeltaPartialTick(true));
        if (lean == null) return roll;
        double turn = Math.PI - yaw, right = -Math.cos(turn) * lean.x - Math.sin(turn) * lean.y;
        return roll - (float) (right * Math.toRadians(Lean.VIEW) * client.options.damageTiltStrength().get());
    }
}
