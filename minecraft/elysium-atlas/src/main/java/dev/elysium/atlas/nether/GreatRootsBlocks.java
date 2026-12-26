package dev.elysium.atlas.nether;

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
 * The wood of the great roots. Its own blocks because overworld wood would burn where it dips into the lava:
 * these neither catch nor feed fire. They craft into dark oak planks, so the Nether has timber.
 */
public final class GreatRootsBlocks {
    public static Block ROOT, HEART;

    private GreatRootsBlocks() {}

    public static void register() {
        ROOT = block("great_root", MapColor.COLOR_BROWN);
        HEART = block("great_root_heartwood", MapColor.DIRT);
    }

    private static Block block(String name, MapColor colour) {
        Identifier id = Identifier.fromNamespaceAndPath("elysium_atlas", name);
        // no ignitedByLava(), and no entry in the fire registry
        Block b = Registry.register(BuiltInRegistries.BLOCK, id, new Block(BlockBehaviour.Properties.of()
                .mapColor(colour).strength(2.0f).sound(SoundType.WOOD).setId(ResourceKey.create(Registries.BLOCK, id))));
        Registry.register(BuiltInRegistries.ITEM, id, new BlockItem(b,
                new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id)).useBlockDescriptionPrefix()));
        return b;
    }
}
