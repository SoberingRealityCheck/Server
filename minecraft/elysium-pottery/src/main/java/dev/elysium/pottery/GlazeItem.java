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
        String no = pot.firing() != null && !pot.coats().isEmpty() ? "done" : pot.coats().size() >= Glazing.COATS ? "thick" : e.contents().isEmpty() ? null : "full";
        if (no != null) { if (!level.isClientSide()) player.sendOverlayMessage(Component.translatable("glaze.elysium_pottery." + no)); return InteractionResult.SUCCESS; }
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

    @Override public void appendHoverText(ItemStack s, TooltipContext c, TooltipDisplay shown, Consumer<Component> out, TooltipFlag flag) {
        Glaze g = s.get(ElysiumPottery.GLAZE);
        if (g == null) return;
        line(out, "iron", g.iron(), 1, 3, 6); line(out, "copper", g.copper(), .4f, 1, 2.2f); line(out, "cobalt", g.cobalt(), .2f, .6f, 1.2f); line(out, "manganese", g.manganese(), .4f, 1, 2.2f);
        line(out, "milk", g.milk(), .2f, .45f, .8f); line(out, "ash", g.ash(), .2f, .45f, .8f); line(out, "flux", g.flux(), .5f, .65f, .85f); line(out, "craze", g.craze(), .3f, .55f, .8f);
    }
    private static void line(Consumer<Component> out, String what, float v, float some, float much, float most) {
        if (v >= some) out.accept(Component.translatable("glaze.elysium_pottery." + what + "." + (v >= most ? 2 : v >= much ? 1 : 0)).withStyle(ChatFormatting.GRAY));
    }
}
