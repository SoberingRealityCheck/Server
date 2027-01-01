package dev.elysium.pottery.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.elysium.pottery.FireboxBlock;
import dev.elysium.pottery.FireboxEntity;
import dev.elysium.pottery.clay.Heat;
import dev.elysium.pottery.clay.Noise;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.phys.Vec3;

/** What is in the firebox: each log that was put in, charring and falling to embers, with flames as high and as bright as the heat. */
public final class FireboxRenderer implements BlockEntityRenderer<FireboxEntity, FireboxRenderer.State> {
    private static final RenderType LOG = of("spruce_log"), COAL = of("coal_block"), DUST = of("white_concrete_powder"), ATLAS = RenderTypes.entityCutout(TextureAtlas.LOCATION_BLOCKS);
    private static final int[] ROWS = {5, 4, 4, 3};
    static RenderType of(String block) { return RenderTypes.entityCutoutCull(Identifier.withDefaultNamespace("textures/block/" + block + ".png")); }

    public static final class State extends BlockEntityRenderState { int pieces, woods, ash; float part, heat, turn, time; boolean lit; long seed; TextureAtlasSprite fire; }

    public FireboxRenderer(BlockEntityRendererProvider.Context c) {}
    @Override public State createRenderState() { return new State(); }

    @Override public void extractRenderState(FireboxEntity e, State s, float partial, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay cracks) {
        BlockEntityRenderer.super.extractRenderState(e, s, partial, camera, cracks);
        s.pieces = e.pieces(); s.woods = e.woods(); s.ash = e.ash(); s.lit = e.lit();
        e.shown += ((s.lit ? Math.max(.25f, e.hot()) : 0) - e.shown) * (s.lit ? .03f : .01f);
        s.heat = e.shown; s.part = s.lit ? e.part() : 0;
        s.turn = -e.getBlockState().getValue(FireboxBlock.FACING).toYRot() + 180;
        s.seed = e.getBlockPos().asLong();
        s.time = e.getLevel() == null ? 0 : e.getLevel().getGameTime() % 24000 + partial;
        s.fire = Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS).getSprite(Identifier.withDefaultNamespace("block/campfire_fire"));
    }

    @Override public void submit(State s, PoseStack pose, SubmitNodeCollector to, CameraRenderState camera) {
        pose.pushPose();
        pose.translate(.5f, 0, .5f);
        pose.mulPose(Axis.YP.rotationDegrees(s.turn));
        pose.translate(-.5f, 0, -.5f);
        int bright = LightCoordsUtil.pack(15, 15), dim = s.lightCoords;
        int left = s.lit ? Math.max(1, (int) Math.ceil(s.pieces * (1 - .8f * s.part))) : s.pieces, n = 0;
        float bed = Math.min(1.6f, (s.lit ? .3f + 1.5f * s.part : 0) + s.ash * .03f);
        for (int row = 0; row < ROWS.length; row++) for (int k = 0; k < ROWS[row] && n < left; k++, n++) {
            boolean wood = n < s.woods;
            float a = Noise.unit(s.seed, n, 1, 0), b = Noise.unit(s.seed, n, 2, 0), x = 3.1f + (10 - 2 * ROWS[row]) / 2f + 2 * k + .25f * (a - .5f), y = 2 + bed * .5f + row * 1.9f, z = 2 + 1.4f * b, w = wood ? 1.9f : 1.8f, l = wood ? 9.2f + 1.2f * a : 2.2f + 5 * a;
            float char_ = s.lit ? Math.min(1, s.part * 2.5f + .3f * a) : 0, ember = s.heat * char_ * (.55f + .45f * (float) Math.sin(s.time * .07 + n * 1.7));
            int c = 0xFF000000 | Heat.mix(Heat.mix(0xFFFFFF, 0x4A3A32, char_), Heat.color(s.heat), ember), light = s.lit ? LightCoordsUtil.pack(Math.max(LightCoordsUtil.block(dim), 10), LightCoordsUtil.sky(dim)) : dim;
            to.submitCustomGeometry(pose, wood ? LOG : COAL, (at, v) -> Turned.box(at, v, x, y, z, x + w, y + w, z + l, c, light));
        }
        if (bed > .05f) {
            int c = 0xFF000000 | (s.heat > .05f ? Heat.mix(0x8C867E, Heat.color(s.heat * (.8f + .15f * (float) Math.sin(s.time * .05))), Math.min(1, s.heat * 3)) : 0x8C867E);
            to.submitCustomGeometry(pose, DUST, (at, v) -> Turned.box(at, v, 3.02f, 2, 2, 12.98f, 2 + bed, 12.9f, c, s.heat > .05f ? bright : dim));
        }
        if (s.heat > .08f && s.lit) {
            float tall = 4 + 5 * s.heat;
            int c = 0xFF000000 | Heat.mix(0xFFA060, 0xFFFFFF, s.heat * 1.1f);
            TextureAtlasSprite f = s.fire;
            to.submitCustomGeometry(pose, ATLAS, (at, v) -> {
                for (int i = 0; i < 3; i++) {
                    float z = 4 + 3.2f * i, t = Math.min(13 - 3 - bed, tall * (.85f + .15f * (float) Math.sin(s.time * .3 + i * 2))), x0 = 3.4f + .4f * i, x1 = 12.6f - .4f * (2 - i);
                    Turned.sheet(at, v, x0, 2.6f + bed, x1, 2.6f + bed + t, z, f, c, bright);
                }
            });
        }
        pose.popPose();
    }
}
