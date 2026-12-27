package dev.elysium.atlas.bonfire;

import dev.elysium.atlas.mixin.ServerPlayerRestInvoker;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Optional;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.phys.Vec3;

/**
 * Resting at a bonfire makes it where a player wakes after dying, as a bed does, and whichever was used last wins. A
 * fire found out or gone falls back to the bed it took over from.
 */
public final class Rest {
    private static final AttachmentType<ServerPlayer.RespawnConfig> BED = AttachmentRegistry.create(
            Identifier.fromNamespaceAndPath("elysium_atlas", "bed_before_fire"),
            b -> b.persistent(ServerPlayer.RespawnConfig.CODEC).copyOnDeath());
    private static final AttachmentType<GlobalPos> FIRE = AttachmentRegistry.create(
            Identifier.fromNamespaceAndPath("elysium_atlas", "rested_fire"),
            b -> b.persistent(GlobalPos.CODEC).copyOnDeath());

    private Rest() {}

    /** Loads this class early, so the attachments exist before any player's save is read. */
    static void register() {}

    public static boolean burning(BlockState state) {
        return state.is(Bonfire.KINDLED) && state.getValue(CampfireBlock.LIT);
    }

    static void rest(ServerPlayer player, ServerLevel level, BlockPos pos) {
        ReturnBone.relight(player);
        if (level.dimension() != Level.OVERWORLD) return;          // where a bed would not take, nor does a fire
        AttachmentTarget kept = (AttachmentTarget) (Object) player;
        ServerPlayer.RespawnConfig now = player.getRespawnConfig();
        if (now == null) kept.removeAttached(BED);
        else if (!isFire(player, now)) kept.setAttached(BED, now);
        kept.setAttached(FIRE, GlobalPos.of(level.dimension(), pos.immutable()));
        player.setRespawnPosition(new ServerPlayer.RespawnConfig(
                LevelData.RespawnData.of(level.dimension(), pos.immutable(), player.getYRot(), 0), false), true);
        level.playSound(null, pos, SoundEvents.RESPAWN_ANCHOR_SET_SPAWN, SoundSource.BLOCKS, 0.6f, 0.8f);
    }

    private static boolean isFire(ServerPlayer player, ServerPlayer.RespawnConfig config) {
        return config.respawnData().globalPos().equals(((AttachmentTarget) (Object) player).getAttached(FIRE));
    }

    /** After the fire a player rested at has failed them: go back to the bed. True if there was one. */
    public static boolean backToBed(ServerPlayer player) {
        AttachmentTarget kept = (AttachmentTarget) (Object) player;
        ServerPlayer.RespawnConfig now = player.getRespawnConfig(), bed = kept.getAttached(BED);
        if (now == null || bed == null || !isFire(player, now)) return false;
        kept.removeAttached(BED);
        kept.removeAttached(FIRE);
        player.setRespawnPosition(bed, false);
        return true;
    }

    /** Where to stand beside a burning bonfire at {@code pos}, in the form vanilla's respawn wants. */
    public static Optional<Object> beside(ServerLevel level, BlockPos pos) {
        return RespawnAnchorBlock.findStandUpPosition(EntityTypes.PLAYER, level, pos).map(stand -> posAngle(stand, pos));
    }

    /** The place to stand by the fire at {@code pos}, loading it first if need be; empty if it no longer burns. */
    static Optional<Vec3> home(ServerLevel level, BlockPos pos) {
        var config = new ServerPlayer.RespawnConfig(LevelData.RespawnData.of(level.dimension(), pos, 0, 0), false);
        // the respawn check itself: it loads the ground round the place, which a far fire needs
        Optional<?> found = ServerPlayerRestInvoker.elysium$findRespawn(level, config, true);
        if (found.isEmpty() || !burning(level.getBlockState(pos))) return Optional.empty();
        try {
            return Optional.of((Vec3) POSITION.invoke(found.get()));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    // Vanilla keeps the answer of a respawn check in a private record.
    private static final Constructor<?> POS_ANGLE;
    private static final Method POSITION;
    static {
        try {
            Class<?> type = Class.forName("net.minecraft.server.level.ServerPlayer$RespawnPosAngle");
            POS_ANGLE = type.getDeclaredConstructor(Vec3.class, float.class, float.class);
            POS_ANGLE.setAccessible(true);
            POSITION = type.getDeclaredMethod("position");
            POSITION.setAccessible(true);
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private static Object posAngle(Vec3 stand, BlockPos fire) {
        Vec3 to = Vec3.atBottomCenterOf(fire).subtract(stand);
        float yaw = (float) Math.toDegrees(Math.atan2(to.z, to.x)) - 90;          // facing the fire
        try {
            return POS_ANGLE.newInstance(stand, yaw, 0f);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
