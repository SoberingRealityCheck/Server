package dev.elysium.robots;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;

/** The old world's machines on the ground: the armoured walker, the fixed sentinel, and the mites that mend them. */
public final class ElysiumRobots implements ModInitializer {
    public static final String ID = "elysium_robots";
    public static EntityType<Walker> WALKER;
    public static EntityType<Sentinel> SENTINEL;
    public static EntityType<Mite> MITE;
    public static EntityType<Shell> SHELL;
    public static final SoundEvent WARN = sound("warn"), LOCK = sound("lock"), LANCE = sound("lance"), CANNON = sound("cannon"), BURST = sound("burst"),
            SLAM = sound("slam"), RAM = sound("ram"), STEP = sound("step"), GROAN = sound("groan"), TICKING = sound("ticking"), VENT = sound("vent"),
            HURT = sound("hurt"), DEATH = sound("death"), CHIRP = sound("chirp"), WELD = sound("weld");

    public static Identifier id(String path) { return Identifier.fromNamespaceAndPath(ID, path); }

    private static SoundEvent sound(String name) {
        return Registry.register(BuiltInRegistries.SOUND_EVENT, id(name), SoundEvent.createVariableRangeEvent(id(name)));
    }

    private static <T extends Entity> EntityType<T> type(String name, EntityType.Builder<T> b) {
        return Registry.register(BuiltInRegistries.ENTITY_TYPE, id(name), b.build(ResourceKey.create(Registries.ENTITY_TYPE, id(name))));
    }

    static Holder<DamageType> damage(ServerLevel level, String name) {
        return level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(ResourceKey.create(Registries.DAMAGE_TYPE, id(name)));
    }

    @Override
    public void onInitialize() {
        WALKER = type("walker", EntityType.Builder.of(Walker::new, MobCategory.MONSTER).sized(2.7f, 3.2f).eyeHeight(2.6f).clientTrackingRange(10).updateInterval(2).notInPeaceful());
        SENTINEL = type("sentinel", EntityType.Builder.of(Sentinel::new, MobCategory.MONSTER).sized(1.5f, 3.6f).eyeHeight((float) Sentinel.HEAD).clientTrackingRange(10).notInPeaceful());
        MITE = type("mite", EntityType.Builder.of(Mite::new, MobCategory.MISC).sized(0.75f, 0.55f).eyeHeight(0.4f).clientTrackingRange(6));
        SHELL = type("shell", EntityType.Builder.<Shell>of(Shell::new, MobCategory.MISC).sized(0.4f, 0.4f).clientTrackingRange(8).updateInterval(1).noSave().noSummon());
        FabricDefaultAttributeRegistry.register(WALKER, Walker.attributes());
        FabricDefaultAttributeRegistry.register(SENTINEL, Sentinel.attributes());
        FabricDefaultAttributeRegistry.register(MITE, Mite.attributes());
        ServerTickEvents.END_LEVEL_TICK.register(Garrison::tick);
    }
}
