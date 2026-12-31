package io.github.pirut.chunks3.fabric.mixin;

import io.github.pirut.chunks3.client.DebugLines;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.gui.components.debug.DebugScreenEntries;
import net.minecraft.client.gui.components.debug.DebugScreenEntry;
import net.minecraft.client.gui.components.debug.DebugScreenEntryStatus;
import net.minecraft.client.gui.components.debug.DebugScreenProfile;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Registers the engine's debug screen entries beside the game's own; the short one is in the default F3 screen. */
@Mixin(DebugScreenEntries.class)
abstract class DebugScreenEntriesMixin {
    @Shadow @Final @Mutable public static Map<DebugScreenProfile, Map<Identifier, DebugScreenEntryStatus>> PROFILES;

    @Shadow private static Identifier register(Identifier id, DebugScreenEntry entry) { throw new AssertionError(); }

    @Inject(method = "<clinit>", at = @At("TAIL"))
    private static void chunks3$entries(CallbackInfo info) {
        register(DebugLines.LAND, DebugLines.land());
        register(DebugLines.ENGINE, DebugLines.engine());
        // Copied rather than changed: the game's maps are fixed, and other mods may have put in their own.
        var profiles = new HashMap<>(PROFILES);
        var shown = new HashMap<>(profiles.get(DebugScreenProfile.DEFAULT));
        shown.put(DebugLines.LAND, DebugScreenEntryStatus.IN_OVERLAY);
        profiles.put(DebugScreenProfile.DEFAULT, shown);
        PROFILES = profiles;
    }
}
