package dev.elysium.gear;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Fire at a block within reach and swing from it. Jump slings you off with your speed; sneak just drops. */
public class GrapplingHookItem extends Item {
    public static final double RANGE = 56;
    private static final int COOLDOWN = 35;

    public GrapplingHookItem(Properties properties) { super(properties); }

    /** What the hook would catch, looking this way. The dots at the cursor (client/AimDots) ask the same question. */
    public static BlockHitResult aim(Level level, Player player, Vec3 eye, Vec3 look) {
        return level.clip(new ClipContext(eye, eye.add(look.scale(RANGE)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
    }

    private static boolean open(Level level, BlockPos p) {
        return level.getBlockState(p).getCollisionShape(level, p).isEmpty();
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        BlockHitResult hit = aim(level, player, player.getEyePosition(), player.getLookAngle());
        // nothing in reach: nothing happens, so no sound, arm swing, cooldown or wear
        if (hit.getType() == HitResult.Type.MISS) return InteractionResult.PASS;
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        float pitch = 0.9F + level.getRandom().nextFloat() * 0.2F;
        GrappleHook hook = new GrappleHook(ElysiumGear.HOOK, level);
        Vec3 at = hit.getLocation().add(hit.getDirection().getUnitVec3().scale(0.35));
        // caught a wall within reach of its top: pull to the lip and carry the player over it
        int ledge = -1;
        BlockPos block = hit.getBlockPos();
        if (hit.getDirection().getAxis().isHorizontal() && block.getY() + 1 - hit.getLocation().y < 1.5
                && open(level, block.above()) && open(level, block.above(2))) {
            at = new Vec3(at.x, block.getY() + 1.3, at.z);
            ledge = hit.getDirection().getOpposite().get2DDataValue();
        }
        // one rope at a time; a climb keeps counting from the ground it started on
        Vec3 from = player.position();
        for (GrappleHook old : server.getEntities(ElysiumGear.HOOK, h -> h.owner() == player)) {
            if (old.launch().y < from.y) from = old.launch();
            old.discard();
        }
        hook.attach(player, from, at, ledge);
        server.addFreshEntity(hook);
        level.playSound(null, player.blockPosition(), SoundEvents.CROSSBOW_SHOOT, SoundSource.PLAYERS, 0.6F, pitch * 1.3F);
        level.playSound(null, hit.getBlockPos(), SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 1.0F, pitch);
        player.getCooldowns().addCooldown(stack, COOLDOWN);
        player.awardStat(Stats.ITEM_USED.get(this));
        stack.hurtAndBreak(1, player, hand == InteractionHand.MAIN_HAND ? EquipmentSlot.MAINHAND : EquipmentSlot.OFFHAND);
        return InteractionResult.SUCCESS;
    }
}
