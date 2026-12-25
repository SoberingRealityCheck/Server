package dev.elysium.thermal.mixin;

import dev.elysium.thermal.client.Hang;
import dev.elysium.thermal.client.Hanging;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(AvatarRenderState.class)
public class HangStateMixin implements Hanging {
    @Unique private Hang.Pose elysium$pose;

    @Override public Hang.Pose elysium$hang() { return elysium$pose; }

    @Override public void elysium$hang(Hang.Pose pose) { elysium$pose = pose; }
}
