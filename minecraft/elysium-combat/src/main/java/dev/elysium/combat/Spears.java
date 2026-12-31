package dev.elysium.combat;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/** What a spear is, and what someone is doing with one. */
public final class Spears {
    /** Weapons that strike through plants. Bare hands and digging tools don't, so clearing grass stays as it was. */
    public static final TagKey<Item> REACHES_THROUGH_PLANTS =
            TagKey.create(Registries.ITEM, ElysiumCombat.id("reaches_through_plants"));

    private Spears() {}

    public static boolean is(ItemStack stack) {
        return stack.is(ItemTags.SPEARS) && stack.has(DataComponents.PIERCING_WEAPON) && stack.has(DataComponents.KINETIC_WEAPON);
    }

    /** An axe on a spear's shaft: a heavy stab, and now and then a sweep all the way round ({@link Sweep}). */
    public static boolean halberd(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data != null && is(stack) && data.copyTag().getBooleanOr(ElysiumCombat.ID + ":halberd", false);
    }

    /** Lowered for a charge. */
    public static boolean charging(LivingEntity e) {
        return e.isUsingItem() && is(e.getUseItem());
    }
}
