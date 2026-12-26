package dev.elysium.longlegs;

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

/** Sculk longlegs: blind, many-limbed things that climb about the buried computers and grope for whatever they hear. */
public final class ElysiumLonglegs implements ModInitializer {
    public static final String ID = "elysium_longlegs";
    public static EntityType<Longlegs> LONGLEGS;

    public static Identifier id(String path) { return Identifier.fromNamespaceAndPath(ID, path); }

    @Override
    public void onInitialize() {
        var key = ResourceKey.create(Registries.ENTITY_TYPE, id("longlegs"));
        LONGLEGS = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.of(Longlegs::new, MobCategory.MONSTER)
                .sized(0.9f, 0.9f).eyeHeight(0.45f).clientTrackingRange(8).notInPeaceful().build(key));
        FabricDefaultAttributeRegistry.register(LONGLEGS, Longlegs.attributes());
        ServerTickEvents.END_LEVEL_TICK.register(Lairs::tick);
    }
}
