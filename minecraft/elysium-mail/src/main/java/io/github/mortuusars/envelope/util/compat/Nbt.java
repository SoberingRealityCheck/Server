package io.github.mortuusars.envelope.util.compat;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityProcessor;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntitySpawnRequest;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.util.Optional;

/** Lets Envelope keep saving through compound tags while the game saves through ValueInput and ValueOutput. */
public final class Nbt {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final MapCodec<CompoundTag> WHOLE = MapCodec.assumeMapUnsafe(CompoundTag.CODEC);

    private Nbt() {
    }

    public static void write(ValueOutput output, CompoundTag tag) {
        output.store(WHOLE, tag);
    }

    public static CompoundTag read(ValueInput input) {
        return input.read(WHOLE).orElseGet(CompoundTag::new);
    }

    public static Tag saveItem(HolderLookup.Provider registries, ItemStack stack) {
        return ItemStack.OPTIONAL_CODEC.encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), stack).getOrThrow();
    }

    public static ItemStack loadItem(HolderLookup.Provider registries, @Nullable Tag tag) {
        if (tag == null) return ItemStack.EMPTY;
        return ItemStack.OPTIONAL_CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), tag)
              .resultOrPartial(LOGGER::error)
              .orElse(ItemStack.EMPTY);
    }

    public static Tag saveBlockPos(BlockPos pos) {
        return BlockPos.CODEC.encodeStart(NbtOps.INSTANCE, pos).getOrThrow();
    }

    public static Optional<BlockPos> loadBlockPos(CompoundTag tag, String key) {
        return tag.read(key, BlockPos.CODEC);
    }

    /** The entity with its type id, or null when the game refuses to save it. */
    public static @Nullable CompoundTag saveEntity(Entity entity) {
        try (ProblemReporter.ScopedCollector reporter = new ProblemReporter.ScopedCollector(entity.problemPath(), LOGGER)) {
            TagValueOutput output = TagValueOutput.createWithContext(reporter, entity.registryAccess());
            return entity.save(output) ? output.buildResult() : null;
        }
    }

    public static @Nullable Entity loadEntity(CompoundTag tag, Level level) {
        return EntityType.loadEntityRecursive(tag, level, new EntitySpawnRequest(EntitySpawnReason.LOAD, false), EntityProcessor.NOP);
    }

    public static Optional<EntityType<?>> entityType(CompoundTag tag) {
        return tag.read("id", EntityType.CODEC);
    }
}
