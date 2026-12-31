package dev.elysium.gear;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * Carbon Leather, the late upgrade of Tattered Leather. Its numbers and the mask's and trousers' help in water are
 * components on the recipes (tools/gen_data.py). Here: the pauldron's bracers grip a wall (sneak in the air), and the
 * boots run along one (sprint beside it, holding toward it) and kick off one (jump in the air). The player's own game moves them
 * (client/Walls); the server spares them the fall and lets others hear it.
 */
public final class CarbonLeather {
    public static final Identifier ASSET = ElysiumGear.id("carbon_leather");
    /** How near a wall counts as touching it. */
    private static final double REACH = 0.12, LAG_REACH = 0.9;
    /** Falling slower than this, blocks a tick, a grip has caught you. */
    private static final double CAUGHT = 0.45;

    private CarbonLeather() {}

    /** Client to server: kicked off a wall. */
    public record KickPayload() implements CustomPacketPayload {
        public static final Type<KickPayload> TYPE = new Type<>(ElysiumGear.id("wall_kick"));
        public static final StreamCodec<RegistryFriendlyByteBuf, KickPayload> CODEC = StreamCodec.unit(new KickPayload());

        @Override
        public Type<KickPayload> type() { return TYPE; }
    }

    /** Client to server: a footfall on a wall, sent every few ticks of a run. */
    public record StepPayload() implements CustomPacketPayload {
        public static final Type<StepPayload> TYPE = new Type<>(ElysiumGear.id("wall_step"));
        public static final StreamCodec<RegistryFriendlyByteBuf, StepPayload> CODEC = StreamCodec.unit(new StepPayload());

        @Override
        public Type<StepPayload> type() { return TYPE; }
    }

    public static boolean is(ItemStack stack) {
        Equippable worn = stack.get(DataComponents.EQUIPPABLE);
        return worn != null && worn.assetId().isPresent() && worn.assetId().get().identifier().equals(ASSET);
    }

    public static boolean wears(Player p, EquipmentSlot slot) { return is(p.getItemBySlot(slot)); }

    /** In the air under their own power, where a wall could help. */
    public static boolean loose(Player p) {
        return !p.onGround() && !p.isInWater() && !p.isInLava() && !p.isPassenger() && !p.isSpectator()
                && !p.getAbilities().flying && !p.isFallFlying() && !p.onClimbable();
    }

    /** Is there a wall on this side, somewhere between the shins and the chest? */
    public static boolean wall(Player p, Direction side) { return wall(p, side, REACH); }

    public static boolean wall(Player p, Direction side, double reach) {
        AABB body = p.getBoundingBox();
        AABB middle = new AABB(body.minX, body.minY + 0.3, body.minZ, body.maxX, body.minY + 1.2, body.maxZ);
        return !p.level().noBlockCollision(p, middle.move(side.getStepX() * reach, 0, side.getStepZ() * reach));
    }

    private static Direction any(Player p, double reach) {
        for (Direction d : Direction.Plane.HORIZONTAL) if (wall(p, d, reach)) return d;
        return null;
    }

    static void register() {
        PayloadTypeRegistry.serverboundPlay().register(KickPayload.TYPE, KickPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(KickPayload.TYPE, (payload, context) -> kicked(context.player()));
        PayloadTypeRegistry.serverboundPlay().register(StepPayload.TYPE, StepPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(StepPayload.TYPE, (payload, context) -> stepped(context.player()));
        ServerTickEvents.END_LEVEL_TICK.register(level -> level.players().forEach(p -> grip(level, p)));
    }

    private static void kicked(ServerPlayer p) {
        if (!wears(p, EquipmentSlot.FEET) || !loose(p)) return;
        Direction side = any(p, LAG_REACH);
        if (side == null) return;
        p.resetFallDistance();
        dust(p.level(), p, side, 8 + p.getRandom().nextInt(5));
        p.level().playSound(p, p.getX(), p.getY(), p.getZ(), SoundEvents.GOAT_LONG_JUMP, SoundSource.PLAYERS,
                0.5F, 1.1F + p.getRandom().nextFloat() * 0.3F);
    }

    private static void stepped(ServerPlayer p) {
        if (!wears(p, EquipmentSlot.FEET) || !loose(p)) return;
        Direction side = any(p, LAG_REACH);
        if (side == null) return;
        p.resetFallDistance();
        dust(p.level(), p, side, 2 + p.getRandom().nextInt(3));
        footfall(p, side, p);
    }

    /** The wall's own footstep; the runner's game plays theirs, so the server leaves them out. */
    public static void footfall(Player p, Direction side, Player except) {
        BlockState wall = p.level().getBlockState(at(p, side));
        if (!wall.isAir()) p.level().playSound(except, p.getX(), p.getY(), p.getZ(), wall.getSoundType().getStepSound(), SoundSource.PLAYERS,
                0.3F, 0.9F + p.getRandom().nextFloat() * 0.25F);
    }

    private static void grip(ServerLevel level, ServerPlayer p) {
        if (!p.getLastClientInput().shift() || !wears(p, EquipmentSlot.CHEST) || !loose(p)) return;
        double down = -p.getKnownMovement().y;
        Direction side = down <= 0 ? null : any(p, REACH * 2);
        if (side == null) return;
        if (down < CAUGHT) p.resetFallDistance();
        if (p.tickCount % 3 == 0) dust(level, p, side, 1 + (int) (down * 6));
        if (p.tickCount % 6 == 0) {
            BlockState wall = level.getBlockState(at(p, side));
            if (!wall.isAir()) level.playSound(null, p.getX(), p.getY(), p.getZ(), wall.getSoundType().getHitSound(), SoundSource.PLAYERS,
                    0.25F + (float) Math.min(0.4, down * 0.4), 0.7F + p.getRandom().nextFloat() * 0.3F);
        }
    }

    private static BlockPos at(Player p, Direction side) {
        return BlockPos.containing(p.getX() + side.getStepX() * 0.6, p.getY() + 0.7, p.getZ() + side.getStepZ() * 0.6);
    }

    private static void dust(ServerLevel level, Player p, Direction side, int count) {
        BlockState wall = level.getBlockState(at(p, side));
        if (!wall.isAir()) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, wall),
                p.getX() + side.getStepX() * 0.2, p.getY() + 0.5, p.getZ() + side.getStepZ() * 0.2, count,
                side.getStepX() == 0 ? 0.12 : 0.02, 0.3, side.getStepZ() == 0 ? 0.12 : 0.02, 0.05);      // in front of the wall: inside it they'd be black
    }
}
