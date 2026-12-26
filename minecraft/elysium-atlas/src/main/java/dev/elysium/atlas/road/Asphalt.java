package dev.elysium.atlas.road;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

/**
 * What the old roads are paved with, from nearly fresh to bleached by the sun. Vanilla's grey stones read as rubble or
 * brick when a whole road is made of them, and ore grows in them. Textures: tools/asphalt_textures.py.
 */
public final class Asphalt {
    public static Block DARK, WORN, BLEACHED;

    private Asphalt() {}

    public static void register() {
        DARK = block("dark_asphalt", MapColor.COLOR_GRAY);
        WORN = block("worn_asphalt", MapColor.STONE);
        BLEACHED = block("bleached_asphalt", MapColor.COLOR_LIGHT_GRAY);
    }

    private static Block block(String name, MapColor color) {
        Identifier id = Identifier.fromNamespaceAndPath("elysium_atlas", name);
        Block b = Registry.register(BuiltInRegistries.BLOCK, id, new Block(BlockBehaviour.Properties.of().mapColor(color)
                .strength(1.5f, 6).requiresCorrectToolForDrops().sound(SoundType.STONE).setId(ResourceKey.create(Registries.BLOCK, id))));
        Registry.register(BuiltInRegistries.ITEM, id, new BlockItem(b, new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id)).useBlockDescriptionPrefix()));
        return b;
    }
}
