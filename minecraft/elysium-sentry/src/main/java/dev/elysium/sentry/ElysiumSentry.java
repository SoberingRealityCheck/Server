package dev.elysium.sentry;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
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
    public static final SoundEvent IDLE = sound("idle"), CHARGE = sound("charge"), FIRE = sound("fire"),
            HURT = sound("hurt"), DEATH = sound("death"),
            ALERT = sound("alert"), LOST = sound("lost"), THRUST = sound("thrust");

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
        ServerTickEvents.END_LEVEL_TICK.register(Posts::tick);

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
