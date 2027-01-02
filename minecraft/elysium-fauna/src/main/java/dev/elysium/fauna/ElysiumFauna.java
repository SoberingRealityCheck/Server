package dev.elysium.fauna;

import com.mojang.serialization.Codec;
import dev.elysium.guide.Regions;
import dev.elysium.guide.Spyglass;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.random.Weighted;
import net.minecraft.util.random.WeightedList;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.MobSpawnSettings.SpawnerData;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Gives every animal the form of the region it was born in, for life, and keeps animals out of regions where they don't live. */
public final class ElysiumFauna implements ModInitializer {
    public static final Logger LOG = LoggerFactory.getLogger("elysium_fauna");
    /** The form an animal was given, kept with it and known to every player near it. */
    public static AttachmentType<String> FORM;

    @Override
    public void onInitialize() {
        Forms.load();
        FORM = AttachmentRegistry.create(Identifier.fromNamespaceAndPath("elysium_fauna", "form"),
                b -> b.persistent(Codec.STRING).syncWith(ByteBufCodecs.STRING_UTF8, AttachmentSyncPredicate.all()));
        ServerEntityEvents.ENTITY_LOAD.register(ElysiumFauna::settle);
        Spyglass.forms(ElysiumFauna::form);
        if (FabricLoader.getInstance().isModLoaded("elysium_seasonal_spawns")) HerdRule.set();
        LOG.info("{} regional animals", Forms.count());
    }

    private static void settle(Entity e, ServerLevel level) {
        if (level.dimension() != Level.OVERWORLD || !(e instanceof LivingEntity) || e instanceof Player) return;
        AttachmentTarget keeper = (AttachmentTarget) e;
        String old = keeper.getAttached(FORM);
        if (old != null && Forms.get(old) != null) return;
        Forms.Form form = Forms.choose(e, region(level, e.getX(), e.getZ()));
        if (form != null) keeper.setAttached(FORM, form.id());
    }

    /** The id of an animal's form, or null. */
    public static String form(Entity e) { return ((AttachmentTarget) e).getAttached(FORM); }

    // ---- who lives where

    private static boolean told;

    /** The region of a place, or 0 when its land hasn't arrived yet: the animal is then given its form when it loads again. */
    private static int region(ServerLevel level, double x, double z) {
        try {
            return Regions.at(level, x, z);
        } catch (RuntimeException e) {
            if (!told) LOG.warn("no region yet at {}, {}", x, z, e);
            told = true;
            return 0;
        }
    }

    private record Key(int region, WeightedList<SpawnerData> list) {
        @Override public int hashCode() { return region * 31 + System.identityHashCode(list); }
        @Override public boolean equals(Object o) { return o instanceof Key k && k.region == region && k.list == list; }
    }
    private static final Map<Key, WeightedList<SpawnerData>> LISTS = new ConcurrentHashMap<>();

    /**
     * A biome's animals less those that don't live in the region. Rivers have one biome from Alaska to Panama, and land takes its fish
     * and insects from its parent biome, so this is where alligators are kept out of the Colorado. Monsters are left alone.
     */
    public static WeightedList<SpawnerData> here(ServerLevel level, MobCategory category, int x, int z, WeightedList<SpawnerData> list) {
        if (category == MobCategory.MONSTER || category == MobCategory.MISC || list.isEmpty() || level.dimension() != Level.OVERWORLD) return list;
        int region = region(level, x, z);
        if (!Forms.written(region)) return list;
        return LISTS.computeIfAbsent(new Key(region, list), k -> {
            List<Weighted<SpawnerData>> left = list.unwrap().stream()
                    .filter(w -> !Spawns.ANIMALS.contains(w.value().type().getCategory().getName()) || Forms.lives(region, BuiltInRegistries.ENTITY_TYPE.getKey(w.value().type()).toString())).toList();
            return left.size() == list.unwrap().size() ? list : WeightedList.of(left);
        });
    }

    static boolean lives(ServerLevel level, int x, int z, net.minecraft.world.entity.EntityType<?> type) {
        return Forms.lives(region(level, x, z), BuiltInRegistries.ENTITY_TYPE.getKey(type).toString());
    }

    /** Herds draw their animal from the biome's list themselves. In a class of its own: that mod is optional. */
    private static final class HerdRule {
        static void set() { elysium.seasonalspawns.HerdSpawns.only(ElysiumFauna::lives); }
    }

    private static final class Spawns {
        /** Modded categories with one creature each, such as rascals and glares, are no region's animals. */
        static final List<String> ANIMALS = List.of("creature", "ambient", "water_ambient", "water_creature", "axolotls", "wilderwild:butterfly", "wilderwild:firefly", "wilderwild:crab");
    }
}
