package dev.elysium.kitchen;

import net.minecraft.world.item.Item;

/** Every dish of one way of cooking is the same item; what went in is written into its components ({@link Method#make}). */
final class DishItem extends Item {
    DishItem(Properties properties) { super(properties); }
}
