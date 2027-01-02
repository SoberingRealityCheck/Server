package dev.elysium.routes;

import java.util.Set;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** A table with a map on it, and the mechs that walk what is drawn there. */
public final class ElysiumRoutes implements ModInitializer {
    public static final String ID = "elysium_routes";
    public static final Logger LOG = LoggerFactory.getLogger("Elysium Routes");
    static final boolean CUBES = FabricLoader.getInstance().isModLoaded("chunks3");
    /** Create Aeronautics: airships. */
    static final boolean AIR = FabricLoader.getInstance().isModLoaded("aeronautics");
    public static WarTableBlock TABLE, SKY_TABLE;
    public static BlockEntityType<WarTableEntity> TABLE_ENTITY;
    /** Keeps land about a mech on its way, and lets go of it by itself. */
    static TicketType LAND;

    public static Identifier id(String path) { return Identifier.fromNamespaceAndPath(ID, path); }

    @Override public void onInitialize() {
        TABLE = table("war_table", BlockBehaviour.Properties.of());
        // The light it throws up; not enough to read by.
        SKY_TABLE = table("sky_table", BlockBehaviour.Properties.of().lightLevel(state -> 4));
        TABLE_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("war_table"), new BlockEntityType<>(WarTableEntity::new, Set.of(TABLE, SKY_TABLE)));
        LAND = Registry.register(BuiltInRegistries.TICKET_TYPE, id("route"), new TicketType(100, TicketType.FLAG_LOADING | TicketType.FLAG_SIMULATION));
        LOG.debug("{}", Navigator.TICKET); // known before the world asks for it
        PayloadTypeRegistry.serverboundPlay().register(OrderPayload.TYPE, OrderPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(OrderPayload.TYPE, (o, context) -> {
            var player = context.player();
            var level = player.level();
            if (!player.mayBuild() || !level.isLoaded(o.table()) || WarTableEntity.place(level, o.table()).distanceToSqr(player.position()) > 16 * 16) return;
            if (level.getBlockEntity(o.table()) instanceof WarTableEntity table) table.order(level, o);
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> Navigator.forget());
        ServerTickEvents.END_LEVEL_TICK.register(level -> Navigator.of(level).tick());
    }

    private static WarTableBlock table(String name, BlockBehaviour.Properties of) {
        ResourceKey<net.minecraft.world.level.block.Block> key = ResourceKey.create(Registries.BLOCK, id(name));
        WarTableBlock block = Registry.register(BuiltInRegistries.BLOCK, key, new WarTableBlock(of.setId(key).strength(2.5F).sound(SoundType.WOOD).noOcclusion().ignitedByLava()));
        Registry.register(BuiltInRegistries.ITEM, id(name), new BlockItem(block, new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id(name))).useBlockDescriptionPrefix()));
        return block;
    }
}
