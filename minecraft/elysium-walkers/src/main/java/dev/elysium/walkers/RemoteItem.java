package dev.elysium.walkers;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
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
        if (core == null) Signs.wrong(level, c.getClickedPos());
        else {
            c.getItemInHand().set(ElysiumWalkers.PAIRED, core.name());
            level.playSound(null, c.getClickedPos(), net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_CHIME, net.minecraft.sounds.SoundSource.BLOCKS, 1, 1.3F);
        }
        return InteractionResult.SUCCESS;
    }

    static void press(Player player, PilotPayload keys) {
        PRESSED.put(player, keys);
        UUID name = paired(player.getMainHandItem());
        if (keys.moves() != PilotPayload.REMOTE && name != null && !ConnectorEntity.hears(player, name)) player.sendOverlayMessage(Signs.of(Signs.LOST));
    }

    /** What {@code player} asks of the walker called {@code name}, or null. */
    static PilotPayload from(Player player, UUID name) {
        PilotPayload keys = PRESSED.get(player);
        return keys != null && keys.remote() && player.isAlive() && name.equals(paired(player.getMainHandItem())) ? keys : null;
    }
}
