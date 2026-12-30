package dev.elysium.sentry;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;

/** Gun drones: they guard the outside of tall buildings against anyone flying or pillaring up it. */
public final class ElysiumSentry implements ModInitializer {
    public static final String ID = "elysium_sentry";
    public static EntityType<Drone> DRONE;
    public static EntityType<Slug> SLUG;
    public static EntityType<PetDrone> PET;
    public static net.minecraft.world.item.Item PET_ITEM;
    /** What patches a pet drone up. */
    public static final net.minecraft.tags.TagKey<net.minecraft.world.item.Item> REPAIR =
            net.minecraft.tags.TagKey.create(Registries.ITEM, id("pet_repair"));
    public static final SoundEvent IDLE = sound("idle"), CHARGE = sound("charge"), FIRE = sound("fire"),
            HURT = sound("hurt"), DEATH = sound("death"),
            ALERT = sound("alert"), LOST = sound("lost"), THRUST = sound("thrust");

    /** Every pet drone in the air, in any dimension. Server thread only. */
    private static final java.util.Set<PetDrone> PETS = new java.util.HashSet<>();

    /** The one drone a player has out, or null. */
    static PetDrone petOf(net.minecraft.world.entity.player.Player owner) {
        for (PetDrone d : PETS) if (!d.isRemoved() && owner.getUUID().equals(d.ownerId())) return d;
        return null;
    }

    public static Identifier id(String path) { return Identifier.fromNamespaceAndPath(ID, path); }

    private static SoundEvent sound(String name) {
        return Registry.register(BuiltInRegistries.SOUND_EVENT, id(name), SoundEvent.createVariableRangeEvent(id(name)));
    }

    private static <T extends net.minecraft.world.entity.Entity> EntityType<T> type(String name, EntityType.Builder<T> b) {
        return Registry.register(BuiltInRegistries.ENTITY_TYPE, id(name),
                b.build(ResourceKey.create(Registries.ENTITY_TYPE, id(name))));
    }

    @Override
    public void onInitialize() {
        DRONE = type("drone", EntityType.Builder.of(Drone::new, MobCategory.MONSTER)
                .sized(1.4f, 0.8f).eyeHeight(0.45f).clientTrackingRange(10).notInPeaceful());
        SLUG = type("slug", EntityType.Builder.<Slug>of(Slug::new, MobCategory.MISC)
                .sized(0.2f, 0.2f).clientTrackingRange(8).updateInterval(1).noSave().noSummon());
        FabricDefaultAttributeRegistry.register(DRONE, Drone.attributes());
        PET = type("pet_drone", EntityType.Builder.of(PetDrone::new, MobCategory.MISC)
                .sized(0.7f, 0.4f).eyeHeight(0.22f).clientTrackingRange(10).noSummon());
        FabricDefaultAttributeRegistry.register(PET, PetDrone.attributes());
        var key = ResourceKey.create(Registries.ITEM, id("pet_drone"));
        PET_ITEM = Registry.register(BuiltInRegistries.ITEM, key, new PetDroneItem(new net.minecraft.world.item.Item.Properties()
                .setId(key).durability(PetDroneItem.DURABILITY).repairable(REPAIR).fireResistant()
                .rarity(net.minecraft.world.item.Rarity.EPIC)));
        ServerTickEvents.END_LEVEL_TICK.register(Posts::tick);
        ServerEntityEvents.ENTITY_LOAD.register((e, level) -> { if (e instanceof PetDrone d) PETS.add(d); });
        ServerEntityEvents.ENTITY_UNLOAD.register((e, level) -> { if (e instanceof PetDrone d) PETS.remove(d); });
        ServerTickEvents.END_SERVER_TICK.register(server -> java.util.List.copyOf(PETS).forEach(PetDrone::recall));

        CommandRegistrationCallback.EVENT.register((dispatcher, ctx, env) -> dispatcher.register(Commands.literal("sentry")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.literal("targets").executes(c -> Targets.report(c.getSource())))
                        .then(Commands.literal("post")
                        .then(Commands.argument("radius", IntegerArgumentType.integer(8, 96))
                                .then(Commands.argument("height", IntegerArgumentType.integer(16, 200)).executes(c -> {
                                    var src = c.getSource();
                                    Posts.Post p = new Posts.Post(BlockPos.containing(src.getPosition()),
                                            IntegerArgumentType.getInteger(c, "radius"),
                                            IntegerArgumentType.getInteger(c, "height"));
                                    int n = Posts.add(src.getLevel(), p);
                                    src.sendSuccess(() -> Component.literal("Posted " + n + " drones"), true);
                                    return n;
                                }))))));
    }
}
