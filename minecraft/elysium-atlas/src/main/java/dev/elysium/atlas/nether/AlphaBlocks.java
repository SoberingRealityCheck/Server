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

/** The painted sky over the alpha islands: flat colour that the client draws at full brightness. Breaks like glass; silk touch takes it. */
public final class AlphaBlocks {
    public static Block SKY, CLOUD, SUN;

    private AlphaBlocks() {}

    public static void register() {
        SKY = block("alpha_sky", MapColor.COLOR_LIGHT_BLUE, 0);
        CLOUD = block("alpha_cloud", MapColor.SNOW, 0);
        SUN = block("alpha_sun", MapColor.COLOR_YELLOW, 15);
    }

    private static Block block(String name, MapColor color, int light) {
        ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath("elysium_atlas", name));
        Block b = Registry.register(BuiltInRegistries.BLOCK, key, new Block(BlockBehaviour.Properties.of()
                .mapColor(color).strength(0.4f).sound(SoundType.GLASS).lightLevel(s -> light).setId(key)));
        Registry.register(BuiltInRegistries.ITEM, key.identifier(), new BlockItem(b, new Item.Properties()
                .setId(ResourceKey.create(Registries.ITEM, key.identifier())).useBlockDescriptionPrefix()));
        return b;
    }
}
