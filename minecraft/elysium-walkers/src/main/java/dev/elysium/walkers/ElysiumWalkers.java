package dev.elysium.walkers;

import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Registry;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;

/** Walking machines built from ordinary blocks, on Sable's moving structures. */
public final class ElysiumWalkers implements ModInitializer {
    public static final String ID = "elysium_walkers";
    public static ConnectorBlock CONNECTOR;
    public static LegJointBlock JOINT;
    public static PilotControlsBlock CONTROLS;
    /** Small to huge; the bigger ones only spread a heavier machine's step over more ground. */
    public static final FootBlock[] FEET = new FootBlock[4];
    public static BlockEntityType<ConnectorEntity> CONNECTOR_ENTITY;
    public static LinkBlock WIRE_MOUNT, AMETHYST_LINK;
    public static Item CORD, TUNING_FORK, REMOTE, POSITIONER;
    /** The walker a remote drives. */
    public static DataComponentType<UUID> PAIRED;
    public static BlockEntityType<LinkEntity> LINK_ENTITY;
    public static EntityType<PilotSeat> SEAT;

    public static Identifier id(String path) { return Identifier.fromNamespaceAndPath(ID, path); }

    @Override public void onInitialize() {
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(s -> Soft.rustle(s.getTickCount()));
        CONNECTOR = block("connector_block", ConnectorBlock::new);
        JOINT = block("leg_joint", LegJointBlock::new);
        CONTROLS = block("pilot_controls", PilotControlsBlock::new);
        String[] sizes = {"small", "medium", "large", "claw"};
        for (int i = 0; i < 4; i++) {
            int size = i;
            FEET[i] = block(sizes[i] + "_foot", p -> new FootBlock(size, p));
        }
        WIRE_MOUNT = block("wire_mount", p -> new LinkBlock(true, p));
        AMETHYST_LINK = block("amethyst_link", p -> new LinkBlock(false, p.sound(SoundType.AMETHYST).lightLevel(s -> s.getValue(LinkBlock.POWERED) ? 5 : 0)));
        CORD = item("cord", p -> new LinkItem(true, 24, p));
        TUNING_FORK = item("tuning_fork", p -> new LinkItem(false, 48, p.stacksTo(1)));
        PAIRED = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, id("paired"), DataComponentType.<UUID>builder().persistent(UUIDUtil.CODEC).networkSynchronized(UUIDUtil.STREAM_CODEC).build());
        REMOTE = item("remote_controller", p -> new RemoteItem(p.stacksTo(1)));
        POSITIONER = item("limb_positioner", p -> new PositionerItem(p.stacksTo(1)));
        LINK_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("link"), new BlockEntityType<>(LinkEntity::new, Set.of(WIRE_MOUNT, AMETHYST_LINK)));
        CONNECTOR_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("connector_block"), new BlockEntityType<>(ConnectorEntity::new, Set.of(CONNECTOR)));
        ResourceKey<EntityType<?>> seat = ResourceKey.create(Registries.ENTITY_TYPE, id("pilot_seat"));
        SEAT = Registry.register(BuiltInRegistries.ENTITY_TYPE, seat, EntityType.Builder.<PilotSeat>of(PilotSeat::new, MobCategory.MISC)
                .sized(0.25F, 0.35F).clientTrackingRange(8).updateInterval(20).noSummon().build(seat));
        PayloadTypeRegistry.serverboundPlay().register(PilotPayload.TYPE, PilotPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(PilotPayload.TYPE, (payload, context) -> {
            if (payload.remote()) RemoteItem.press(context.player(), payload);
            else {
                RemoteItem.PRESSED.remove(context.player());
                if (context.player().getVehicle() instanceof PilotSeat chair) chair.keys = payload;
            }
        });
    }

    private static Item item(String name, Function<Item.Properties, Item> make) {
        return Registry.register(BuiltInRegistries.ITEM, id(name), make.apply(new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id(name)))));
    }

    private static <T extends Block> T block(String name, Function<BlockBehaviour.Properties, T> make) {
        T block = Registry.register(BuiltInRegistries.BLOCK, id(name), make.apply(BlockBehaviour.Properties.of()
                .setId(ResourceKey.create(Registries.BLOCK, id(name))).strength(2.5F, 6F).sound(SoundType.COPPER).noOcclusion()));
        Registry.register(BuiltInRegistries.ITEM, id(name), new BlockItem(block, new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id(name))).useBlockDescriptionPrefix()));
        return block;
    }
}
