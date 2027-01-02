package dev.elysium.pottery;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.component.ItemContainerContents;

/**
 * What its maker meant a pot for. It keeps what is put in as it is, bottle or bowl and all, so that anything can be taken out
 * again unchanged; the empty bottle or bowl comes back when a helping is finished, as it does without a pot.
 */
public enum Vessel implements StringRepresentable {
    ORNAMENT, CUP, BOWL;

    public static final Codec<Vessel> CODEC = StringRepresentable.fromEnum(Vessel::values);
    public static final StreamCodec<ByteBuf, Vessel> STREAM = ByteBufCodecs.idMapper(Vessel::of, Vessel::ordinal);
    /** Helpings of what doesn't stack by itself, such as most stews. */
    private static final int HELPINGS = 16;

    public static Vessel of(int i) { return values()[Math.floorMod(i, 3)]; }
    @Override public String getSerializedName() { return name().toLowerCase(java.util.Locale.ROOT); }

    boolean takes(ItemStack food) {
        var eaten = food.get(DataComponents.CONSUMABLE);
        if (this == ORNAMENT || eaten == null || food.getItem() instanceof PotItem) return false;
        var how = eaten.animation();
        return how == (this == CUP ? ItemUseAnimation.DRINK : ItemUseAnimation.EAT);          // a reed to breathe through is neither
    }

    static Vessel of(ItemStack pot) { return pot.getOrDefault(ElysiumPottery.VESSEL, ORNAMENT); }
    static boolean fired(ItemStack pot) { var p = pot.get(ElysiumPottery.POT); return p != null && p.firing() != null; }
    public static ItemStack in(ItemStack pot) { return in(pot.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY)); }
    /** All of it as one stack, which may be taller than the item allows. */
    static ItemStack in(ItemContainerContents c) {
        ItemStack first = c.copyOne();
        return first.isEmpty() ? first : first.copyWithCount(c.nonEmptyItemCopyStream().mapToInt(ItemStack::getCount).sum());
    }
    /** Kept in stacks no taller than the item allows, because the game quietly cuts a taller one when it is read back. */
    static void set(ItemStack pot, ItemStack in) {
        List<ItemStack> all = new ArrayList<>();
        for (int left = in.getCount(); left > 0; left -= in.getMaxStackSize()) all.add(in.copyWithCount(Math.min(left, in.getMaxStackSize())));
        pot.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(all));
    }

    static int room(ItemStack in, ItemStack more) {
        int most = Math.max(HELPINGS, more.getMaxStackSize());
        return in.isEmpty() ? most : ItemStack.isSameItemSameComponents(in, more) ? Math.max(0, most - in.getCount()) : 0;
    }

    /** Moves as much as fits from {@code from} into the pot, and says whether any did. */
    static boolean fill(ItemStack pot, ItemStack from) {
        if (!fired(pot) || !of(pot).takes(from)) return false;
        ItemStack in = in(pot);
        int n = Math.min(room(in, from), from.getCount());
        if (n <= 0) return false;
        int had = in.getCount();
        set(pot, from.split(n).copyWithCount(had + n));
        return true;
    }

    /** Takes out as much as one slot holds. */
    static ItemStack empty(ItemStack pot) {
        ItemStack in = in(pot), out = in.split(in.getMaxStackSize());
        if (!out.isEmpty()) set(pot, in);
        return out;
    }

    /** Into the inventory, but not into an empty hand: that hand is about to take the next sip. */
    static void give(Player p, ItemStack left) {
        var inv = p.getInventory();
        if (inv.getSlotWithRemainingSpace(left) < 0 && p.getMainHandItem().isEmpty())
            for (int i = 0; i < inv.getNonEquipmentItems().size(); i++) if (i != inv.getSelectedSlot() && inv.getItem(i).isEmpty()) { inv.setItem(i, left); return; }
        if (!inv.add(left)) p.drop(left, false);
    }

    /** One helping finished, by someone who may have all they want. What is left of it (a bottle, a bowl) goes to them. */
    static void finish(ItemStack pot, net.minecraft.world.level.Level level, net.minecraft.world.entity.LivingEntity by) {
        ItemStack in = in(pot);
        if (in.isEmpty()) return;
        ItemStack left = in.copyWithCount(1).finishUsingItem(level, by);
        if (by.hasInfiniteMaterials()) return;
        in.shrink(1);
        set(pot, in);
        if (left.isEmpty() || level.isClientSide()) return;
        if (by instanceof Player p) give(p, left);
        else if (level instanceof net.minecraft.server.level.ServerLevel l) by.spawnAtLocation(l, left);
    }

}
