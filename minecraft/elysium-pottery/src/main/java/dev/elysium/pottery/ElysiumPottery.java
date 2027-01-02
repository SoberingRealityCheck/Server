package dev.elysium.pottery;

import dev.elysium.pottery.clay.Clay;
import dev.elysium.pottery.clay.Firing;
import dev.elysium.pottery.clay.Form;
import dev.elysium.pottery.clay.Glaze;
import dev.elysium.pottery.clay.Pot;
import java.util.List;
import java.util.Set;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.item.component.TooltipDisplay;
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
    private static final Pot PLAIN = new Pot(Form.even(new byte[]{13, 14, 14, 14, 14, 14, 15}), Clay.RED, 0, new int[0], List.of(), new Firing(.5f, .1f, 0, .3f));
    /** What its maker meant it for. */
    public static DataComponentType<Vessel> VESSEL;
    public static DataComponentType<Glaze> GLAZE;
    public static FireboxBlock FIREBOX;
    public static BlockEntityType<FireboxEntity> FIREBOX_ENTITY;
    public static GlazeBenchBlock GLAZING_BENCH;
    public static SpyBlock SPY_HOLE;
    public static BlockEntityType<SpyEntity> SPY_ENTITY;
    public static DamperBlock DAMPER;
    public static ConeBlock CONES;
    public static Item WOOD_ASH;
    public static GlazeItem GLAZE_ITEM;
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
        VESSEL = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, id("vessel"), DataComponentType.<Vessel>builder().persistent(Vessel.CODEC).networkSynchronized(Vessel.STREAM).build());
        POT_BLOCK = Registry.register(BuiltInRegistries.BLOCK, block("pot"), new PotBlock(BlockBehaviour.Properties.of().setId(block("pot")).instabreak().sound(SoundType.DECORATED_POT).noOcclusion().dynamicShape()));
        POT_ITEM = Registry.register(BuiltInRegistries.ITEM, id("pot"), new PotItem(POT_BLOCK, item("pot").stacksTo(1).component(POT, PLAIN).component(VESSEL, Vessel.CUP).component(DataComponents.CONTAINER, ItemContainerContents.EMPTY)));
        POT_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("pot"), new BlockEntityType<>(PotEntity::new, Set.of(POT_BLOCK)));
        WHEEL = Registry.register(BuiltInRegistries.BLOCK, block("wheel"), new WheelBlock(BlockBehaviour.Properties.of().setId(block("wheel")).strength(2).sound(SoundType.WOOD).noOcclusion().ignitedByLava()));
        Registry.register(BuiltInRegistries.ITEM, id("wheel"), new BlockItem(WHEEL, item("wheel")));
        WHEEL_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("wheel"), new BlockEntityType<>(WheelEntity::new, Set.of(WHEEL)));
        GLAZE = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, id("glaze"), DataComponentType.<Glaze>builder().persistent(PotCodec.GLAZE).networkSynchronized(ByteBufCodecs.fromCodecWithRegistries(PotCodec.GLAZE)).build());
        FIREBOX = Registry.register(BuiltInRegistries.BLOCK, block("firebox"), new FireboxBlock(BlockBehaviour.Properties.of().setId(block("firebox")).strength(2, 6).sound(SoundType.STONE).noOcclusion().lightLevel(s -> s.getValue(FireboxBlock.LIT) ? 13 : 0)));
        Registry.register(BuiltInRegistries.ITEM, id("firebox"), new BlockItem(FIREBOX, item("firebox")));
        FIREBOX_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("firebox"), new BlockEntityType<>(FireboxEntity::new, Set.of(FIREBOX)));
        GLAZING_BENCH = Registry.register(BuiltInRegistries.BLOCK, block("glazing_bench"), new GlazeBenchBlock(BlockBehaviour.Properties.of().setId(block("glazing_bench")).strength(2).sound(SoundType.WOOD).noOcclusion().ignitedByLava()));
        Registry.register(BuiltInRegistries.ITEM, id("glazing_bench"), new BlockItem(GLAZING_BENCH, item("glazing_bench")));
        SPY_HOLE = Registry.register(BuiltInRegistries.BLOCK, block("spy_hole"), new SpyBlock(BlockBehaviour.Properties.of().setId(block("spy_hole")).strength(2, 6).sound(SoundType.STONE).noOcclusion()));
        Registry.register(BuiltInRegistries.ITEM, id("spy_hole"), new BlockItem(SPY_HOLE, item("spy_hole")));
        SPY_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("spy_hole"), new BlockEntityType<>(SpyEntity::new, Set.of(SPY_HOLE)));
        DAMPER = Registry.register(BuiltInRegistries.BLOCK, block("damper"), new DamperBlock(BlockBehaviour.Properties.of().setId(block("damper")).strength(2, 6).sound(SoundType.STONE).noOcclusion()));
        Registry.register(BuiltInRegistries.ITEM, id("damper"), new BlockItem(DAMPER, item("damper")));
        CONES = Registry.register(BuiltInRegistries.BLOCK, block("cones"), new ConeBlock(BlockBehaviour.Properties.of().setId(block("cones")).instabreak().sound(SoundType.DECORATED_POT).noOcclusion().noCollision()));
        Registry.register(BuiltInRegistries.ITEM, id("cones"), new BlockItem(CONES, item("cones")));
        WOOD_ASH = Registry.register(BuiltInRegistries.ITEM, id("wood_ash"), new Item(new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id("wood_ash")))));
        GLAZE_ITEM = Registry.register(BuiltInRegistries.ITEM, id("glaze"), new GlazeItem(new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id("glaze"))).durability(8)
                .component(DataComponents.TOOLTIP_DISPLAY, TooltipDisplay.DEFAULT.withHidden(DataComponents.DYED_COLOR, true))));
        Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, id("glaze"), GlazeRecipe.SERIALIZER);
        Glazing.load();
        PayloadTypeRegistry.serverboundPlay().register(PaintPayload.TYPE, PaintPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(PaintPayload.TYPE, (p, context) -> {
            var player = context.player();
            if (!player.mayBuild() || !player.level().isLoaded(p.pot()) || !player.isWithinBlockInteractionRange(p.pot(), 2)) return;
            if (player.level().getBlockEntity(p.pot()) instanceof PotEntity pot) pot.paint(PotCodec.unpack(p.paint()));
        });
        PayloadTypeRegistry.serverboundPlay().register(MixPayload.TYPE, MixPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(MixPayload.TYPE, (p, context) -> {
            var player = context.player();
            if (player.level().isLoaded(p.bench()) && player.isWithinBlockInteractionRange(p.bench(), 2) && player.level().getBlockState(p.bench()).is(GLAZING_BENCH)) p.mix(player);
        });
        PayloadTypeRegistry.serverboundPlay().register(ThrowPayload.TYPE, ThrowPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(ThrowPayload.TYPE, (p, context) -> {
            var player = context.player();
            if (!player.mayBuild() || !player.level().isLoaded(p.wheel()) || !player.isWithinBlockInteractionRange(p.wheel(), 2)) return;
            if (player.level().getBlockEntity(p.wheel()) instanceof WheelEntity wheel) wheel.shape(player, p);
        });
    }
}
