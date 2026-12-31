package dev.elysium.combat;

import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.AttackRange;
import net.minecraft.world.item.component.ItemAttributeModifiers;

/**
 * How hard and fast a player jabs: as hard as Matcha's sword of the same metal, at three quarters of its speed.
 * It is laid on the player, not the item. Spears made earlier get it too, and mobs with spears stay as they were.
 */
public final class Jab {
    public record Stats(double damage, double speed) {}

    /** By item model, which is how Matcha tells its alloys apart. Iron and diamond swords swing 1.6 times a second. */
    private static final Map<String, Stats> STATS = Map.ofEntries(
            Map.entry("wooden_spear", new Stats(4, 1.2)), Map.entry("golden_spear", new Stats(4, 1.2)),
            Map.entry("stone_spear", new Stats(5, 1.2)), Map.entry("copper_spear", new Stats(5, 1.2)),
            Map.entry("iron_spear", new Stats(6, 1.2)), Map.entry("steel_spear", new Stats(6, 1.05)),
            Map.entry("shakudo_spear", new Stats(6, 1.2)), Map.entry("hepatizon_spear", new Stats(6, 1.43)),
            Map.entry("diamond_spear", new Stats(7, 1.2)), Map.entry("electrum_spear", new Stats(7, 1.43)),
            Map.entry("netherite_spear", new Stats(8, 1.2)),
            // halberds: as heavy as Matcha's claymores (steel 8 at 0.7, adamant 9 at 1). The same figures are in tools/halberds.py
            Map.entry("shakudo_halberd", new Stats(8, 0.8)), Map.entry("hepatizon_halberd", new Stats(8, 0.9)),
            Map.entry("electrum_halberd", new Stats(9, 0.9)));

    private static final Identifier DAMAGE = ElysiumCombat.id("jab_damage"), SPEED = ElysiumCombat.id("jab_speed");

    private Jab() {}

    static void register() {
        ServerEntityEvents.EQUIPMENT_CHANGE.register((entity, slot, before, now) -> {
            if (slot == EquipmentSlot.MAINHAND && entity instanceof Player p) hold(p, now);
        });
    }

    private static void hold(Player p, ItemStack stack) {
        Stats s = Spears.is(stack) ? of(stack) : null;
        lay(p, Attributes.ATTACK_DAMAGE, DAMAGE, s == null ? 0 : s.damage - own(stack, Attributes.ATTACK_DAMAGE, 1));
        lay(p, Attributes.ATTACK_SPEED, SPEED, s == null ? 0 : s.speed - own(stack, Attributes.ATTACK_SPEED, 4));
    }

    private static void lay(Player p, Holder<Attribute> what, Identifier id, double much) {
        AttributeInstance on = p.getAttribute(what);
        if (on == null) return;
        on.removeModifier(id);
        if (much != 0) on.addTransientModifier(new AttributeModifier(id, much, AttributeModifier.Operation.ADD_VALUE));
    }

    /** The figure for a player with nothing else on them. */
    private static double own(ItemStack stack, Holder<Attribute> what, double base) {
        double sum = base;
        for (ItemAttributeModifiers.Entry e : stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY).modifiers()) {
            if (e.attribute().equals(what) && e.slot().test(EquipmentSlot.MAINHAND)
                    && e.modifier().operation() == AttributeModifier.Operation.ADD_VALUE) sum += e.modifier().amount();
        }
        return sum;
    }

    public static Stats of(ItemStack stack) {
        Identifier model = stack.get(DataComponents.ITEM_MODEL);
        Stats s = model == null ? null : STATS.get(model.getPath());
        // a spear from somewhere else: about what the others gain
        return s != null ? s : new Stats(own(stack, Attributes.ATTACK_DAMAGE, 1) + 3, Math.clamp(own(stack, Attributes.ATTACK_SPEED, 4), 1.05, 1.43));
    }

    /** A jab reaches from the player's face outwards; the item says from two blocks. Its far end stays. */
    public static AttackRange range(AttackRange r) {
        return new AttackRange(0, r.maxReach(), 0, r.maxCreativeReach(), r.hitboxMargin(), r.mobFactor());
    }
}
