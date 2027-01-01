package dev.elysium.wings;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.equipment.Equippable;

import java.util.stream.IntStream;

/** Elytra with four wings. They glide as elytra do, and hover. */
public final class ElysiumWings implements ModInitializer {
    public static final String ID = "elysium_wings";
    private static final int LORE_LINES = 3;
    public static Item WINGS;
    public static SoundEvent HUM;
    /** Set while a player hovers, so that others see it: the game tells nobody else who is flying. */
    public static AttachmentType<Boolean> HOVERING;

    public static Identifier id(String path) { return Identifier.fromNamespaceAndPath(ID, path); }

    @Override
    public void onInitialize() {
        HOVERING = AttachmentRegistry.create(id("hovering"), b -> b.syncWith(ByteBufCodecs.BOOL.cast(), AttachmentSyncPredicate.all()));
        HUM = Registry.register(BuiltInRegistries.SOUND_EVENT, id("hum"), SoundEvent.createVariableRangeEvent(id("hum")));
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id("hover_elytra"));
        WINGS = Registry.register(BuiltInRegistries.ITEM, key, new Item(new Item.Properties().setId(key).stacksTo(1).rarity(Rarity.EPIC)
                .component(DataComponents.GLIDER, Unit.INSTANCE)
                // no durability: nothing about them runs out. The chest slot, like any elytra, so the back slot takes them too
                .component(DataComponents.EQUIPPABLE, Equippable.builder(EquipmentSlot.CHEST)
                        .setEquipSound(SoundEvents.ARMOR_EQUIP_ELYTRA).setDamageOnHurt(false).build())
                .component(DataComponents.LORE, new ItemLore(IntStream.rangeClosed(1, LORE_LINES)
                        .<Component>mapToObj(i -> Component.translatable("item.elysium_wings.hover_elytra.lore" + i)
                                .withStyle(s -> s.withColor(ChatFormatting.GRAY).withItalic(false))).toList()))));
        ServerTickEvents.END_SERVER_TICK.register(server -> server.getPlayerList().getPlayers().forEach(Hover::tick));
        ServerPlayConnectionEvents.JOIN.register((listener, sender, server) -> Hover.resume(listener.getPlayer()));
    }
}
