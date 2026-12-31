package dev.elysium.north;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.Heightmap;

import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

/** Caribou, musk oxen and moose. Where they live is in the regions' fauna lists (elysium-atlas/variants/db/ecoregions). */
public final class ElysiumNorth implements ModInitializer {
    public static final String ID = "elysium_north";
    static final TagKey<Block> GROUND = TagKey.create(Registries.BLOCK, id("northern_ground"));
    static final Map<String, SoundEvent> SOUNDS = new HashMap<>();
    public static EntityType<Caribou> CARIBOU;
    public static EntityType<MuskOx> MUSK_OX;
    public static EntityType<Moose> MOOSE;

    public static Identifier id(String path) { return Identifier.fromNamespaceAndPath(ID, path); }

    /** Lichen heath, moss, gravel bars and snow as well as grass, in daylight. */
    private static boolean spawns(EntityType<?> type, LevelAccessor level, EntitySpawnReason why, BlockPos pos, RandomSource random) {
        return level.getBlockState(pos.below()).is(GROUND) && (EntitySpawnReason.ignoresLightRequirements(why) || level.getRawBrightness(pos, 0) > 8);
    }

    /** back: where a rider sits, on one of ordinary size. */
    private static <T extends Grazer> EntityType<T> animal(String name, EntityType.EntityFactory<T> make, float width, float height, Vec3 back, Supplier<AttributeSupplier.Builder> stats) {
        var key = ResourceKey.create(Registries.ENTITY_TYPE, id(name));
        return Registry.register(BuiltInRegistries.ENTITY_TYPE, key, FabricEntityType.Builder.createMob(make, MobCategory.CREATURE, m -> m
                .defaultAttributes(stats).spawnPlacement(SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, ElysiumNorth::spawns))
                .sized(width, height).eyeHeight(height * 0.92f).passengerAttachments(back).clientTrackingRange(10).build(key));
    }

    @Override
    public void onInitialize() {
        for (String s : new String[]{"moose.idle", "moose.hurt", "moose.death", "moose.attack", "moose.bellow", "moose.calf_idle", "moose.calf_hurt",
                "moose.calf_death", "musk_ox.idle", "musk_ox.hurt", "caribou.idle", "caribou.hurt"})
            SOUNDS.put(s, Registry.register(BuiltInRegistries.SOUND_EVENT, id(s), SoundEvent.createVariableRangeEvent(id(s))));
        CARIBOU = animal("caribou", Caribou::new, 1.1f, 1.7f, new Vec3(0, 1.4, 0), Caribou::stats);
        MUSK_OX = animal("musk_ox", MuskOx::new, 1.5f, 1.7f, new Vec3(0, 1.65, -0.1), MuskOx::stats);
        MOOSE = animal("moose", Moose::new, 1.6f, 2.3f, new Vec3(0, 1.95, -0.25), Moose::stats);
    }
}
