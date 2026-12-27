package io.github.mortuusars.envelope.world.entity.spawning;

import io.github.mortuusars.envelope.util.compat.Nbt;
import com.google.common.base.Preconditions;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.component.CustomData;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.util.List;
import java.util.Optional;
import java.util.function.Function;

public record SpawnableEntityData(CustomData data) {
    public static final Codec<SpawnableEntityData> CODEC =
                CustomData.CODEC.validate(data -> {
                    if (data.isEmpty()) return DataResult.error(() -> "Entity data cannot be empty.");
                    return DataResult.success(data);
                })
          .xmap(SpawnableEntityData::new, SpawnableEntityData::data);

    private static final Logger LOGGER = LogUtils.getLogger();

    @SuppressWarnings("deprecation")
    public SpawnableEntityData {
        Preconditions.checkArgument(!data.isEmpty(), "Entity data cannot be empty.");
        Preconditions.checkState(!data.copyTag().isEmpty(), "Entity tag cannot be empty.");
        Preconditions.checkState(data.copyTag().getString("id").isPresent(),
              "Entity tag does not contain an 'id': " + data.getClass());
    }

    public static SpawnableEntityData of(Entity entity, List<String> ignoredTags) {
        Preconditions.checkArgument(!entity.isRemoved(),
              "Cannot create SpawnableEntityData: entity '" + entity + "' is removed.");
        Preconditions.checkArgument(!entity.isPassenger(),
              "Cannot create SpawnableEntityData: entity '" + entity + "' is passenger.");
        Preconditions.checkArgument(entity.getType().canSerialize(),
              "Cannot create SpawnableEntityData: entity '" + entity + "' type is not serializable.");

        CompoundTag tag = Nbt.saveEntity(entity);

        if (tag == null) {
            tag = new CompoundTag();
            LOGGER.error("Failed to save entity '{}' to a tag. Entity is passenger, " +
                  "about to be removed or entity type is not serializable.", entity);
        }

        ignoredTags.forEach(tag::remove);
        return new SpawnableEntityData(CustomData.of(tag));
    }

    // --

    @SuppressWarnings("deprecation")
    public @Nullable Entity createEntity(ServerLevel level) {
        @Nullable Entity entity = Nbt.loadEntity(data.copyTag(), level);
        if (entity == null) {
            LOGGER.error("Failed to create spawnable entity. Tag: {}", data.copyTag());
        }
        return entity;
    }

    @SuppressWarnings("deprecation")
    public Optional<EntityType<?>> getEntityType() {
        return Nbt.entityType(data.copyTag());
    }
}