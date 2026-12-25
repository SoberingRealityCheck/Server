package dev.elysium.menu.mixin;

import net.minecraft.client.resources.SplashManager;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

// Matcha's resource pack replaces minecraft:texts/splashes.txt, so read our own list from a path
// no pack covers. Edit assets/elysium_menu/texts/splashes.txt: one splash per line.
@Mixin(SplashManager.class)
abstract class SplashManagerMixin {
    @ModifyArg(method = "prepare(Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/util/profiling/ProfilerFiller;)Ljava/util/List;",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/server/packs/resources/ResourceManager;openAsReader(Lnet/minecraft/resources/Identifier;)Ljava/io/BufferedReader;"))
    private Identifier elysium$splashes(Identifier vanilla) {
        return Identifier.fromNamespaceAndPath("elysium_menu", "texts/splashes.txt");
    }
}
