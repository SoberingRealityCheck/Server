package dev.elysium.pottery;

import dev.elysium.pottery.clay.Glaze;
import dev.elysium.pottery.clay.Pot;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.UseOnContext;

/** A bowl of glaze, enough for several coats. Used on a pot it covers it down to where it was touched; crouching pours it down one side. */
public final class GlazeItem extends Item {
    public GlazeItem(Properties p) { super(p); }

    @Override public InteractionResult useOn(UseOnContext c) {
        var level = c.getLevel();
        var pos = c.getClickedPos();
        Player player = c.getPlayer();
        ItemStack bowl = c.getItemInHand();
        Glaze glaze = bowl.get(ElysiumPottery.GLAZE);
        if (glaze == null || player == null || !player.mayBuild() || !(level.getBlockEntity(pos) instanceof PotEntity e) || e.pot() == null) return InteractionResult.PASS;
        Pot pot = e.pot();
        if (pot.firing() != null && !pot.coats().isEmpty() || pot.coats().size() >= Glazing.COATS || !e.contents().isEmpty()) {      // fired, thick with it, or full
            level.playSound(player, pos, SoundEvents.DECORATED_POT_INSERT_FAIL, SoundSource.BLOCKS, .6f, 1);
            return InteractionResult.SUCCESS;
        }
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        var at = c.getClickLocation();
        float up = c.getClickedFace() == Direction.UP ? 0 : (float) (at.y - pos.getY()) * 16;
        double dx = at.x - pos.getX() - .5 - e.x() / 16, dz = at.z - pos.getZ() - .5 - e.z() / 16;
        float angle = (float) ((Math.atan2(dz, dx) + Math.toRadians(e.turn())) / (2 * Math.PI));
        boolean pour = player.isSecondaryUseActive();
        e.change(Glazing.coat(pot, glaze, pour && c.getClickedFace() == Direction.UP ? pot.height() * .45f : up, angle - (float) Math.floor(angle), pour));
        level.playSound(null, pos, pour ? SoundEvents.BUCKET_EMPTY : SoundEvents.BOTTLE_EMPTY, SoundSource.BLOCKS, .7f, .9f);
        if (!player.hasInfiniteMaterials()) {
            bowl.setDamageValue(bowl.getDamageValue() + 1);
            if (bowl.getDamageValue() >= bowl.getMaxDamage()) player.setItemInHand(c.getHand(), new ItemStack(Items.BOWL));
        }
        return InteractionResult.SUCCESS;
    }
}
