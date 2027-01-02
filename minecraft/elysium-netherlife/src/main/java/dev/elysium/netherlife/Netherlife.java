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
import net.minecraft.world.entity.ai.attributes.Attributes;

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
    /** The rest, by name. */
    public static final Map<String, EntityType<? extends Mob>> KINDS = new java.util.LinkedHashMap<>();

    public static Identifier id(String path) { return Identifier.fromNamespaceAndPath(ID, path); }

    private static <T extends Mob> EntityType<T> add(String name, EntityType.EntityFactory<T> make, MobCategory kind, AttributeSupplier.Builder stats, UnaryOperator<EntityType.Builder<T>> size) {
        var key = ResourceKey.create(Registries.ENTITY_TYPE, id(name));
        EntityType<T> type = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, size.apply(EntityType.Builder.of(make, kind)).fireImmune().build(key));
        FabricDefaultAttributeRegistry.register(type, stats);
        return type;
    }

    @Override
    public void onInitialize() {
        for (String s : ("toad.idle toad.hurt dropbear.idle dropbear.hurt mosquito.loop mosquito.hurt mosquito.die moth.ambient moth.hurt moth.death vulture.idle vulture.hurt vessel.idle vessel.hurt vessel.die vessel.warn "
                + "voline.idle voline.hurt pyrno.idle pyrno.hurt giant.idle giant.hurt giant.die cerobeetle.idle cerobeetle.hurt cerobeetle.die warpbeetle.idle warpbeetle.hurt warpbeetle.die whisperer.idle whisperer.hurt whisperer.call vine.hurt vine.die vine.burst vine.down shroomloin.idle shroomloin.hurt shroomloin.die "
                + "glowsquito.idle glowsquito.hurt glowsquito.die blindsight.idle blindsight.hurt blindsight.die blindsight.leap froststalker.idle froststalker.hurt banshee.idle banshee.hurt banshee.die banshee.scream banshee.stun carcass.idle carcass.hurt carcass.die carcass.rise "
                + "embody.idle embody.hurt embody.die serpent.idle serpent.hurt stampede.idle stampede.hurt stampede.die stampede.hungry roller.idle roller.hurt roller.roll warphopper.idle warphopper.hurt warphopper.die spectre.idle spectre.hurt").split(" "))
            SOUNDS.put(s, Registry.register(BuiltInRegistries.SOUND_EVENT, id(s), SoundEvent.createVariableRangeEvent(id(s))));
        TOAD = add("toad", Toad::new, MobCategory.CREATURE, Toad.stats(), b -> b.sized(0.9f, 0.9f).eyeHeight(0.75f).clientTrackingRange(8));
        MOTH = add("moth", Moth::new, MobCategory.AMBIENT, Moth.stats(), b -> b.sized(0.9f, 1.1f).clientTrackingRange(6));
        DROPBEAR = add("dropbear", DropBear::new, MobCategory.MONSTER, DropBear.stats(), b -> b.sized(1.4f, 1.3f).eyeHeight(0.8f).clientTrackingRange(8).notInPeaceful());
        MOSQUITO = add("mosquito", Mosquito::new, MobCategory.MONSTER, Mosquito.stats(), b -> b.sized(0.9f, 0.9f).eyeHeight(0.5f).clientTrackingRange(8).notInPeaceful());
        foe("vulture", Soul.Vulture::new, Foe.stats(18, 0.3, 40), 0.9f, 1.1f);
        foe("vessel", Soul.Vessel::new, Foe.stats(44, 0.19, 24).add(Attributes.KNOCKBACK_RESISTANCE, 1), 1, 2.5f);
        foe("voline", Slag.Voline::new, Foe.stats(10, 0.3, 24), 0.5f, 0.55f);
        beast("pyrno", Slag.Pyrno::new, Beast.stats(50, 0.2).add(Attributes.KNOCKBACK_RESISTANCE, 0.7), 1.6f, 1.7f, 1.6f);
        foe("dwarf", Slag.Dwarf::new, Foe.stats(46, 0.21, 24).add(Attributes.KNOCKBACK_RESISTANCE, 0.8), 1.4f, 2.9f);
        foe("giant", Slag.Giant::new, Foe.stats(110, 0.2, 32).add(Attributes.KNOCKBACK_RESISTANCE, 1).add(Attributes.STEP_HEIGHT, 1.1), 1.6f, 4.9f);
        beast("cerobeetle", Forest.Cerobeetle::new, Beast.stats(40, 0.2), 1.7f, 1.4f, 1.3f);
        beast("warpbeetle", Forest.Warpbeetle::new, Beast.stats(16, 0.26), 0.8f, 0.6f, 0.5f);
        foe("whisperer", Forest.Whisperer::new, Foe.stats(28, 0.24, 28), 0.7f, 2.3f);
        foe("vine", Forest.Vine::new, Foe.stats(9, 0, 8).add(Attributes.KNOCKBACK_RESISTANCE, 1), 0.9f, 3.2f);
        beast("shroomloin", Forest.Shroomloin::new, Beast.stats(12, 0.25), 0.7f, 0.9f, 0.8f);
        foe("glowsquito", Hunters.Glowsquito::new, Foe.stats(10, 0.3, 24), 0.8f, 0.8f);
        foe("blindsight", Hunters.Blindsight::new, Foe.stats(26, 0.24, 20), 1, 0.9f);
        foe("froststalker", Hunters.Froststalker::new, Foe.stats(22, 0.33, 44), 0.9f, 1.2f);
        foe("banshee", City.Banshee::new, Foe.stats(26, 0.3, 30), 0.9f, 1.3f);
        foe("carcass", City.Carcass::new, Foe.stats(24, 0.27, 28), 0.6f, 1.9f);
        foe("embody", City.Embody::new, Foe.stats(16, 0.28, 24), 0.6f, 1);
        foe("serpent", Serpent::new, Foe.stats(60, 0.3, 40).add(Attributes.KNOCKBACK_RESISTANCE, 1), 1.1f, 1.1f);
        beast("stampede", Calm.Stampede::new, Beast.stats(40, 0.24).add(Attributes.STEP_HEIGHT, 1.1), 1.5f, 3.7f, 3.6f);
        beast("roller", Calm.Roller::new, Beast.stats(34, 0.2), 1.2f, 1.35f, 1.3f);
        beast("warphopper", Calm.Warphopper::new, Beast.stats(20, 0.24), 0.9f, 2.3f, 1.5f);
        beast("spectre", Calm.Spectre::new, Beast.stats(50, 0.3), 3, 0.8f, -2.2f);
        ServerTickEvents.END_LEVEL_TICK.register(Cast::tick);
    }

    private static <T extends Foe> void foe(String name, EntityType.EntityFactory<T> make, AttributeSupplier.Builder stats, float wide, float high) {
        KINDS.put(name, add(name, make, MobCategory.MONSTER, stats, b -> b.sized(wide, high).eyeHeight(high * 0.85f).clientTrackingRange(10).notInPeaceful()));
    }

    /** seat: how high over its feet a rider sits, or hangs. */
    private static <T extends Beast> void beast(String name, EntityType.EntityFactory<T> make, AttributeSupplier.Builder stats, float wide, float high, float seat) {
        KINDS.put(name, add(name, make, MobCategory.CREATURE, stats, b -> b.sized(wide, high).eyeHeight(high * 0.85f).passengerAttachments(seat).clientTrackingRange(10)));
    }
}
