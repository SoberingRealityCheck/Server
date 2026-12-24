package dev.elysium.pigeons;

import dev.birdsandflocks.variant.fabric.mc26_2.bird.BirdKind;
import dev.birdsandflocks.variant.fabric.mc26_2.bird.SmallBird;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;

/**
 * A city pigeon: Birds and Flocks' cloud dove (model, flight, flocking, taking off when approached) under its own
 * entity id and texture. MISC category, so it takes no room in any mob cap; {@link CitySpawner} is its only source.
 */
public final class ElysiumPigeons implements ModInitializer {
    public static final String ID = "elysium_pigeons";
    public static final Identifier PIGEON_ID = Identifier.fromNamespaceAndPath(ID, "pigeon");
    public static EntityType<SmallBird> PIGEON;

    @Override
    public void onInitialize() {
        BirdKind dove = BirdKind.CLOUD_DOVE;
        EntityType.EntityFactory<SmallBird> factory = (type, level) -> new SmallBird(type, level, dove);
        PIGEON = Registry.register(BuiltInRegistries.ENTITY_TYPE, PIGEON_ID,
                EntityType.Builder.of(factory, MobCategory.MISC)
                        .sized(dove.width, dove.height).clientTrackingRange(8).updateInterval(3)
                        .build(ResourceKey.create(Registries.ENTITY_TYPE, PIGEON_ID)));
        FabricDefaultAttributeRegistry.register(PIGEON, SmallBird.attributes());
        ServerTickEvents.END_LEVEL_TICK.register(CitySpawner::tick);
        PigeonSounds.init();
    }
}
