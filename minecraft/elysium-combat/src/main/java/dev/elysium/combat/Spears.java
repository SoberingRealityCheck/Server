package dev.elysium.combat;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** What a spear is, and what someone is doing with one. */
public final class Spears {
    /** Weapons that strike through plants. Bare hands and digging tools don't, so clearing grass stays as it was. */
    public static final TagKey<Item> REACHES_THROUGH_PLANTS =
            TagKey.create(Registries.ITEM, ElysiumCombat.id("reaches_through_plants"));

    private Spears() {}

    public static boolean is(ItemStack stack) {
        return stack.is(ItemTags.SPEARS) && stack.has(DataComponents.PIERCING_WEAPON) && stack.has(DataComponents.KINETIC_WEAPON);
    }

    public static boolean throwing(LivingEntity e) {
        return e instanceof Player && e.isUsingItem() && ((Throwing) e).elysium$throwing() && is(e.getUseItem());
    }

    /** Lowered for a charge. */
    public static boolean charging(LivingEntity e) {
        return e.isUsingItem() && !((Throwing) e).elysium$throwing() && is(e.getUseItem());
    }
}
