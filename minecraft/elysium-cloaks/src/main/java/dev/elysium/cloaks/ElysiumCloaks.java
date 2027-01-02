package dev.elysium.cloaks;

import com.mojang.serialization.Codec;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;

import java.util.EnumMap;
import java.util.Map;

/** A back slot, and three pieces of cloth to wear in it. */
public final class ElysiumCloaks implements ModInitializer {
    public static final String ID = "elysium_cloaks";
    public static final Map<Cut, CloakItem> ITEMS = new EnumMap<>(Cut.class);

    /** On a cloak whose hood its wearer has lowered. */
    public static DataComponentType<Boolean> HOOD_DOWN;

    public static Identifier id(String path) { return Identifier.fromNamespaceAndPath(ID, path); }

    @Override
    public void onInitialize() {
        HOOD_DOWN = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, id("hood_down"), DataComponentType.<Boolean>builder()
                .persistent(Codec.BOOL).networkSynchronized(ByteBufCodecs.BOOL).build());
        for (Cut cut : Cut.values()) {
            ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id(cut.id));
            ITEMS.put(cut, Registry.register(BuiltInRegistries.ITEM, key, new CloakItem(cut, new Item.Properties().setId(key))));
        }
        HoodPayload.register();
        Intrinsic.register();
        UseItemCallback.EVENT.register(BackSlot::sling);
        ServerTickEvents.END_LEVEL_TICK.register(level -> level.players().forEach(Effects::tick));
    }
}
