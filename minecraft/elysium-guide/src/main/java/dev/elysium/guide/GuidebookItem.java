package dev.elysium.guide;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

/** The field guide. Using it opens the book. */
public final class GuidebookItem extends Item {
    /** Opens the screen. Set by the client, so this class loads on a server. */
    public static Runnable open = () -> {};

    GuidebookItem(Properties properties) { super(properties); }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (level.isClientSide()) open.run();
        return InteractionResult.SUCCESS;
    }
}
