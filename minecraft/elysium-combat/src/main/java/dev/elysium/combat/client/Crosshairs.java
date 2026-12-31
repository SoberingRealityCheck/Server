package dev.elysium.combat.client;

import dev.elysium.combat.ElysiumCombat;
import dev.elysium.combat.Spears;
import mod.crend.dynamiccrosshairapi.DynamicCrosshairApi;
import mod.crend.dynamiccrosshairapi.crosshair.Crosshair;
import mod.crend.dynamiccrosshairapi.crosshair.CrosshairContext;
import mod.crend.dynamiccrosshairapi.interaction.InteractionType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;

/** Tells Dynamic Crosshair what our attacks reach. Only loaded when that mod is there. */
public final class Crosshairs implements DynamicCrosshairApi {
    private Entity last;

    @Override public String getNamespace() { return ElysiumCombat.ID; }
    @Override public boolean forceCheck() { return true; }

    /** Mobs move and plants don't: look again whenever the answer has changed, even with the player standing still. */
    @Override
    public boolean forceInvalidate(CrosshairContext context) {
        Entity now = Aim.special(Minecraft.getInstance());
        boolean changed = now != last;
        last = now;
        return changed;
    }

    @Override
    public Crosshair computeFromItem(CrosshairContext context) {
        ItemStack held = context.getItemStack();
        LocalPlayer p = context.getPlayer();
        boolean spear = Spears.is(held);
        if (spear && p.isUsingItem() && p.getUsedItemHand() == context.getHand()) return new Crosshair(InteractionType.MELEE_WEAPON);
        if (!context.isMainHand()) return null;
        boolean hit = Aim.special(Minecraft.getInstance()) != null;
        if (!spear) return hit ? new Crosshair(InteractionType.TARGET_ENTITY) : null;
        return new Crosshair(hit ? InteractionType.TARGET_ENTITY : InteractionType.MELEE_WEAPON);
    }
}
