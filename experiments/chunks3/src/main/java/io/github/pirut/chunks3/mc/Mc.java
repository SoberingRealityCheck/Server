package io.github.pirut.chunks3.mc;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.IdMap;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import com.mojang.serialization.Codec;
import net.minecraft.world.level.chunk.Strategy;

import java.util.Set;

/**
 * Minecraft calls that changed between the versions Chunks3 builds for, in one place, so the rest
 * of the code reads the same on every version. See ../../../../../../../../preprocess.gradle.
 */
public final class Mc {
    private Mc() {}

    // --- Heights. 1.21.2 made the top inclusive (getMaxY) where it was exclusive (getMaxBuildHeight).

    /** One above the highest block a level holds: 1.21.1's {@code getMaxBuildHeight()}. */
    public static int maxBuildHeight(LevelHeightAccessor level) {
        return level.getMaxY() + 1;
    }

    /** One above the highest section: 1.21.1's {@code getMaxSection()}. */
    public static int maxSection(LevelHeightAccessor level) {
        return level.getMaxSectionY() + 1;
    }

    // --- Sections.

    private static final Strategy<BlockState> STATES = Strategy.createForBlockStates(Block.BLOCK_STATE_REGISTRY);

    /** A 16³ block palette filled with {@code fill}. */
    public static PalettedContainer<BlockState> states(BlockState fill) {
        return new PalettedContainer<>(fill, STATES);
    }

    /** A 4³ biome palette filled with {@code fill}. */
    public static PalettedContainer<Holder<Biome>> biomes(IdMap<Holder<Biome>> ids, Holder<Biome> fill) {
        return new PalettedContainer<>(fill, Strategy.createForBiomes(ids));
    }

    /** An empty section: air, and plains. */
    public static LevelChunkSection emptySection(Registry<Biome> biomes) {
        return new LevelChunkSection(states(Blocks.AIR.defaultBlockState()), biomes(biomes.asHolderIdMap(), biomes.getOrThrow(Biomes.PLAINS)));
    }

    /** The disk codec for a section's blocks. */
    public static Codec<PalettedContainer<BlockState>> statesCodec() {
        return PalettedContainer.codecRW(BlockState.CODEC, STATES, Blocks.AIR.defaultBlockState());
    }

    /** The disk codec for a section's biomes. */
    public static Codec<PalettedContainerRO<Holder<Biome>>> biomesCodec(Registry<Biome> biomes) {
        return PalettedContainer.codecRO(biomes.holderByNameCodec(), Strategy.createForBiomes(biomes.asHolderIdMap()), biomes.getOrThrow(Biomes.PLAINS));
    }

    // --- Registries.

    /** The entry named {@code id}, or null. */
    public static <T> T value(Registry<T> registry, Identifier id) {
        return registry.getValue(id);
    }

    // --- Entities.

    /** An entity (with its passengers) from its saved tag, or null. */
    public static net.minecraft.world.entity.Entity loadEntity(net.minecraft.nbt.CompoundTag tag, ServerLevel level) {
        return net.minecraft.world.entity.EntityType.loadEntityRecursive(tag, level,
                new net.minecraft.world.entity.EntitySpawnRequest(net.minecraft.world.entity.EntitySpawnReason.LOAD, false), e -> e);
    }

    /** An entity saved as a passenger would be (with its own passengers), or null if it is not saved so. */
    public static net.minecraft.nbt.CompoundTag saveEntity(net.minecraft.world.entity.Entity entity) {
        var out = net.minecraft.world.level.storage.TagValueOutput.createWithContext(net.minecraft.util.ProblemReporter.DISCARDING, entity.registryAccess());
        return entity.saveAsPassenger(out) ? out.buildResult() : null;
    }

    // --- Players and the server.

    public static MinecraftServer server(ServerPlayer player) {
        return player.level().getServer();
    }

    /** Moves a player, to another level too, facing {@code yaw} and {@code pitch}. */
    public static void teleport(ServerPlayer player, ServerLevel level, double x, double y, double z, float yaw, float pitch) {
        player.teleportTo(level, x, y, z, Set.of(), yaw, pitch, true);
    }

    /** Whether a player may use operator commands (permission level 2). */
    public static boolean isOperator(ServerPlayer player) {
        return player.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER);
    }

    /** Whether a player owns a singleplayer (or LAN) world. */
    public static boolean isSingleplayerOwner(MinecraftServer server, ServerPlayer player) {
        return server.isSingleplayerOwner(player.nameAndId());
    }

    /** The spawnRadius (respawn radius) game rule. */
    public static int spawnRadius(ServerLevel level) {
        return level.getGameRules().get(net.minecraft.world.level.gamerules.GameRules.RESPAWN_RADIUS);
    }

    /** The randomTickSpeed game rule. */
    public static int randomTickSpeed(ServerLevel level) {
        return level.getGameRules().get(net.minecraft.world.level.gamerules.GameRules.RANDOM_TICK_SPEED);
    }

    /** Whether mobs may spawn in a chunk (it is in range of a player and ticking). */
    public static boolean canSpawnIn(ServerLevel level, net.minecraft.world.level.ChunkPos chunk) {
        return level.canSpawnEntitiesInChunk(chunk);
    }

    /** Where the world spawn is. */
    public static BlockPos sharedSpawn(ServerLevel level) {
        return level.getRespawnData().pos();
    }
}
