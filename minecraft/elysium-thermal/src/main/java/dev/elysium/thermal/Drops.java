package dev.elysium.thermal;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.advancements.predicates.entity.EntityPredicate;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.functions.EnchantedCountIncreaseFunction;
import net.minecraft.world.level.storage.loot.functions.SetItemCountFunction;
import net.minecraft.world.level.storage.loot.predicates.LootItemEntityPropertyCondition;
import net.minecraft.world.level.storage.loot.predicates.LootItemKilledByPlayerCondition;
import net.minecraft.world.level.storage.loot.predicates.LootItemRandomChanceWithEnchantedBonusCondition;
import net.minecraft.world.level.storage.loot.providers.number.UniformGenerator;

/**
 * Cores drop from robot enemies only: anything in the shared elysium:robot_enemies tag, when a
 * player kills it. 35% of the time, 1 or 2; Looting raises both, like blaze rods.
 */
final class Drops {
    static void register(Event<LootTableEvents.Modify> event, TagKey<EntityType<?>> robots) {
        event.register((key, table, source, registries) -> {
            if (!key.identifier().getPath().startsWith("entities/")) return;
            var types = registries.lookupOrThrow(Registries.ENTITY_TYPE);
            table.withPool(LootPool.lootPool()
                    .when(LootItemKilledByPlayerCondition.killedByPlayer())
                    .when(LootItemEntityPropertyCondition.hasProperties(LootContext.EntityTarget.THIS,
                            EntityPredicate.Builder.entity().of(types, robots)))
                    .when(LootItemRandomChanceWithEnchantedBonusCondition.randomChanceAndLootingBoost(registries, 0.35F, 0.08F))
                    .add(LootItem.lootTableItem(ElysiumThermal.CORE)
                            .apply(SetItemCountFunction.setCount(UniformGenerator.between(1.0F, 2.0F)))
                            .apply(EnchantedCountIncreaseFunction.lootingMultiplier(registries,
                                    UniformGenerator.between(0.0F, 1.0F)))));
        });
    }
}
