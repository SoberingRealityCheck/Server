package dev.elysium.food;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.item.v1.DefaultItemComponentEvents;
import net.fabricmc.fabric.api.item.v1.FabricComponentMapBuilder;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.UseRemainder;
import net.minecraft.world.item.consume_effects.ApplyStatusEffectsConsumeEffect;
import net.minecraft.world.item.consume_effects.ConsumeEffect;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Matcha has no hunger: its foods heal and show hearts. It only rewrites vanilla foods, so this gives every other mod's food
 * the same treatment, by a rule on the food's own nutrition ({@link #halfHearts}). A mod added later needs nothing here.
 */
public final class ElysiumFood implements ModInitializer {
    private static final Logger LOG = LoggerFactory.getLogger("elysium_food");
    /** Matcha heals with Regeneration III, which gives half a heart every 12 ticks. */
    private static final int HALF_HEART = 12;
    /** Vanilla foods Matcha leaves alone and does not use as the base of an item of its own. */
    private static final Set<Item> VANILLA = Set.of(Items.HONEY_BOTTLE, Items.PUMPKIN_PIE, Items.RABBIT_STEW, Items.SUSPICIOUS_STEW);
    /** Raw, though neither of the signs in {@link #raw} shows it. */
    private static final Set<String> RAW = Set.of("naturalist:morsel");
    private record Mark(String icon, int color) {}
    /** Matcha's icon and color for an effect. */
    private static final Map<Holder<MobEffect>, Mark> MARKS = Map.of(
            MobEffects.REGENERATION, new Mark("\ue030", 0xe85e8f),
            MobEffects.HASTE, new Mark("\ue036", 0xffff55),
            MobEffects.STRENGTH, new Mark("\ue037", 0xe65f33),
            MobEffects.SPEED, new Mark("\ue022", 0x37cafb),
            MobEffects.RESISTANCE, new Mark("\ue03d", 0x5555ff),
            MobEffects.FIRE_RESISTANCE, new Mark("\ue014", 0xffaa00),
            MobEffects.NIGHT_VISION, new Mark("\ue015", 0x55ff55),
            MobEffects.WATER_BREATHING, new Mark("\ue001", 0x7ec9e7),
            MobEffects.POISON, new Mark("\ue03e", 0x48a53b),
            MobEffects.WEAKNESS, new Mark("\ue017", 0xb6a09a));

    @Override
    public void onInitialize() {
        // Last, so that foods other mods change here are seen as they end up.
        Identifier last = Identifier.fromNamespaceAndPath("elysium_food", "last");
        DefaultItemComponentEvents.MODIFY.addPhaseOrdering(Event.DEFAULT_PHASE, last);
        DefaultItemComponentEvents.MODIFY.register(last, context -> {
            Map<String, String> done = new TreeMap<>();
            context.modify(item -> true, (components, item) -> {
                Identifier id = BuiltInRegistries.ITEM.getKey(item);
                FabricComponentMapBuilder now = (FabricComponentMapBuilder) (Object) components;
                FoodProperties food = now.get(DataComponents.FOOD);
                Consumable eating = now.get(DataComponents.CONSUMABLE);
                if (food == null || eating == null || id.getNamespace().equals("minecraft") && !VANILLA.contains(item)) return;
                if (raw(id)) {
                    done.put(id.toString(), "raw");
                    return;
                }
                UseRemainder left = now.get(DataComponents.USE_REMAINDER);
                int healing = halfHearts(id, food, left != null && left.convertInto().item().value() == Items.BOWL);
                convert(components, food, eating, now.get(DataComponents.LORE), healing);
                done.put(id.toString(), healing / 2f + " hearts");
            });
            LOG.info("{} foods heal the way Matcha's do, {} are raw", done.values().stream().filter(d -> !d.equals("raw")).count(),
                    done.values().stream().filter("raw"::equals).count());
            if (Boolean.getBoolean("elysium.food.list")) done.forEach((id, d) -> LOG.info("food {}: {}", id, d));
        });
    }

    /** Matcha's raw meat and fish heal nothing until cooked. Raw is what has a cooked form, or is the animal itself. */
    private static boolean raw(Identifier id) {
        return RAW.contains(id.toString()) || BuiltInRegistries.ITEM.containsKey(id.withPrefix("cooked_")) || BuiltInRegistries.ENTITY_TYPE.containsKey(id);
    }

    /**
     * Fitted to what Matcha gives the vanilla foods. Fruit and other raw plants: half their nutrition (apple 1 heart, berries half
     * a heart). Cooked food, told by its name or by how filling it is: one less than its nutrition, up to 2 hearts (bread, any
     * meat). A meal in a bowl: all of its nutrition.
     */
    static int halfHearts(Identifier id, FoodProperties food, boolean bowl) {
        int nutrition = food.nutrition();
        boolean cooked = id.getPath().startsWith("cooked_") || food.saturation() >= 4.5f;
        return Math.max(1, bowl ? nutrition : cooked ? Math.min(4, nutrition - 1) : nutrition / 2);
    }

    private static void convert(DataComponentMap.Builder components, FoodProperties food, Consumable eating, ItemLore lore, int healing) {
        List<ConsumeEffect> effects = new ArrayList<>();
        effects.add(new ApplyStatusEffectsConsumeEffect(new MobEffectInstance(MobEffects.REGENERATION, healing * HALF_HEART, 2, false, false, false)));
        effects.addAll(eating.onConsumeEffects());
        components.set(DataComponents.CONSUMABLE, new Consumable(eating.consumeSeconds(), eating.animation(), eating.sound(), eating.hasConsumeParticles(), effects));
        // Still a food, because tamed animals heal by its nutrition; Matcha's own loop keeps a player's hunger where it is.
        components.set(DataComponents.FOOD, new FoodProperties(food.nutrition(), 0, true));

        List<Component> lines = new ArrayList<>();
        lines.add(line(Component.literal("\ue030".repeat(healing / 2) + "\ue032".repeat(healing % 2)), 0xff5555));
        for (ConsumeEffect effect : eating.onConsumeEffects())
            if (effect instanceof ApplyStatusEffectsConsumeEffect applied)
                for (MobEffectInstance e : applied.effects())
                    if (MARKS.containsKey(e.getEffect()) && e.getAmplifier() == 0)
                        lines.add(line(Component.literal(MARKS.get(e.getEffect()).icon() + String.format(" %d:%02d", e.getDuration() / 1200, e.getDuration() / 20 % 60)), MARKS.get(e.getEffect()).color()));
        if (lore != null) lines.addAll(lore.lines());
        components.set(DataComponents.LORE, new ItemLore(lines));
    }

    private static Component line(MutableComponent text, int color) {
        return text.withStyle(Style.EMPTY.withColor(TextColor.fromRgb(color)).withItalic(false));
    }
}
