package dev.elysium.walkers;

import net.minecraft.network.chat.Component;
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
        level.playSound(null, c.getClickedPos(), SoundEvents.COPPER_BULB_TURN_ON, SoundSource.BLOCKS, 0.7F, player.isShiftKeyDown() ? 0.9F : 1.2F);
        player.sendOverlayMessage(Component.translatable("message.elysium_walkers." + say));
        return InteractionResult.SUCCESS;
    }
}
