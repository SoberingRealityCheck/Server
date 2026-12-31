package dev.elysium.atlas.geo;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;

import java.util.Set;

/** Registry entries for the steam vent. */
public final class Vents {
    private Vents() {}

    public static VentBlock VENT;
    public static BlockEntityType<VentEntity> TYPE;

    public static void register() {
        Identifier id = Identifier.fromNamespaceAndPath("elysium_atlas", "steam_vent");
        VENT = Registry.register(BuiltInRegistries.BLOCK, id, new VentBlock(BlockBehaviour.Properties.of()
                .setId(ResourceKey.create(Registries.BLOCK, id)).strength(1.5f, 6f).sound(SoundType.CALCITE)));
        Registry.register(BuiltInRegistries.ITEM, id, new BlockItem(VENT, new Item.Properties()
                .setId(ResourceKey.create(Registries.ITEM, id)).useBlockDescriptionPrefix()));
        TYPE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id, new BlockEntityType<>(VentEntity::new, Set.of(VENT)));
    }
}
