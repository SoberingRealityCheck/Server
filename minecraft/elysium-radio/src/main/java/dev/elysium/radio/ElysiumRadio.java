package dev.elysium.radio;

import com.mojang.serialization.Codec;
import com.zurrtum.create.api.stress.BlockStressValues;
import java.util.function.Function;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

/** Walkie-talkies, and the towers that carry them past the horizon. See the README. */
public final class ElysiumRadio implements ModInitializer {
    public static Identifier id(String path) { return Identifier.fromNamespaceAndPath("elysium_radio", path); }

    /** What mends a transmitter's burnt tubes. */
    static final TagKey<Item> TUBE = TagKey.create(Registries.ITEM, id("transmitter_tubes"));
    static final int STRESS = 8;

    public static final DataComponentType<Integer> CHANNEL = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, id("channel"),
            DataComponentType.<Integer>builder().persistent(Codec.intRange(0, WalkieTalkie.CHANNELS)).networkSynchronized(ByteBufCodecs.VAR_INT).build());

    public static final Mast MAST = block("antenna_mast", Mast::new, metal().noOcclusion().strength(1.5f, 6).mapColor(MapColor.METAL).pushReaction(PushReaction.BLOCK));
    public static final Mast RUSTED_MAST = block("rusted_antenna_mast", Mast::new, metal().noOcclusion().strength(1.5f, 6).mapColor(MapColor.TERRACOTTA_ORANGE).pushReaction(PushReaction.BLOCK));
    public static final Transmitter TRANSMITTER = block("transmitter", Transmitter::new, metal().noOcclusion().strength(2, 6).mapColor(MapColor.PODZOL)
            .lightLevel(s -> s.getValue(Transmitter.LIT) ? 7 : 0));
    public static final Item WALKIE_TALKIE = item("walkie_talkie", WalkieTalkie::new, new Item.Properties().stacksTo(16).component(CHANNEL, 1));
    public static final BlockEntityType<TransmitterEntity> TRANSMITTER_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("transmitter"),
            FabricBlockEntityTypeBuilder.create(TransmitterEntity::new, TRANSMITTER).build());

    private static BlockBehaviour.Properties metal() { return BlockBehaviour.Properties.of().sound(SoundType.LANTERN); }

    private static <T extends Block> T block(String name, Function<BlockBehaviour.Properties, T> make, BlockBehaviour.Properties properties) {
        T block = Registry.register(BuiltInRegistries.BLOCK, id(name), make.apply(properties.setId(ResourceKey.create(Registries.BLOCK, id(name)))));
        item(name, p -> new BlockItem(block, p), new Item.Properties().useBlockDescriptionPrefix());
        return block;
    }

    private static Item item(String name, Function<Item.Properties, Item> make, Item.Properties properties) {
        return Registry.register(BuiltInRegistries.ITEM, id(name), make.apply(properties.setId(ResourceKey.create(Registries.ITEM, id(name)))));
    }

    @Override public void onInitialize() {
        BlockStressValues.IMPACTS.register(TRANSMITTER, () -> STRESS);
        PayloadTypeRegistry.clientboundPlay().register(Meter.TYPE, Meter.CODEC);
        ServerTickEvents.END_SERVER_TICK.register(Airwaves::tick);
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> Airwaves.forget(handler.player.getUUID()));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> Airwaves.clear());
    }
}
