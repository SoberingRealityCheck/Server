package dev.elysium.atlas.client.mixin;

import dev.elysium.atlas.WorldAtlas;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.AlertScreen;
import net.minecraft.client.gui.screens.worldselection.WorldOpenFlows;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Singleplayer: picks the world's atlas map before any of it loads, and if none fits, says so and returns to the
 * world list. Without this the check at server start takes the whole game down.
 */
@Mixin(WorldOpenFlows.class)
public abstract class WorldOpenFlowsMixin {
    @Shadow @Final private Minecraft minecraft;
    @Shadow @Final private LevelStorageSource levelSource;

    @Inject(method = "openWorld", at = @At("HEAD"), cancellable = true)
    private void elysium_atlas$checkMap(String levelId, Runnable onCancel, CallbackInfo ci) {
        String wrong;
        try {
            wrong = WorldAtlas.use(levelSource.getLevelPath(levelId));
        } catch (RuntimeException e) {
            wrong = "The atlas map could not be read: " + e.getMessage();
        }
        if (wrong == null) return;
        minecraft.gui.setScreen(new AlertScreen(onCancel, Component.literal("Wrong atlas map for this world"), Component.literal(wrong)));
        ci.cancel();
    }
}
