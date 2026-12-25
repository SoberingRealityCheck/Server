package dev.elysium.atlas.client;

import dev.elysium.atlas.nether.StarBird;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.EyesLayer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;

/** Full-bright, with a second "eyes" pass over the whole bird so shaders treat it as a light. */
public final class StarBirdRenderer extends MobRenderer<StarBird, LivingEntityRenderState, StarBirdModel> {
    public static final ModelLayerLocation LAYER =
            new ModelLayerLocation(Identifier.fromNamespaceAndPath("elysium_atlas", "star_bird"), "main");
    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath("elysium_atlas", "textures/entity/star_bird.png");
    private static final RenderType GLOW =
            RenderTypes.eyes(Identifier.fromNamespaceAndPath("elysium_atlas", "textures/entity/star_bird_glow.png"));

    public StarBirdRenderer(EntityRendererProvider.Context context) {
        super(context, new StarBirdModel(context.bakeLayer(LAYER)), 0);
        addLayer(new EyesLayer<LivingEntityRenderState, StarBirdModel>(this) {
            @Override
            public RenderType renderType() { return GLOW; }
        });
    }

    /** Big enough to read as a bird from the ground. */
    @Override protected void scale(LivingEntityRenderState state, PoseStack pose) { pose.scale(1.5f, 1.5f, 1.5f); }
    @Override public Identifier getTextureLocation(LivingEntityRenderState state) { return TEXTURE; }
    @Override public LivingEntityRenderState createRenderState() { return new LivingEntityRenderState(); }
    @Override protected int getBlockLightLevel(StarBird bird, BlockPos pos) { return 15; }
}
