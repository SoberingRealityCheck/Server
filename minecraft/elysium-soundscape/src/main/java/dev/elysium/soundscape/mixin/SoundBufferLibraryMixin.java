package dev.elysium.soundscape.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A resource reload closes the pack a track is being read from, so take the (compressed) file into memory first. */
@Mixin(SoundBufferLibrary.class)
abstract class SoundBufferLibraryMixin {
    @ModifyExpressionValue(method = "lambda$getStream$0", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/packs/resources/ResourceProvider;open(Lnet/minecraft/resources/Identifier;)Ljava/io/InputStream;"))
    private InputStream elysium$readWhole(InputStream file) throws IOException {
        try (file) {
            return new ByteArrayInputStream(file.readAllBytes());
        }
    }
}
