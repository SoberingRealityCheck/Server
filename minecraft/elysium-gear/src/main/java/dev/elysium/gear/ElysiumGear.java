package dev.elysium.gear;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.advancements.predicates.entity.EntityPredicate;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.ItemLore;
import java.util.stream.IntStream;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.SmithingTemplateItem;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.predicates.LootItemEntityPropertyCondition;
import net.minecraft.world.level.storage.loot.predicates.LootItemKilledByPlayerCondition;
import net.minecraft.world.level.storage.loot.predicates.LootItemRandomChanceWithEnchantedBonusCondition;

import java.util.List;
import java.util.function.Function;

/** Gear made from old world tech: two materials, a glider upgrade, a grappling hook and three enchantments. */
public final class ElysiumGear implements ModInitializer {
    public static final String ID = "elysium_gear";
    public static Item CARBON_FIBER, THINKING_MACHINE, GLIDER_TEMPLATE, GRAPPLING_HOOK;
    public static EntityType<GrappleHook> HOOK;
    private static final TagKey<EntityType<?>> ROBOTS = TagKey.create(Registries.ENTITY_TYPE,
            Identifier.fromNamespaceAndPath("elysium", "robot_enemies"));

    public static Identifier id(String path) { return Identifier.fromNamespaceAndPath(ID, path); }

    private static Item item(String name, Function<Item.Properties, Item> make, Item.Properties properties) {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id(name));
        return Registry.register(BuiltInRegistries.ITEM, key, make.apply(properties.setId(key)));
    }

    private static ItemLore lore(String key, int lines) {
        return new ItemLore(IntStream.rangeClosed(1, lines)
                .<Component>mapToObj(i -> Component.translatable(key + i).withStyle(ChatFormatting.GRAY)
                        .withStyle(s -> s.withItalic(false))).toList());
    }

    @Override
    public void onInitialize() {
        CARBON_FIBER = item("carbon_fiber", Item::new, new Item.Properties()
                .component(DataComponents.LORE, lore("item.elysium_gear.carbon_fiber.lore", 1)));
        THINKING_MACHINE = item("thinking_machine", Item::new, new Item.Properties().rarity(Rarity.RARE)
                .component(DataComponents.LORE, lore("item.elysium_gear.thinking_machine.lore", 1)));
        GLIDER_TEMPLATE = item("glider_upgrade_template", p -> new SmithingTemplateItem(
                        Component.translatable("item.elysium_gear.glider_upgrade_template.applies_to"),
                        Component.translatable("item.elysium_gear.glider_upgrade_template.ingredients"),
                        Component.translatable("item.elysium_gear.glider_upgrade_template.base_slot"),
                        Component.translatable("item.elysium_gear.glider_upgrade_template.addition_slot"),
                        List.of(), List.of(Identifier.withDefaultNamespace("container/slot/ingot")), p),
                new Item.Properties().rarity(Rarity.UNCOMMON));
        GRAPPLING_HOOK = item("grappling_hook", GrapplingHookItem::new,
                new Item.Properties().durability(400).repairable(CARBON_FIBER)
                        .component(DataComponents.LORE, lore("item.elysium_gear.grappling_hook.lore", 2)));

        ResourceKey<EntityType<?>> hook = ResourceKey.create(Registries.ENTITY_TYPE, id("hook"));
        HOOK = Registry.register(BuiltInRegistries.ENTITY_TYPE, hook,
                EntityType.Builder.<GrappleHook>of(GrappleHook::new, MobCategory.MISC).sized(0.25F, 0.25F)
                        .clientTrackingRange(6).updateInterval(2).noSave().noSummon().build(hook));

        PayloadTypeRegistry.serverboundPlay().register(ReleasePayload.TYPE, ReleasePayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(ReleasePayload.TYPE, (payload, context) -> context.player().level()
                .getEntities(HOOK, h -> h.owner() == context.player()).forEach(GrappleHook::discard));

        Enchantments.register();
        PatchUpRecipe.register();

        // downed robots give up some carbon fiber; thinking machines are only found in stashes
        LootTableEvents.MODIFY.register((key, table, source, registries) -> {
            if (!key.identifier().getPath().startsWith("entities/")) return;
            var types = registries.lookupOrThrow(Registries.ENTITY_TYPE);
            table.withPool(LootPool.lootPool()
                    .when(LootItemKilledByPlayerCondition.killedByPlayer())
                    .when(LootItemEntityPropertyCondition.hasProperties(LootContext.EntityTarget.THIS,
                            EntityPredicate.Builder.entity().of(types, ROBOTS)))
                    .when(LootItemRandomChanceWithEnchantedBonusCondition.randomChanceAndLootingBoost(registries, 0.25F, 0.05F))
                    .add(LootItem.lootTableItem(CARBON_FIBER)));
        });
    }
}
