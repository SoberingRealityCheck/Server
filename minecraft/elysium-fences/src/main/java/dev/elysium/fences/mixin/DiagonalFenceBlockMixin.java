package dev.elysium.fences.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

/**
 * Keeps Wilder Wild's snow property off the diagonal fences: its nine values would make 189,000 more block states out of
 * the pack's 41 fences instead of 21,000. The price is that no snow lies round
 * the post of a fence placed with the mod in, unless it is switched to the ordinary block.
 */
@Pseudo
@Mixin(targets = "fuzs.diagonalblocks.common.api.v2.block.DiagonalFenceBlock", remap = false)
abstract class DiagonalFenceBlockMixin {
    /** Overrides the method Wilder Wild mixes into FenceBlock, which it asks before adding the property. */
    public boolean wilderWild$snowloggingEnabled() {
        return false;
    }
}
