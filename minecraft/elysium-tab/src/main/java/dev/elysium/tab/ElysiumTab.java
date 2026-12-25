package dev.elysium.tab;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * One creative tab with every item from our own mods (any namespace starting "elysium"), so they can be picked in
 * creative and found by the creative search, which only covers items that sit in a tab.
 *
 * The list is read from the item registry when the tab is filled (on joining a world), so a new item in any of our
 * mods appears here without touching this one, and a mod that is not installed is simply absent.
 */
public final class ElysiumTab implements ModInitializer {
    private static final Identifier ATLAS = Identifier.fromNamespaceAndPath("elysium_map", "atlas");

    @Override
    public void onInitialize() {
        ResourceKey<CreativeModeTab> key = ResourceKey.create(Registries.CREATIVE_MODE_TAB,
                Identifier.fromNamespaceAndPath("elysium_tab", "elysium"));
        Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, key, FabricCreativeModeTab.builder()
                .title(Component.translatable("itemGroup.elysium_tab.elysium"))
                .icon(() -> new ItemStack(BuiltInRegistries.ITEM.getOptional(ATLAS).orElse(Items.FILLED_MAP)))
                .build());
        // Filled through Fabric's event: vanilla's own displayItems callback takes a type javac cannot see.
        CreativeModeTabEvents.modifyOutputEvent(key).register(output -> {
            BuiltInRegistries.ITEM.getOptional(ATLAS).ifPresent(output::accept);  // first, where it is easy to find
            for (Identifier id : BuiltInRegistries.ITEM.keySet()) {
                if (!id.equals(ATLAS) && id.getNamespace().startsWith("elysium")) output.accept(BuiltInRegistries.ITEM.getValue(id));
            }
        });
    }
}
