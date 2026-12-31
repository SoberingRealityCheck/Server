package dev.elysium.cloaks.client.mixin;

import dev.elysium.cloaks.client.Worn;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(AvatarRenderState.class)
public class AvatarStateMixin implements Worn {
    @Unique private final Back elysium$back = new Back();

    @Override public Back elysium$back() { return elysium$back; }
}
