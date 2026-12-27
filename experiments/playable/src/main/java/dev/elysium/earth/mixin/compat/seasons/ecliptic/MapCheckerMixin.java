package dev.elysium.earth.mixin.compat.seasons.ecliptic;

import com.llamalad7.mixinextras.sugar.Local;
import com.teamtea.eclipticseasons.common.core.map.BiomeHolder;
import com.teamtea.eclipticseasons.common.core.map.MapChecker;
import com.teamtea.eclipticseasons.common.registry.AttachmentRegistry;
import dev.elysium.earth.compat.SnowCover;
import dev.elysium.earth.compat.SnowLine;
import io.github.pirut.chunks3.CubeWorld;
import dev.elysium.earth.gen.Patience;
import io.github.pirut.chunks3.CubicLevel;
import io.github.pirut.chunks3.ServerCubeWorld;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Ecliptic Seasons' ground heights and surface biomes, read from the cubes. It reads and caches them by chunk,
 * and a cubic level's chunks hold nothing.
 */
@Mixin(MapChecker.class)
abstract class MapCheckerMixin {
    /** How far a river or beach looks for the biome whose weather it shares, in steps of 16 blocks. */
    @Unique private static final int NEIGHBOUR_STEPS = 4;

    @Inject(method = "tickLevel", at = @At("HEAD"))
    private static void elysium$snowLine(Level level, CallbackInfo info) {
        if (level.getGameTime() % 20 == 0) SnowLine.update(level);
    }

    /** The highest block snow comes to rest on. */
    @Unique private static int elysium$height(CubeWorld cubes, BlockPos pos) {
        if (!cubes.isOwnerThread()) return pos.getY();
        int top = cubes.heightTop(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ());
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(pos.getX(), top, pos.getZ());
        for (int low = top - 64; at.getY() > low && cubes.isLoaded(at); at.move(Direction.DOWN)) {
            if (MapChecker.solidTest(cubes.getBlockState(at))) return at.getY();
        }
        return top;
    }

    @Unique private static CubeWorld elysium$cubes(Level level, BlockPos pos) {
        return level == null ? null : CubicLevel.at(level, pos.getX(), pos.getZ());
    }

    @Inject(method = "getSurfaceOrUpdate", at = @At("HEAD"), cancellable = true)
    private static void elysium$surface(Level level, BlockPos pos, boolean force, int type, CallbackInfoReturnable<Integer> info) {
        CubeWorld cubes = elysium$cubes(level, pos);
        if (cubes != null) info.setReturnValue(type == 0 ? elysium$height(cubes, pos) : MapChecker.biomeToId(level, elysium$biome(level, cubes, pos).value()));
    }

    @Inject(method = {"getHeightSafe", "getMCHeightWithCheck(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)I"}, at = @At("HEAD"), cancellable = true)
    private static void elysium$height(Level level, BlockPos pos, CallbackInfoReturnable<Integer> info) {
        CubeWorld cubes = elysium$cubes(level, pos);
        if (cubes != null) info.setReturnValue(elysium$height(cubes, pos));
    }

    @Inject(method = "getVanillaSolidHeightOrSelf", at = @At("HEAD"), cancellable = true)
    private static void elysium$solidHeight(Level level, BlockPos pos, CallbackInfoReturnable<Integer> info) {
        CubeWorld cubes = elysium$cubes(level, pos);
        if (cubes != null && cubes.isOwnerThread()) info.setReturnValue(cubes.heightTop(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ()) + 1);
    }

    @Unique private static Holder<Biome> elysium$biome(Level level, CubeWorld cubes, BlockPos pos) {
        if (!cubes.isOwnerThread()) return level.getBiome(pos);
        Holder<Biome> own = level.getBiome(pos.atY(cubes.skyTop(pos.getX(), pos.getZ()) + 1));
        if (!MapChecker.isSmallBiome(own)) return own;
        for (int step = 1; step <= NEIGHBOUR_STEPS; step++) for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos near = pos.relative(side, step * 16);
            Holder<Biome> biome = level.getBiome(near.atY(cubes.skyTop(near.getX(), near.getZ()) + 1));
            if (!MapChecker.isSmallBiome(biome)) return biome;
        }
        return own;
    }

    /**
     * The biomes of a chunk are listed as it loads, on the server thread. Land that is not here yet held everyone up a
     * second and a half for every tile; its list stays as it was and is made when the chunk loads next.
     */
    @Inject(method = "getOrUpdateChunkBiomeData", at = @At("HEAD"), cancellable = true)
    private static void elysium$laterBiomes(ServerLevel level, ChunkAccess chunk, ChunkPos pos, CallbackInfoReturnable<BiomeHolder> info) {
        if (!(CubicLevel.of(level) instanceof ServerCubeWorld cubes) || !cubes.isOwnerThread()) return;
        int x = pos.getMinBlockX(), z = pos.getMinBlockZ();
        boolean here = Patience.during(true, () -> {
            for (int i = 0; i < 4; i++) if (cubes.skyTop(x + 15 * (i & 1), z + 15 * (i >> 1)) < CubeWorld.MIN_Y) return false;
            return true;
        });
        if (!here) info.setReturnValue(((AttachmentTarget) chunk).getAttachedOrCreate(AttachmentRegistry.BIOME_HOLDER));
    }

    @Inject(method = {"getSurfaceBiome(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/core/Holder;", "getUnCachedSurfaceBiome"},
            at = @At("HEAD"), cancellable = true)
    private static void elysium$surfaceBiome(Level level, BlockPos pos, CallbackInfoReturnable<Holder<Biome>> info) {
        CubeWorld cubes = elysium$cubes(level, pos);
        if (cubes != null) info.setReturnValue(elysium$biome(level, cubes, pos));
    }

    @Inject(method = "getSurfaceBiomeByChunk", at = @At("HEAD"), cancellable = true)
    private static void elysium$surfaceBiome(Level level, LevelChunk chunk, BlockPos pos, CallbackInfoReturnable<Holder<Biome>> info) {
        CubeWorld cubes = elysium$cubes(level, pos);
        if (cubes != null) info.setReturnValue(elysium$biome(level, cubes, pos));
    }

    @Inject(method = "isAboveSnowLine(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/level/biome/Biome;Lnet/minecraft/core/BlockPos;)Z",
            at = @At("HEAD"), cancellable = true)
    private static void elysium$snowLine(Level level, Biome biome, BlockPos pos, CallbackInfoReturnable<Boolean> info) {
        if (biome.hasPrecipitation() && CubicLevel.of(level) != null && SnowLine.above(pos, !level.isClientSide())) info.setReturnValue(true);
    }

    /** Whoever asks without a view of the land, as the server does, gets the same drifts without the slopes. */
    @ModifyVariable(method = {
            "shouldSnowAt(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/util/RandomSource;J)Z",
            "shouldSnowAt(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;ILnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/util/RandomSource;J)Z"},
            at = @At("HEAD"), argsOnly = true)
    private static long elysium$need(long seed, @Local(argsOnly = true) Level level, @Local(argsOnly = true) BlockPos pos) {
        return CubicLevel.of(level) == null ? seed : (long) SnowCover.need(level, pos.getX(), pos.getZ());
    }
}
