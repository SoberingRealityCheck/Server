package dev.elysium.atlas.orbit;

import java.util.Set;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;

/** Registry entries for the station's lift vent. */
public final class Lifts {
    private Lifts() {}

    public static Block VENT;
    public static BlockEntityType<LiftVent.Watch> TYPE;

    public static void register() {
        Identifier id = Identifier.fromNamespaceAndPath("elysium_atlas", "lift_vent");
        // unbreakable, so no floor can be skipped by digging its vent out
        VENT = Registry.register(BuiltInRegistries.BLOCK, id, new LiftVent(BlockBehaviour.Properties.of()
                .setId(ResourceKey.create(Registries.BLOCK, id)).strength(-1f, 3600000f).noLootTable()
                .sound(SoundType.METAL).lightLevel(s -> s.getValue(LiftVent.OPEN) ? 10 : 0)));
        TYPE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id, new BlockEntityType<>(LiftVent.Watch::new, Set.of(VENT)));
    }
}
