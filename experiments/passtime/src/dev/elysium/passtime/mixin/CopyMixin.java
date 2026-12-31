package dev.elysium.passtime.mixin;

import dev.elysium.passtime.PassTime;
import java.lang.reflect.Field;
import java.util.List;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The whole-buffer copies Iris makes at the end of a frame, one for each uncleared buffer flipped an odd number of times. */
@Mixin(value = net.irisshaders.iris.pipeline.FinalPassRenderer.class, remap = false)
abstract class CopyMixin {
    @Inject(method = "renderFinalPass", at = @At("RETURN"))
    private void passtime$copied(CallbackInfo ci) { PassTime.mark("after final copies"); }

    @Inject(method = "resetRenderTarget", at = @At("HEAD"))
    private static void passtime$copies(CallbackInfo ci) { PassTime.mark("end of frame copies"); }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void passtime$list(CallbackInfo ci) {
        try {
            Field passes = net.irisshaders.iris.pipeline.FinalPassRenderer.class.getDeclaredField("swapPasses");
            passes.setAccessible(true);
            StringBuilder out = new StringBuilder("[passtime] buffers copied every frame:");
            for (Object pass : (List<?>) passes.get(this)) {
                int[] v = new int[3];
                String[] names = {"target", "width", "height"};
                for (int i = 0; i < 3; i++) {
                    Field f = pass.getClass().getDeclaredField(names[i]);
                    f.setAccessible(true);
                    v[i] = f.getInt(pass);
                }
                out.append(" colortex").append(v[0]).append(' ').append(v[1]).append('x').append(v[2]).append(',');
            }
            System.out.println(out);
        } catch (ReflectiveOperationException failure) {
            System.out.println("[passtime] cannot list the copies: " + failure);
        }
    }
}
