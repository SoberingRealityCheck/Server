package dev.elysium.projector;

import net.fabricmc.api.ModInitializer;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;

import java.util.Set;

/** The buried computers' projectors: they throw signs and rings on whatever is in front of them. */
public final class ElysiumProjector implements ModInitializer {
    public static final Identifier ID = Identifier.fromNamespaceAndPath("elysium_projector", "projector");
    public static ProjectorBlock BLOCK;
    public static BlockEntityType<ProjectorEntity> TYPE;

    @Override
    public void onInitialize() {
        BLOCK = Registry.register(BuiltInRegistries.BLOCK, ID, new ProjectorBlock(BlockBehaviour.Properties.of()
                .setId(ResourceKey.create(Registries.BLOCK, ID)).strength(2.5f).sound(SoundType.NETHERITE_BLOCK).noOcclusion().lightLevel(s -> 3)));
        TYPE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, ID, new BlockEntityType<>(ProjectorEntity::new, Set.of(BLOCK)));
        Registry.register(BuiltInRegistries.ITEM, ID, new BlockItem(BLOCK, new Item.Properties().setId(ResourceKey.create(Registries.ITEM, ID)).useBlockDescriptionPrefix()));
    }
}
