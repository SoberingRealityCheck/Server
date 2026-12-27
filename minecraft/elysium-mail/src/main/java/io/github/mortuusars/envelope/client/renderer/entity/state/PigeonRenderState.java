package io.github.mortuusars.envelope.client.renderer.entity.state;

import io.github.mortuusars.envelope.client.model.PigeonModel;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.resources.Identifier;

public class PigeonRenderState extends LivingEntityRenderState {
    public Identifier texture = MissingTextureAtlasSprite.getLocation();
    public PigeonModel.State posture = PigeonModel.State.STANDING;
    public boolean ghost, hasMail, hasHat, plump;
    public float wingBeat, eating;
}
