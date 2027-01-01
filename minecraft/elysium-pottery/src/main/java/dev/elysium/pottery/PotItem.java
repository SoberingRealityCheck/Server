package dev.elysium.pottery;

import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;

/** A pot in the hand. Used on a block it is set down; used in the air, one eats or drinks from it. In a slot it fills like a bundle. */
public final class PotItem extends BlockItem {
    /** Where on the block below the pot is being put, while it is. Client and server run on threads of their own. */
    private static final ThreadLocal<Vec3> SPOT = new ThreadLocal<>();

    public PotItem(Block block, Properties p) { super(block, p); }

    static Vec3 spot() { return SPOT.get(); }

    @Override public InteractionResult place(BlockPlaceContext c) {
        SPOT.set(c.getClickLocation());
        try { return super.place(c); } finally { SPOT.remove(); }
    }

    private static Consumable helping(ItemStack pot) { return Vessel.in(pot).get(DataComponents.CONSUMABLE); }

    @Override public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack pot = player.getItemInHand(hand), in = Vessel.in(pot);
        Consumable c = in.get(DataComponents.CONSUMABLE);
        if (c == null || !c.canConsume(player, in)) return InteractionResult.PASS;
        player.startUsingItem(hand);
        return InteractionResult.CONSUME;
    }
    @Override public int getUseDuration(ItemStack pot, LivingEntity by) { var c = helping(pot); return c == null ? 0 : Math.max(1, c.consumeTicks()); }
    @Override public ItemUseAnimation getUseAnimation(ItemStack pot) { var c = helping(pot); return c == null ? ItemUseAnimation.NONE : c.animation(); }
    @Override public void onUseTick(Level level, LivingEntity by, ItemStack pot, int left) {
        var c = helping(pot);
        if (c != null && c.shouldEmitParticlesAndSounds(left)) c.emitParticlesAndSounds(by.getRandom(), by, Vessel.in(pot), 5);
    }
    @Override public ItemStack finishUsingItem(ItemStack pot, Level level, LivingEntity by) { Vessel.finish(pot, level, by); return pot; }

    /** The pot lies in the slot: food on the cursor goes in, an empty cursor takes it out. */
    @Override public boolean overrideOtherStackedOnMe(ItemStack pot, ItemStack cursor, Slot slot, ClickAction click, Player player, SlotAccess held) {
        if (click != ClickAction.SECONDARY || pot.getCount() != 1 || !slot.allowModification(player)) return false;
        if (cursor.isEmpty()) {
            ItemStack out = Vessel.empty(pot);
            if (out.isEmpty()) return false;
            held.set(out);
        } else if (!Vessel.fill(pot, cursor)) return Vessel.fired(pot) && Vessel.of(pot).takes(cursor);      // full: nothing moves, rather than the two changing places
        slot.setChanged();
        player.playSound(SoundEvents.DECORATED_POT_INSERT, .6f, 1.1f);
        return true;
    }
    /** The pot is on the cursor: it takes food from the slot, or puts its own into an empty one. */
    @Override public boolean overrideStackedOnOther(ItemStack pot, Slot slot, ClickAction click, Player player) {
        if (click != ClickAction.SECONDARY || !slot.allowModification(player)) return false;
        ItemStack there = slot.getItem();
        if (there.isEmpty()) {
            ItemStack out = Vessel.empty(pot);
            if (out.isEmpty()) return false;
            ItemStack over = slot.safeInsert(out);
            if (!over.isEmpty()) Vessel.set(pot, over.copyWithCount(over.getCount() + Vessel.in(pot).getCount()));
        } else {
            if (!Vessel.fired(pot) || !Vessel.of(pot).takes(there)) return false;
            ItemStack got = slot.safeTake(there.getCount(), Vessel.room(Vessel.in(pot), there), player);
            if (got.isEmpty() || !Vessel.fill(pot, got)) return true;
        }
        player.playSound(SoundEvents.DECORATED_POT_INSERT, .6f, 1.1f);
        return true;
    }

    @Override public void appendHoverText(ItemStack pot, TooltipContext c, TooltipDisplay shown, Consumer<Component> out, TooltipFlag flag) {
        if (!Vessel.fired(pot)) out.accept(Component.translatable("item.elysium_pottery.raw").withStyle(ChatFormatting.GRAY));
        else if (Vessel.of(pot) != Vessel.ORNAMENT && Vessel.in(pot).isEmpty()) out.accept(Component.translatable("item.elysium_pottery.empty").withStyle(ChatFormatting.GRAY));
    }
    @Override public Component getName(ItemStack pot) { return Component.translatable("item.elysium_pottery." + Vessel.of(pot).getSerializedName()); }
}
