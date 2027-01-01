package dev.elysium.kitchen;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.item.v1.DefaultItemComponentEvents;
import net.fabricmc.fabric.api.item.v1.FabricComponentMapBuilder;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.advancements.predicates.entity.EntityFlagsPredicate;
import net.minecraft.advancements.predicates.entity.EntityPredicate;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.item.component.Consumables;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.consume_effects.ConsumeEffect;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.functions.SetItemCountFunction;
import net.minecraft.world.level.storage.loot.functions.SmeltItemFunction;
import net.minecraft.world.level.storage.loot.predicates.LootItemEntityPropertyCondition;
import net.minecraft.world.level.storage.loot.providers.number.UniformGenerator;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Cooking with whatever grows and lives nearby: open recipes ({@link Method}) over one table of ingredients ({@link Larder}). */
public final class ElysiumKitchen implements ModInitializer {
    public static final String ID = "elysium_kitchen";
    static final Map<Method, Item> DISHES = new EnumMap<>(Method.class);
    static Item RAW_SKEWER, SNAKE, COOKED_SNAKE;
    static DataComponentType<ItemStackTemplate> BECOMES;

    @Override
    public void onInitialize() {
        Larder.load();
        Signature.load();
        Lessons.load();
        BECOMES = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, id("becomes"),
                DataComponentType.<ItemStackTemplate>builder().persistent(ItemStackTemplate.CODEC).networkSynchronized(ItemStackTemplate.STREAM_CODEC).build());
        for (Method m : Method.values()) {
            Item.Properties p = new Item.Properties().component(DataComponents.CONSUMABLE, Consumables.DEFAULT_FOOD);
            switch (m) {
                case STEW -> p.usingConvertsTo(Items.BOWL).stacksTo(16);
                case PRESERVE, TEA -> p.usingConvertsTo(Items.GLASS_BOTTLE).stacksTo(16);
                case SKEWER -> p.usingConvertsTo(Items.STICK);
                default -> {}
            }
            DISHES.put(m, item(m.id(), p, true));
        }
        RAW_SKEWER = item("raw_skewer", new Item.Properties(), false);
        SNAKE = item("snake_meat", new Item.Properties(), false);
        COOKED_SNAKE = item("cooked_snake_meat", new Item.Properties()
                .component(DataComponents.CONSUMABLE, Consumables.defaultFood().onConsume(Flavor.heal(4)).onConsume(Flavor.NIGHT_VISION.give(0, 10)).build())
                .component(DataComponents.LORE, new ItemLore(List.of(Flavor.hearts(4), Flavor.NIGHT_VISION.label(0, 10)))), false);
        Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, id("dish"), DishRecipe.SERIALIZER);
        Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, id("roast_campfire"), RoastRecipe.Campfire.SERIALIZER);
        Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, id("roast_oven"), RoastRecipe.Oven.SERIALIZER);
        Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, id("roast_smoker"), RoastRecipe.Smoker.SERIALIZER);

        // After elysium_food has given other mods' foods their hearts.
        Identifier late = id("taste");
        DefaultItemComponentEvents.MODIFY.addPhaseOrdering(Identifier.fromNamespaceAndPath("elysium_food", "last"), late);
        DefaultItemComponentEvents.MODIFY.register(late, context -> context.modify(i -> true, (components, item) -> {
            Identifier name = BuiltInRegistries.ITEM.getKey(item);
            Flavor taste = name.getNamespace().equals("minecraft") || name.getNamespace().equals(ID) ? null : Larder.taste(name);
            if (taste != null) season((FabricComponentMapBuilder) (Object) components, taste);
        }));

        LootTableEvents.MODIFY.register((key, table, source, registries) -> {
            switch (key.identifier().toString()) {
                case "naturalist:entities/snake" -> drop(table, SNAKE, 0, 1);
                case "minecraft:entities/goat" -> drop(table, Items.MUTTON, 1, 2);          // bighorn, mostly; the game's goats leave nothing
                default -> {}
            }
        });
        ServerLifecycleEvents.SERVER_STARTING.register(server -> Larder.server = server);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> { Larder.server = null; Lessons.forget(); });
        ServerTickEvents.END_SERVER_TICK.register(Lessons::tick);
    }

    /** The line that an ingredient's label lacks, or null. */
    public static Component untold(ItemStack stack) {
        Flavor flavor = Larder.untold(stack);
        return flavor == null ? null : flavor.title();
    }

    /** Ten seconds of its flavor for whoever eats it as it is, and the line on the label that gives it away to a cook. */
    private static void season(FabricComponentMapBuilder now, Flavor taste) {
        Consumable eaten = now.get(DataComponents.CONSUMABLE);
        ItemLore lore = now.getOrDefault(DataComponents.LORE, ItemLore.EMPTY);
        List<Component> lines = new ArrayList<>(lore.lines());
        if (eaten == null) {
            lines.addFirst(taste.label(0, 10));
            eaten = Consumables.defaultFood().consumeSeconds(0.8f).onConsume(taste.give(0, 10)).build();
        } else {
            if (eaten.onConsumeEffects().stream().anyMatch(e -> Flavor.of(e) != null)) return;
            List<ConsumeEffect> effects = new ArrayList<>(eaten.onConsumeEffects());
            effects.add(taste.give(0, 10));
            eaten = new Consumable(eaten.consumeSeconds(), eaten.animation(), eaten.sound(), eaten.hasConsumeParticles(), effects);
            lines.add(Math.min(1, lines.size()), taste.label(0, 10));
        }
        ((net.minecraft.core.component.DataComponentMap.Builder) (Object) now).set(DataComponents.CONSUMABLE, eaten);
        ((net.minecraft.core.component.DataComponentMap.Builder) (Object) now).set(DataComponents.LORE, new ItemLore(lines));
    }

    private static void drop(net.minecraft.world.level.storage.loot.LootTable.Builder table, ItemLike item, int least, int most) {
        table.withPool(LootPool.lootPool().add(LootItem.lootTableItem(item).apply(SetItemCountFunction.setCount(UniformGenerator.between(least, most)))
                .apply(SmeltItemFunction.smelted().when(LootItemEntityPropertyCondition.hasProperties(LootContext.EntityTarget.THIS, EntityPredicate.Builder.entity().flags(EntityFlagsPredicate.Builder.flags().setOnFire(true)))))));
    }

    private static Item item(String name, Item.Properties properties, boolean dish) {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id(name));
        return Registry.register(BuiltInRegistries.ITEM, key, dish ? new DishItem(properties.setId(key)) : new Item(properties.setId(key)));
    }

    static Identifier id(String path) { return Identifier.fromNamespaceAndPath(ID, path); }
}
