package dev.elysium.pottery;

import dev.elysium.pottery.clay.Clay;
import dev.elysium.pottery.clay.Firing;
import dev.elysium.pottery.clay.Pot;
import java.util.List;
import java.util.Set;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;

/** Pots thrown by hand on a wheel, each one its own shape. */
public final class ElysiumPottery implements ModInitializer {
    public static final String ID = "elysium_pottery";
    /** What makes one pot differ from the next. */
    public static DataComponentType<Pot> POT;
    /** What a pot with nothing said about it is: a small plain cup. */
    private static final Pot PLAIN = new Pot(new byte[]{13, 14, 14, 14, 14, 14, 15}, 1, Clay.RED, 0, new int[0], List.of(), new Firing(.5f, .1f, 0, .3f));
    public static PotBlock POT_BLOCK;
    public static PotItem POT_ITEM;
    public static WheelBlock WHEEL;
    public static BlockEntityType<PotEntity> POT_ENTITY;
    public static BlockEntityType<WheelEntity> WHEEL_ENTITY;

    public static Identifier id(String path) { return Identifier.fromNamespaceAndPath(ID, path); }
    private static ResourceKey<Block> block(String n) { return ResourceKey.create(Registries.BLOCK, id(n)); }
    private static Item.Properties item(String n) { return new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id(n))).useBlockDescriptionPrefix(); }

    @Override public void onInitialize() {
        POT = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, id("pot"), DataComponentType.<Pot>builder().persistent(PotCodec.CODEC).networkSynchronized(PotCodec.STREAM).cacheEncoding().build());
        POT_BLOCK = Registry.register(BuiltInRegistries.BLOCK, block("pot"), new PotBlock(BlockBehaviour.Properties.of().setId(block("pot")).instabreak().sound(SoundType.DECORATED_POT).noOcclusion().dynamicShape()));
        POT_ITEM = Registry.register(BuiltInRegistries.ITEM, id("pot"), new PotItem(POT_BLOCK, item("pot").stacksTo(1).component(POT, PLAIN).component(net.minecraft.core.component.DataComponents.CONTAINER, ItemContainerContents.EMPTY)));
        POT_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("pot"), new BlockEntityType<>(PotEntity::new, Set.of(POT_BLOCK)));
        WHEEL = Registry.register(BuiltInRegistries.BLOCK, block("wheel"), new WheelBlock(BlockBehaviour.Properties.of().setId(block("wheel")).strength(2).sound(SoundType.WOOD).noOcclusion().ignitedByLava()));
        Registry.register(BuiltInRegistries.ITEM, id("wheel"), new BlockItem(WHEEL, item("wheel")));
        WHEEL_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("wheel"), new BlockEntityType<>(WheelEntity::new, Set.of(WHEEL)));
        PayloadTypeRegistry.serverboundPlay().register(ThrowPayload.TYPE, ThrowPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(ThrowPayload.TYPE, (p, context) -> {
            var player = context.player();
            if (!player.mayBuild() || !player.level().isLoaded(p.wheel()) || !player.isWithinBlockInteractionRange(p.wheel(), 2)) return;
            if (player.level().getBlockEntity(p.wheel()) instanceof WheelEntity wheel) wheel.shape(player, p);
        });
    }
}
