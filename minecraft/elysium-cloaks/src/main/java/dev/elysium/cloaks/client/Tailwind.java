package dev.elysium.cloaks.client;

import dev.elysium.cloaks.CloakItem;
import dev.elysium.cloaks.Cut;
import dev.elysium.cloaks.ElysiumCloaks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * The cape's effect: walking or running with the wind behind you is up to 15% faster. It never slows you. Worked out here
 * because only clients know the wind, and a client moves its own player.
 */
final class Tailwind {
    private static final Identifier ID = ElysiumCloaks.id("tailwind");
    private static final double MOST = 0.15;
    /** Wind in blocks a second that gives all of it. */
    private static final float FULL = 6;
    private static double now;

    private Tailwind() {}

    static void tick(Minecraft mc) {
        LocalPlayer p = mc.player;
        if (p == null || mc.isPaused()) return;
        double want = 0;
        if (CloakItem.worn(p) == Cut.CAPE && p.onGround() && !p.isInWater() && !p.isPassenger()) {
            Vec3 going = p.getDeltaMovement().horizontal();
            if (going.length() > 0.03) {
                going = going.normalize();
                Vector3f wind = LivingWind.at(mc.level, p.getX(), p.getY() + 1.2, p.getZ(), new Vector3f());
                want = MOST * Math.clamp((going.x * wind.x + going.z * wind.z) / FULL, 0, 1);
            }
        } else if (CloakItem.worn(p) == Cut.CAPE && !p.onGround()) {
            want = now;                                             // a jump keeps it
        }
        now += Math.clamp(want - now, -0.006, 0.004);
        AttributeInstance speed = p.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null) return;
        // the server's updates replace all modifiers, so it is put back each tick
        if (now > 0.002) speed.addOrUpdateTransientModifier(new AttributeModifier(ID, now, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        else speed.removeModifier(ID);
    }
}
