package dev.elysium.walkers;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

/** Drives a walker from outside. Click its pilot controls to pair it; the client then sends the keys (see WalkersClient) while it is in hand and switched on. */
public final class RemoteItem extends Item {
    public static final double RANGE = 64;
    /** What each player with a switched-on remote is pressing. */
    static final Map<Player, PilotPayload> PRESSED = new WeakHashMap<>();

    public RemoteItem(Properties p) { super(p); }

    public static UUID paired(ItemStack stack) { return stack.is(ElysiumWalkers.REMOTE) ? stack.get(ElysiumWalkers.PAIRED) : null; }

    @Override public InteractionResult useOn(UseOnContext c) {
        Level level = c.getLevel();
        Player player = c.getPlayer();
        if (player == null || !(level.getBlockState(c.getClickedPos()).getBlock() instanceof PilotControlsBlock)) return InteractionResult.PASS;
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        ConnectorEntity core = ConnectorEntity.holding(level, c.getClickedPos());
        if (core != null) c.getItemInHand().set(ElysiumWalkers.PAIRED, core.name());
        player.sendOverlayMessage(Component.translatable("message.elysium_walkers." + (core == null ? "not_standing" : "paired")));
        return InteractionResult.SUCCESS;
    }

    /** What {@code player} asks of the walker called {@code name}, or null. */
    static PilotPayload from(Player player, UUID name) {
        PilotPayload keys = PRESSED.get(player);
        return keys != null && keys.remote() && player.isAlive() && name.equals(paired(player.getMainHandItem())) ? keys : null;
    }
}
