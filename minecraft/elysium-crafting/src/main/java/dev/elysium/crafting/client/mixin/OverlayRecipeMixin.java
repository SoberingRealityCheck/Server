package dev.elysium.crafting.client.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.recipebook.OverlayRecipeComponent;
import net.minecraft.client.gui.screens.recipebook.RecipeCollection;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** The right-click list of a family: only what can be made, if anything can (all of it with Shift), and wide enough to fit. */
@Mixin(OverlayRecipeComponent.class)
abstract class OverlayRecipeMixin {
    /** Rows of buttons that fit beside the book, and how wide a button is. */
    @Unique private static final int ROWS = 7, BUTTON = 25;
    @Unique private int elysium_crafting$columns;

    @ModifyVariable(method = "init", at = @At("HEAD"), argsOnly = true)
    private boolean elysium_crafting$craftableOnly(boolean filtering, @Local(argsOnly = true) RecipeCollection family) {
        return filtering || family.hasCraftable() && !Minecraft.getInstance().hasShiftDown();
    }

    /** The list grows leftwards from 50 past the middle of the book, so that is all the room it has. */
    @ModifyVariable(method = "init", at = @At("STORE"), name = "maxRow")
    private int elysium_crafting$wide(int columns, @Local(name = "total") int total, @Local(name = "centerX", argsOnly = true) int middle) {
        return elysium_crafting$columns = Math.max(columns, Math.min((middle + 50) / BUTTON, Mth.positiveCeilDiv(total, ROWS)));
    }

    @ModifyVariable(method = "extractRenderState", at = @At("STORE"), name = "maxRow")
    private int elysium_crafting$wideBack(int columns) { return elysium_crafting$columns; }
}
