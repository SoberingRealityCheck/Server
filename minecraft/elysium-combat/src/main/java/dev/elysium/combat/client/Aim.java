package dev.elysium.combat.client;

import dev.elysium.combat.Spears;
import dev.elysium.combat.Strike;
import java.util.Comparator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/** What an attack made now would hit, for the click and for the crosshair. */
public final class Aim {
    private Aim() {}

    public static EntityHitResult behindPlants(Minecraft client) {
        LocalPlayer p = client.player;
        if (p == null || client.hitResult == null || client.getCameraEntity() != p) return null;
        return Strike.behindPlants(p, client.hitResult, 1);
    }

    /** The nearest thing in the way of the blow; null when it would hit nothing, or nothing out of the ordinary is in play. */
    public static Entity special(Minecraft client) {
        LocalPlayer p = client.player;
        if (p == null || client.level == null || p.isUsingItem()) return null;
        if (!Spears.is(p.getMainHandItem())) {
            EntityHitResult hit = behindPlants(client);
            return hit == null ? null : hit.getEntity();
        }
        Vec3 eye = p.getEyePosition();
        return Strike.spear(p, p.getAttackRangeWith(p.getMainHandItem())).stream().filter(h -> h.getEntity() instanceof LivingEntity || h.getEntity().isAttackable())
                .min(Comparator.comparingDouble(h -> eye.distanceToSqr(h.getLocation()))).map(EntityHitResult::getEntity).orElse(null);
    }
}
