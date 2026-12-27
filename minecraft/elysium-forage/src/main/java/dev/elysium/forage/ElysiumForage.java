package dev.elysium.forage;

import dev.elysium.guide.Study;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.item.component.Consumables;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.consume_effects.ApplyStatusEffectsConsumeEffect;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

/**
 * Wild plants with a use that nobody tells you about. Some animals feed on them; a player who watches one do it through the
 * spyglass gets a line on its Field Guide page and the plant's recipe in the recipe book. The recipes work all along.
 * Ravens trade as well: {@link RavenGoal}.
 */
public final class ElysiumForage implements ModInitializer {
    public static final String ID = "elysium_forage";
    static final Logger LOG = LoggerFactory.getLogger(ID);
    /** One of Matcha's hearts: this much healing at Regeneration III. */
    private static final int HEART = 24;

    @Override
    public void onInitialize() {
        item("pinyon_cone", new Item.Properties());
        item("roasted_pinyon_nuts", food(Consumables.defaultFood().consumeSeconds(0.8f), 1, effect(MobEffects.REGENERATION, HEART, 2)));
        item("prickly_pear_jelly", food(Consumables.defaultDrink().consumeSeconds(1.6f), 2, effect(MobEffects.REGENERATION, 2 * HEART, 2),
                new MobEffectInstance(MobEffects.HEALTH_BOOST, 1800, 0, false, false, true)).usingConvertsTo(Items.GLASS_BOTTLE).stacksTo(16));
        // Slow, but it heals more than a mouthful of food.
        item("bark_tea", food(Consumables.defaultDrink().consumeSeconds(1.2f), 3, new MobEffectInstance(MobEffects.REGENERATION, 300, 0, false, false, true))
                .usingConvertsTo(Items.GLASS_BOTTLE).stacksTo(16));

        Gifts.load();
        RavenGoal.register();
        ServerLifecycleEvents.SERVER_STARTING.register(server -> { if (Plant.ALL.isEmpty()) Plant.load(); });
        ServerEntityEvents.ENTITY_LOAD.register((e, level) -> {
            if (e instanceof PathfinderMob mob && Plant.EATERS.contains(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType())))
                mob.getGoalSelector().addGoal(6, new BrowseGoal(mob));
        });
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            for (Identifier id : Plant.EATERS) BuiltInRegistries.ENTITY_TYPE.getOptional(id).ifPresent(t -> Study.witness(t, BrowseGoal::feeding));
        });
        Study.onLearned((player, study, part) -> {
            Plant plant = part == Study.DOING ? Plant.ALL.get(study.doing()) : null;
            if (plant == null) return;
            List<ResourceKey<Recipe<?>>> keys = new ArrayList<>();
            for (Identifier id : plant.recipes()) keys.add(ResourceKey.create(Registries.RECIPE, id));
            player.awardRecipesByKey(keys);
        });
        LootTableEvents.MODIFY_DROPS.register((table, context, drops) -> {
            BlockState state = context.getOptionalParameter(LootContextParams.BLOCK_STATE);
            if (state == null) return;
            for (Plant plant : Plant.ALL.values()) {
                if (plant.dropped() == null || !plant.blocks().contains(state.getBlock()) || drops.stream().anyMatch(d -> d.is(state.getBlock().asItem()))) continue;
                if (context.getRandom().nextFloat() < plant.chance()
                        && plant.grows(context.getLevel(), BlockPos.containing(context.getParameter(LootContextParams.ORIGIN))))
                    drops.add(new ItemStack(plant.dropped()));
            }
        });
        CommandRegistrationCallback.EVENT.register((dispatcher, access, side) -> dispatcher.register(Commands.literal("forage")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(c -> {
                    BrowseGoal.hungry = !BrowseGoal.hungry;
                    c.getSource().sendSuccess(() -> Component.literal(BrowseGoal.hungry ? "Animals feed whenever they can" : "Animals feed now and then"), false);
                    return 1;
                })));
    }

    /** Birds peck with the swing of an arm; the others only bend down. */
    static boolean pecks(Entity e) { return BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath().equals("turkey"); }

    private static MobEffectInstance effect(Holder<MobEffect> effect, int ticks, int level) {
        return new MobEffectInstance(effect, ticks, level, false, false, false);
    }

    /** Food the way Matcha has it: no hunger, a little healing, and red hearts on the label. */
    private static Item.Properties food(Consumable.Builder eating, int hearts, MobEffectInstance... effects) {
        return new Item.Properties()
                .component(DataComponents.CONSUMABLE, eating.onConsume(new ApplyStatusEffectsConsumeEffect(List.of(effects))).build())
                .component(DataComponents.LORE, new ItemLore(List.of(Component.literal("\ue030".repeat(hearts))
                        .withStyle(Style.EMPTY.withColor(net.minecraft.ChatFormatting.RED).withItalic(false)))));
    }

    private static void item(String name, Item.Properties properties) {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath(ID, name));
        Registry.register(BuiltInRegistries.ITEM, key, new Item(properties.setId(key)));
    }
}
