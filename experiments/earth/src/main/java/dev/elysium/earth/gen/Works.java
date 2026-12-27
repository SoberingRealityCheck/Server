package dev.elysium.earth.gen;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

/**
 * Parts of the Create mod for what the old world built: rails, tanks, plate, shafts. None of them turns. Create is an
 * option of the pack, so each part names a vanilla block to stand in for it. Mostly what its first tier
 * of machines is made of. The tram is the exception, on purpose: it can be taken apart for real train parts.
 */
final class Works {
    private static final Map<Block, Optional<String>> ENTITIES = new ConcurrentHashMap<>();

    /** Whether Create is in the pack. */
    static boolean there() { return BuiltInRegistries.BLOCK.containsKey(Identifier.fromNamespaceAndPath("create", "track")); }

    /** A part in a state given as name, value, name, value; or the other block where Create is not there. */
    static BlockState part(String name, BlockState otherwise, String... set) {
        Identifier id = Identifier.fromNamespaceAndPath("create", name);
        if (!BuiltInRegistries.BLOCK.containsKey(id)) return otherwise;
        BlockState state = BuiltInRegistries.BLOCK.getValue(id).defaultBlockState();
        for (int i = 0; i < set.length; i += 2) state = with(state, set[i], set[i + 1]);
        return state;
    }

    private static BlockState with(BlockState state, String name, String value) {
        Property<?> p = state.getBlock().getStateDefinition().getProperty(name);
        return p == null ? state : with(state, p, value);
    }

    private static <T extends Comparable<T>> BlockState with(BlockState state, Property<T> p, String value) {
        return p.getValue(value).map(v -> state.setValue(p, v)).orElse(state);
    }

    /** What a part keeps beside its block, or null: without it Create would not draw or join it until it was touched. */
    static CompoundTag entity(BlockState state, int x, int y, int z) {
        if (!state.hasBlockEntity()) return null;
        String id = ENTITIES.computeIfAbsent(state.getBlock(), b -> {
            if (!BuiltInRegistries.BLOCK.getKey(b).getNamespace().equals("create")) return Optional.empty();
            for (BlockEntityType<?> type : BuiltInRegistries.BLOCK_ENTITY_TYPE) if (type.isValid(state)) return Optional.of(BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(type).toString());
            return Optional.empty();
        }).orElse(null);
        if (id == null) return null;
        CompoundTag tag = new CompoundTag();
        tag.putString("id", id);
        tag.putInt("x", x); tag.putInt("y", y); tag.putInt("z", z);
        // A tank looks for the rest of itself when it first wakes.
        if (id.equals("create:fluid_tank")) tag.putBoolean("Uninitialized", true);
        return tag;
    }

    private Works() {}
}
