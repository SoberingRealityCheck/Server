package io.github.mortuusars.envelope.util.compat;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockBehaviour;

/**
 * Blocks and items must know their id before they are built. The registrar notes the id here, and the
 * constructors' properties pick it up.
 */
public final class Registering {
    public static Identifier current;

    private Registering() {
    }

    public static BlockBehaviour.Properties block() {
        return block(BlockBehaviour.Properties.of());
    }

    public static BlockBehaviour.Properties block(BlockBehaviour.Properties properties) {
        return properties.setId(ResourceKey.create(Registries.BLOCK, current));
    }

    public static Item.Properties item() {
        return new Item.Properties().setId(ResourceKey.create(Registries.ITEM, current));
    }

    public static Item.Properties blockItem() {
        return item().useBlockDescriptionPrefix();
    }
}
