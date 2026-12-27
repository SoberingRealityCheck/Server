package dev.elysium.camp;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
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
import net.minecraft.world.level.material.PushReaction;

/**
 * A new player starts with empty hands and finds their Atlas and Field Guide in a surveyor's camp beside the spawn
 * point. {@link Camps} puts one up wherever the world's spawn is; {@link Camp} decides what it looks like.
 */
public final class ElysiumCamp implements ModInitializer {
    public static Block satchel;

    static Identifier id(String path) { return Identifier.fromNamespaceAndPath("elysium_camp", path); }

    @Override public void onInitialize() {
        ResourceKey<Block> block = ResourceKey.create(Registries.BLOCK, id("satchel"));
        // Nobody can break it: whoever joins last still has to find theirs.
        satchel = Registry.register(BuiltInRegistries.BLOCK, block, new SatchelBlock(BlockBehaviour.Properties.of()
                .setId(block).strength(-1.0f, 3_600_000.0f).noLootTable().noOcclusion()
                .sound(SoundType.WOOL).pushReaction(PushReaction.BLOCK)));
        ResourceKey<Item> item = ResourceKey.create(Registries.ITEM, id("satchel"));
        Registry.register(BuiltInRegistries.ITEM, item, new BlockItem(satchel, new Item.Properties().setId(item).useBlockDescriptionPrefix()));
        ServerTickEvents.END_SERVER_TICK.register(Camps::tick);
    }
}
