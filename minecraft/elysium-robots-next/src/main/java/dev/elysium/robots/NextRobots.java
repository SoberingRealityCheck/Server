package dev.elysium.robots;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3fc;

/** Five more machines: mast climber, dredger, gardener, lineman, survey colossus. Homes says where they live. */
public final class NextRobots implements ModInitializer {
    public static EntityType<Climber> CLIMBER;
    public static EntityType<Dredger> DREDGER;
    public static EntityType<Gardener> GARDENER;
    public static EntityType<Lineman> LINEMAN;
    public static EntityType<Colossus> COLOSSUS;
    public static EntityType<Part> PART;

    private static <T extends Entity> EntityType<T> type(String name, EntityType.Builder<T> b) {
        return Registry.register(BuiltInRegistries.ENTITY_TYPE, ElysiumRobots.id(name), b.build(ResourceKey.create(Registries.ENTITY_TYPE, ElysiumRobots.id(name))));
    }

    static Vec3 vec(Vector3fc v) { return new Vec3(v.x(), v.y(), v.z()); }

    @Override
    public void onInitialize() {
        CLIMBER = type("climber", EntityType.Builder.of(Climber::new, MobCategory.MONSTER).sized(1.3f, 1.7f).eyeHeight(0.6f).clientTrackingRange(8).updateInterval(1));
        DREDGER = type("dredger", EntityType.Builder.of(Dredger::new, MobCategory.MONSTER).sized(2, 1.5f).eyeHeight(1.2f).clientTrackingRange(8).updateInterval(1));
        GARDENER = type("gardener", EntityType.Builder.of(Gardener::new, MobCategory.MISC).sized(1.6f, 4.2f).eyeHeight(3.4f).clientTrackingRange(8).updateInterval(2));
        LINEMAN = type("lineman", EntityType.Builder.of(Lineman::new, MobCategory.MONSTER).sized(1.3f, 2.2f).eyeHeight(1.8f).clientTrackingRange(8).updateInterval(1));
        COLOSSUS = type("colossus", EntityType.Builder.of(Colossus::new, MobCategory.MISC).sized(1, 1).clientTrackingRange(32).updateInterval(1).fireImmune());
        PART = type("part", EntityType.Builder.<Part>of(Part::new, MobCategory.MISC).sized(1, 1).clientTrackingRange(12).updateInterval(20).noSummon().fireImmune());
        FabricDefaultAttributeRegistry.register(CLIMBER, Climber.attributes());
        FabricDefaultAttributeRegistry.register(DREDGER, Dredger.attributes());
        FabricDefaultAttributeRegistry.register(GARDENER, Gardener.attributes());
        FabricDefaultAttributeRegistry.register(LINEMAN, Lineman.attributes());
        FabricDefaultAttributeRegistry.register(COLOSSUS, Colossus.attributes());
        ServerTickEvents.END_LEVEL_TICK.register(Homes::tick);
        PlayerBlockBreakEvents.AFTER.register((level, player, at, state, extra) -> { if (level instanceof ServerLevel l) Gardener.broken(l, player, at); });
    }
}
