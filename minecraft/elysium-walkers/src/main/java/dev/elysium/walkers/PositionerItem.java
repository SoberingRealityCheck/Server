package dev.elysium.walkers;

import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

/** Poses a standing walker's limbs. On a joint it bends that joint a step, sneaking bends it back; elsewhere on an arm it switches between holding still and swinging. */
public final class PositionerItem extends Item {
    static final double STEP = Math.toRadians(15);

    public PositionerItem(Properties p) { super(p); }

    @Override public InteractionResult useOn(UseOnContext c) {
        Level level = c.getLevel();
        Player player = c.getPlayer();
        if (player == null || !player.mayBuild()) return InteractionResult.PASS;
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        ConnectorEntity core = ConnectorEntity.holding(level, c.getClickedPos());
        String say = core == null ? "not_standing" : core.position(c.getClickedPos(), player.isShiftKeyDown() ? -STEP : STEP);
        if (!say.equals("bent") && !say.startsWith("arm")) { Signs.wrong(level, c.getClickedPos()); return InteractionResult.SUCCESS; }
        // An arm that holds still locks with a click, one that swings comes loose.
        level.playSound(null, c.getClickedPos(), say.equals("arm_holds") ? SoundEvents.IRON_TRAPDOOR_CLOSE : say.equals("arm_swings") ? SoundEvents.IRON_TRAPDOOR_OPEN : SoundEvents.COPPER_BULB_TURN_ON, SoundSource.BLOCKS, 0.7F, player.isShiftKeyDown() ? 0.9F : 1.2F);
        return InteractionResult.SUCCESS;
    }
}
