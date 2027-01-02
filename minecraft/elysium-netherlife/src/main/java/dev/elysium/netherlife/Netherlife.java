package dev.elysium.netherlife;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;

import java.util.HashMap;
import java.util.Map;
import java.util.function.UnaryOperator;

/** The Nether's own creatures. What lives where is in {@link Cast}. */
public final class Netherlife implements ModInitializer {
    public static final String ID = "elysium_netherlife";
    static final Map<String, SoundEvent> SOUNDS = new HashMap<>();
    public static EntityType<Toad> TOAD;
    public static EntityType<Moth> MOTH;
    public static EntityType<DropBear> DROPBEAR;
    public static EntityType<Mosquito> MOSQUITO;

    public static Identifier id(String path) { return Identifier.fromNamespaceAndPath(ID, path); }

    private static <T extends Mob> EntityType<T> add(String name, EntityType.EntityFactory<T> make, MobCategory kind, AttributeSupplier.Builder stats, UnaryOperator<EntityType.Builder<T>> size) {
        var key = ResourceKey.create(Registries.ENTITY_TYPE, id(name));
        EntityType<T> type = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, size.apply(EntityType.Builder.of(make, kind)).fireImmune().build(key));
        FabricDefaultAttributeRegistry.register(type, stats);
        return type;
    }

    @Override
    public void onInitialize() {
        for (String s : new String[]{"toad.idle", "toad.hurt", "dropbear.idle", "dropbear.hurt", "mosquito.loop", "mosquito.hurt", "mosquito.die", "moth.ambient", "moth.hurt", "moth.death"})
            SOUNDS.put(s, Registry.register(BuiltInRegistries.SOUND_EVENT, id(s), SoundEvent.createVariableRangeEvent(id(s))));
        TOAD = add("toad", Toad::new, MobCategory.CREATURE, Toad.stats(), b -> b.sized(0.9f, 0.9f).eyeHeight(0.75f).clientTrackingRange(8));
        MOTH = add("moth", Moth::new, MobCategory.AMBIENT, Moth.stats(), b -> b.sized(0.9f, 1.1f).clientTrackingRange(6));
        DROPBEAR = add("dropbear", DropBear::new, MobCategory.MONSTER, DropBear.stats(), b -> b.sized(1.4f, 1.3f).eyeHeight(0.8f).clientTrackingRange(8).notInPeaceful());
        MOSQUITO = add("mosquito", Mosquito::new, MobCategory.MONSTER, Mosquito.stats(), b -> b.sized(0.9f, 0.9f).eyeHeight(0.5f).clientTrackingRange(8).notInPeaceful());
        ServerTickEvents.END_LEVEL_TICK.register(Cast::tick);
    }
}
