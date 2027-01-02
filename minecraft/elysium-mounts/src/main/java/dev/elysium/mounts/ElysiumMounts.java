package dev.elysium.mounts;

import dev.elysium.guide.Study;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.level.block.Block;
import net.minecraft.core.component.DataComponents;

import java.util.UUID;

/** Horses for a world at true scale: how they are ridden (client/Rider), what they carry and wear, and the elk as a mount. */
public final class ElysiumMounts implements ModInitializer {
    public static final String ID = "elysium_mounts";
    /** What an old or new road is made of, for a mount left to find its own way. */
    public static final TagKey<Block> ROAD = TagKey.create(Registries.BLOCK, id("road"));
    public static final TagKey<Item> ELK_FOOD = TagKey.create(Registries.ITEM, id("elk_food"));
    public static final ResourceKey<DamageType> TRAMPLE = ResourceKey.create(Registries.DAMAGE_TYPE, id("trample"));

    /** On a mount: it has saddlebags. The bags and what is in them are saved by AbstractHorseMixin. */
    public static AttachmentType<Boolean> BAGS;
    /** On a player: the mount they last rode, which is the one a whistle calls. */
    public static AttachmentType<UUID> LAST;
    /** On a mount: 0 to 1, how well it knows being ridden. It grows with the way gone together and with patting. */
    public static AttachmentType<Float> TRUST;
    /** What makes a mount uneasy besides monsters. */
    public static final TagKey<EntityType<?>> SCARES = TagKey.create(Registries.ENTITY_TYPE, id("scares"));
    public static EntityType<Elk> ELK;
    public static Item SADDLEBAGS, IRON_SHOES, ADAMANT_SHOES;

    /** The player whistled. */
    public record Whistle() implements CustomPacketPayload {
        public static final Type<Whistle> TYPE = new Type<>(id("whistle"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Whistle> CODEC = StreamCodec.unit(new Whistle());
        @Override public Type<Whistle> type() { return TYPE; }
    }

    /** What the mount does under its rider, for everyone to see and hear. It is decided where the rider plays. */
    public record Act(byte what) implements CustomPacketPayload {
        public static final byte SNORT = 0, REAR = 1, PAT = 2, GRAZE = 3, LOOK_UP = 4;
        public static final Type<Act> TYPE = new Type<>(id("act"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Act> CODEC = StreamCodec.composite(ByteBufCodecs.BYTE, Act::what, Act::new);
        @Override public Type<Act> type() { return TYPE; }
    }

    /** To the rider: the pat was felt, and whether it added to trust or came too soon after the last that did. */
    public record Patted(boolean counted) implements CustomPacketPayload {
        public static final Type<Patted> TYPE = new Type<>(id("patted"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Patted> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, Patted::counted, Patted::new);
        @Override public Type<Patted> type() { return TYPE; }
    }

    public static float trust(AbstractHorse mount) { Float t = ((AttachmentTarget) mount).getAttached(TRUST); return t == null ? 0 : t; }

    public static Identifier id(String path) { return Identifier.fromNamespaceAndPath(ID, path); }

    /** Stands on something that is no part of the world's own blocks: a ship or a walker (Create Aeronautics), which has its blocks elsewhere. */
    public static boolean aboard(net.minecraft.world.entity.Entity e) {
        if (!e.onGround()) return false;
        var box = e.getBoundingBox();
        for (var at : net.minecraft.core.BlockPos.betweenClosed(net.minecraft.core.BlockPos.containing(box.minX, box.minY - 1.1, box.minZ), net.minecraft.core.BlockPos.containing(box.maxX, box.minY + 0.1, box.maxZ)))
            if (!e.level().getFluidState(at).isEmpty() || !e.level().getBlockState(at).getCollisionShape(e.level(), at).isEmpty()) return false;
        return true;
    }

    public static boolean hasBags(AbstractHorse mount) { return BAGS != null && Boolean.TRUE.equals(((AttachmentTarget) mount).getAttached(BAGS)); }

    /** Horses and elk. Donkeys, mules and llamas have their chest, and camels are as the game has them. */
    public static boolean takesBags(net.minecraft.world.entity.Entity e) {
        return e instanceof AbstractHorse && !(e instanceof net.minecraft.world.entity.animal.equine.AbstractChestedHorse) && !(e instanceof net.minecraft.world.entity.animal.camel.Camel);
    }

    private static Item item(String name, java.util.function.Function<Item.Properties, Item> make, Item.Properties p) {
        var key = ResourceKey.create(Registries.ITEM, id(name));
        return Registry.register(BuiltInRegistries.ITEM, key, make.apply(p.setId(key)));
    }

    /** Worn on the feet, put on with a click and taken off with shears, all by the game's own rules for equipment. */
    private static Item shoes(String name, double speed, double fall) {
        var by = ItemAttributeModifiers.builder().add(Attributes.MOVEMENT_SPEED,
                new AttributeModifier(id("horseshoes.speed"), speed, AttributeModifier.Operation.ADD_MULTIPLIED_BASE), EquipmentSlotGroup.FEET);
        if (fall > 0) by.add(Attributes.SAFE_FALL_DISTANCE, new AttributeModifier(id("horseshoes.fall"), fall, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.FEET);
        return item(name, Item::new, new Item.Properties().stacksTo(1).attributes(by.build()).component(DataComponents.EQUIPPABLE,
                Equippable.builder(EquipmentSlot.FEET).setAllowedEntities(EntityTypes.HORSE, EntityTypes.DONKEY, EntityTypes.MULE)
                        .setEquipSound(SoundEvents.ARMOR_EQUIP_IRON).setEquipOnInteract(true).setCanBeSheared(true).setDamageOnHurt(false).build()));
    }

    @Override
    public void onInitialize() {
        BAGS = AttachmentRegistry.create(id("bags"), b -> b.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));
        TRUST = AttachmentRegistry.create(id("trust"), b -> b.persistent(com.mojang.serialization.Codec.FLOAT).syncWith(ByteBufCodecs.FLOAT, AttachmentSyncPredicate.all()));
        LAST = AttachmentRegistry.create(id("last_mount"), b -> b.persistent(UUIDUtil.CODEC).copyOnDeath());

        var key = ResourceKey.create(Registries.ENTITY_TYPE, id("elk"));
        ELK = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.of(Elk::new, MobCategory.CREATURE)
                .sized(1.3f, 1.9f).eyeHeight(1.85f).passengerAttachments(1.72f).clientTrackingRange(10).build(key));
        FabricDefaultAttributeRegistry.register(ELK, Elk.attributes());
        Study.alias(ELK, "elysium_fauna:deer/elk", "naturalist:deer");

        SADDLEBAGS = item("saddlebags", Item::new, new Item.Properties().stacksTo(16));
        IRON_SHOES = shoes("iron_horseshoes", 0.08, 0);
        ADAMANT_SHOES = shoes("adamant_horseshoes", 0.16, 4);

        Prayers.ostler();

        PayloadTypeRegistry.serverboundPlay().register(Whistle.TYPE, Whistle.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Whistle.TYPE, (w, ctx) -> Company.whistle(ctx.player()));
        PayloadTypeRegistry.serverboundPlay().register(Act.TYPE, Act.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Act.TYPE, (a, ctx) -> Company.act(ctx.player(), a.what()));
        PayloadTypeRegistry.clientboundPlay().register(Patted.TYPE, Patted.CODEC);
        ServerTickEvents.END_SERVER_TICK.register(Company::tick);
        ServerTickEvents.END_SERVER_TICK.register(Afar::tick);
        ServerLifecycleEvents.BEFORE_SAVE.register((s, flush, force) -> Afar.saving(s));
        ServerLifecycleEvents.AFTER_SAVE.register((s, flush, force) -> Afar.saved());
        ServerEntityEvents.ENTITY_LOAD.register(Afar::seen);
        ServerEntityEvents.ENTITY_UNLOAD.register(Afar::seen);
        ServerLifecycleEvents.SERVER_STOPPED.register(s -> Company.clear());
        // Elk that were made before this mod, or by another one, are Naturalist's deer painted as elk.
        ServerEntityEvents.ENTITY_LOAD.register(Elk::replace);
        ServerEntityEvents.ENTITY_LOAD.register(Prayers::reprice);
    }
}
