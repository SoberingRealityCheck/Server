package dev.elysium.walkers;

import dev.ryanhcode.sable.Sable;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

/** Joins two ends of a line: the cord for wire mounts (used up, and given back when undone), the tuning fork for amethyst links. */
public final class LinkItem extends Item {
    private static final Map<Player, UUID> FIRST = new WeakHashMap<>();
    private final boolean cord;
    private final double range;

    public LinkItem(boolean cord, double range, Properties p) { super(p); this.cord = cord; this.range = range; }

    @Override public InteractionResult useOn(UseOnContext c) {
        Level level = c.getLevel();
        Player player = c.getPlayer();
        if (player == null || !player.mayBuild() || !(level.getBlockEntity(c.getClickedPos()) instanceof LinkEntity end) || ((LinkBlock) end.getBlockState().getBlock()).corded != cord) return InteractionResult.PASS;
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        ItemStack stack = c.getItemInHand();
        if (player.isShiftKeyDown()) {
            FIRST.remove(player);
            if (end.joined()) {
                end.join(null);
                if (cord && !player.hasInfiniteMaterials()) player.getInventory().placeItemBackInInventory(new ItemStack(this));
                return done(level, player, end, "undone", 0.8F);
            }
            return InteractionResult.SUCCESS;
        }
        LinkEntity first = LinkEntity.find(level, FIRST.remove(player));
        if (first == null) { FIRST.put(player, end.name()); return done(level, player, end, "first_end", 1); }
        if (first == end) return done(level, player, end, "let_go", 0.8F);
        if (((LinkBlock) first.getBlockState().getBlock()).corded != cord) return InteractionResult.SUCCESS;
        if (Math.sqrt(Sable.HELPER.distanceSquaredWithSubLevels(level, first.knot(), end.knot())) > range) return done(level, player, end, "too_far", 0.8F, (int) range);
        boolean had = end.joined() || end.name().equals(first.source() == null ? null : first.source().name());
        end.join(first);
        if (cord && !had) stack.consume(1, player);
        return done(level, player, end, "joined", 1.3F);
    }

    private InteractionResult done(Level level, Player player, LinkEntity end, String say, float pitch, Object... more) {
        level.playSound(null, end.getBlockPos(), cord ? SoundEvents.LEAD_TIED : SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1, pitch);
        player.sendOverlayMessage(Component.translatable("message.elysium_walkers." + say, more));
        return InteractionResult.SUCCESS;
    }
}
