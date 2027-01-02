package dev.elysium.striders;

import dev.elysium.striders.mixin.EntityTypeAccess;
import net.fabricmc.api.ModInitializer;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;

public final class ElysiumStriders implements ModInitializer {
    /** Silver about a lapis stone: cools a molten strider for good. And what its horns are dressed with, besides lanterns. */
    public static final Item CHARM = item("charm", new Item.Properties().stacksTo(16).rarity(Rarity.UNCOMMON)), RIBBON = item("ribbon", new Item.Properties());
    public static final SoundEvent HUM = sound("hum"), SEETHE = sound("seethe"), HURT = sound("hurt"), DEATH = sound("death"), QUENCH = sound("quench"), HISS = sound("hiss"),
            CLIMB = sound("climb"), DRESS = sound("dress"), PLUNGE = sound("plunge"), DRAW = sound("draw"), TREAD = sound("tread");

    public static Identifier id(String path) { return Identifier.fromNamespaceAndPath("elysium_striders", path); }

    private static Item item(String name, Item.Properties p) {
        var key = ResourceKey.create(Registries.ITEM, id(name));
        return Registry.register(BuiltInRegistries.ITEM, key, new Item(p.setId(key)));
    }

    private static SoundEvent sound(String name) { return Registry.register(BuiltInRegistries.SOUND_EVENT, id(name), SoundEvent.createVariableRangeEvent(id(name))); }

    @Override
    public void onInitialize() {
        // What the game looks for room for when one spawns: the largest there is.
        ((EntityTypeAccess) EntityTypes.STRIDER).elysium$setDimensions(Giant.size(Giant.BUILD_MAX, Giant.STAND));
    }
}
