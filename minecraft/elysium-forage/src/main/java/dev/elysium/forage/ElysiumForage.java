package dev.elysium.forage;

import dev.elysium.guide.Study;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.ChatFormatting;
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
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.item.component.Consumables;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.consume_effects.ApplyStatusEffectsConsumeEffect;
import net.minecraft.world.item.consume_effects.RemoveStatusEffectsConsumeEffect;
import net.minecraft.sounds.SoundEvents;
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
 * Shears cut those plants' useful parts, by species: {@link Harvest}. Ravens trade as well: {@link RavenGoal}.
 */
public final class ElysiumForage implements ModInitializer {
    public static final String ID = "elysium_forage";
    static final Logger LOG = LoggerFactory.getLogger(ID);
    /** One of Matcha's hearts: this much healing at Regeneration III. */
    private static final int HEART = 24;
    /** What a tea of sage drives out: the effects of Matcha's tag matcha:harmful that an animal or a swamp can give. */
    private static final List<Holder<MobEffect>> HARMFUL = List.of(MobEffects.POISON, MobEffects.WEAKNESS, MobEffects.SLOWNESS, MobEffects.MINING_FATIGUE,
            MobEffects.NAUSEA, MobEffects.BLINDNESS, MobEffects.DARKNESS, MobEffects.WITHER, MobEffects.INFESTED, MobEffects.OOZING, MobEffects.WEAVING);

    @Override
    public void onInitialize() {
        item("pinyon_cone", new Item.Properties());
        item("roasted_pinyon_nuts", food(Consumables.defaultFood().consumeSeconds(0.8f), 1, effect(MobEffects.REGENERATION, HEART, 2)));
        item("prickly_pear_jelly", food(Consumables.defaultDrink().consumeSeconds(1.6f), 2, effect(MobEffects.REGENERATION, 2 * HEART, 2),
                new MobEffectInstance(MobEffects.HEALTH_BOOST, 1800, 0, false, false, true)).usingConvertsTo(Items.GLASS_BOTTLE).craftRemainder(Items.GLASS_BOTTLE).stacksTo(16)
                .component(DataComponents.LORE, new ItemLore(List.of(hearts(2), Component.literal("\ue030\ue030 (1:30)").withStyle(Style.EMPTY.withColor(0xaaaaaa).withItalic(false))))));
        // Slow, but it heals more than a mouthful of food.
        item("bark_tea", food(Consumables.defaultDrink().consumeSeconds(1.2f), 3, new MobEffectInstance(MobEffects.REGENERATION, 300, 0, false, false, true))
                .usingConvertsTo(Items.GLASS_BOTTLE).craftRemainder(Items.GLASS_BOTTLE).stacksTo(16));

        item("tea_leaves", new Item.Properties());
        item("aromatic_sprig", new Item.Properties());
        item("medicine_root", new Item.Properties());
        item("cooling_pulp", new Item.Properties());
        item("fern_spores", new Item.Properties());
        item("wild_berries", food(Consumables.defaultFood().consumeSeconds(1.6f), 0, effect(MobEffects.REGENERATION, HEART / 2, 2)));
        item("juniper_berries", new Item.Properties());
        item("wild_grain", new Item.Properties());
        item("wild_petals", new Item.Properties());
        brew("trail_tea", MobEffects.SPEED, "speed", 180);
        brew("root_tea", MobEffects.RESISTANCE, "resistance", 120);
        brew("berry_tea", MobEffects.NIGHT_VISION, "night_vision", 180);
        brew("cooling_draught", MobEffects.FIRE_RESISTANCE, "fire_resistance", 90);
        brew("fernseed_tea", MobEffects.INVISIBILITY, "invisibility", 60);
        item("sage_tea", drink(Consumables.defaultDrink().consumeSeconds(1.2f)
                .onConsume(new RemoveStatusEffectsConsumeEffect(HolderSet.direct(HARMFUL)))
                .onConsume(new ApplyStatusEffectsConsumeEffect(List.of(effect(MobEffects.REGENERATION, 2 * HEART, 2)))),
                hearts(2), Component.translatable("desc.kleispack.cleanses_maleffect").withStyle(Style.EMPTY.withColor(ChatFormatting.GRAY).withItalic(false))));
        // Held to the mouth like a horn: a breath through a reed, a breath into a handful of down.
        item("hollow_reed", new Item.Properties()
                .component(DataComponents.CONSUMABLE, Consumable.builder().consumeSeconds(1).animation(ItemUseAnimation.TOOT_HORN).sound(sound(SoundEvents.BUBBLE_POP)).hasConsumeParticles(false)
                        .onConsume(new ApplyStatusEffectsConsumeEffect(List.of(new MobEffectInstance(MobEffects.WATER_BREATHING, 900, 0, false, false, true)))).build()));
        item("plant_down", new Item.Properties()
                .component(DataComponents.CONSUMABLE, Consumable.builder().consumeSeconds(0.4f).animation(ItemUseAnimation.TOOT_HORN).sound(sound(SoundEvents.BREEZE_IDLE_AIR)).hasConsumeParticles(true)
                        .onConsume(new ApplyStatusEffectsConsumeEffect(List.of(new MobEffectInstance(MobEffects.SLOW_FALLING, 160, 0, false, false, true)))).build()));

        Harvest.register();
        Gifts.load();
        RavenGoal.register();
        ServerLifecycleEvents.SERVER_STARTING.register(server -> {
            if (!Plant.ALL.isEmpty()) return;
            Harvest.load();
            Plant.load();
        });
        ServerEntityEvents.ENTITY_LOAD.register((e, level) -> {
            if (e instanceof PathfinderMob mob && Plant.EATERS.contains(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType())))
                mob.getGoalSelector().addGoal(6, new BrowseGoal(mob));
        });
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            for (Identifier id : Plant.EATERS) BuiltInRegistries.ENTITY_TYPE.getOptional(id).ifPresent(t -> Study.feeds(t, BrowseGoal::meal));
        });
        Study.onLearned((player, study, part) -> {
            Plant plant = Plant.ALL.get(study.plant(part));
            if (plant == null) return;
            List<ResourceKey<Recipe<?>>> keys = new ArrayList<>();
            for (Identifier id : plant.recipes()) keys.add(ResourceKey.create(Registries.RECIPE, id));
            player.awardRecipesByKey(keys);
        });
        LootTableEvents.MODIFY_DROPS.register((table, context, drops) -> {
            BlockState state = context.getOptionalParameter(LootContextParams.BLOCK_STATE);
            // Without a place the plant was only picked, and still stands.
            var origin = context.getOptionalParameter(LootContextParams.ORIGIN);
            if (state == null || origin == null) return;
            for (Plant plant : Plant.ALL.values()) {
                if (plant.dropped() == null || !plant.blocks().contains(state.getBlock()) || drops.stream().anyMatch(d -> d.is(state.getBlock().asItem()))) continue;
                if (context.getRandom().nextFloat() < plant.chance()
                        && plant.grows(context.getLevel(), BlockPos.containing(origin), state.getBlock()))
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
                .component(DataComponents.LORE, new ItemLore(List.of(hearts(hearts))));
    }

    /** Matcha's red hearts; none is half a heart. */
    private static Component hearts(int n) {
        return Component.literal(n == 0 ? "\ue032" : "\ue030".repeat(n)).withStyle(Style.EMPTY.withColor(ChatFormatting.RED).withItalic(false));
    }

    private static Item.Properties drink(Consumable.Builder drinking, Component... label) {
        return new Item.Properties().component(DataComponents.CONSUMABLE, drinking.build()).component(DataComponents.LORE, new ItemLore(List.of(label)))
                .usingConvertsTo(Items.GLASS_BOTTLE).craftRemainder(Items.GLASS_BOTTLE).stacksTo(16);
    }

    private static Holder<net.minecraft.sounds.SoundEvent> sound(net.minecraft.sounds.SoundEvent s) { return BuiltInRegistries.SOUND_EVENT.wrapAsHolder(s); }

    /** A tea with one effect, labelled in Matcha's words. */
    private static void brew(String name, Holder<MobEffect> effect, String word, int seconds) {
        item(name, drink(Consumables.defaultDrink().consumeSeconds(1.2f)
                .onConsume(new ApplyStatusEffectsConsumeEffect(List.of(new MobEffectInstance(effect, seconds * 20, 0, false, false, true)))),
                Component.translatable("effect.kleispack." + word, String.format("%d:%02d", seconds / 60, seconds % 60))
                        .withStyle(Style.EMPTY.withColor(effect.value().getColor()).withItalic(false))));
    }

    private static void item(String name, Item.Properties properties) {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath(ID, name));
        Registry.register(BuiltInRegistries.ITEM, key, new Item(properties.setId(key)));
    }
}
