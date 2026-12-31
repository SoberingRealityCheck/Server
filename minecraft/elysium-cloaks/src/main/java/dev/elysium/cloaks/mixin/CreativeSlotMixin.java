package dev.elysium.cloaks.mixin;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** The server turns down creative clicks on any slot past the game's own last one. */
@Mixin(ServerGamePacketListenerImpl.class)
public class CreativeSlotMixin {
    @Shadow public ServerPlayer player;

    @ModifyConstant(method = "handleSetCreativeModeSlot", constant = @Constant(intValue = 45))
    private int elysium$last(int last) { return Math.max(last, player.inventoryMenu.slots.size() - 1); }
}
