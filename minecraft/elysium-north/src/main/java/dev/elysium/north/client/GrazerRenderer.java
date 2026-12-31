package dev.elysium.north.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.elysium.north.ElysiumNorth;
import dev.elysium.north.Grazer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.Identifier;

import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Function;

/** One of the northern animals. The calf has a shape of its own (calf) or is the grown one made small. */
final class GrazerRenderer<T extends Grazer> extends MobRenderer<T, Shape.State, Shape> {
    private final Shape grown, calf;
    private final float calfScale;
    private final Function<T, String> coat;
    /** How far down each head is, eased from picture to picture: the server only says whether it grazes. */
    private final Map<Grazer, float[]> heads = new WeakHashMap<>();

    GrazerRenderer(EntityRendererProvider.Context context, Shape grown, Shape calf, float calfScale, float shadow, Function<T, String> coat) {
        super(context, grown, shadow);
        this.grown = grown;
        this.calf = calf;
        this.calfScale = calfScale;
        this.coat = coat;
    }

    @Override public Shape.State createRenderState() { return new Shape.State(); }

    @Override
    public void extractRenderState(T e, Shape.State s, float partial) {
        super.extractRenderState(e, s, partial);
        s.antlers = e.antlered();
        s.small = !e.isBull();
        s.build = e.build();
        s.coat = ElysiumNorth.id("textures/entity/" + coat.apply(e) + ".png");
        float now = e.tickCount + partial;
        float[] head = heads.computeIfAbsent(e, k -> new float[]{now, e.isGrazing() ? 1 : 0});
        float step = Math.clamp(now - head[0], 0, 20) / 14;
        head[0] = now;
        head[1] = Math.clamp(head[1] + (e.isGrazing() ? step : -step), 0, 1);
        s.graze = head[1] * head[1] * (3 - 2 * head[1]);
    }

    @Override
    public void submit(Shape.State s, PoseStack pose, net.minecraft.client.renderer.SubmitNodeCollector out, net.minecraft.client.renderer.state.level.CameraRenderState camera) {
        model = s.isBaby ? calf : grown;
        super.submit(s, pose, out, camera);
    }

    @Override protected void scale(Shape.State s, PoseStack pose) { float k = s.build * (s.isBaby ? calfScale : 1); pose.scale(k, k, k); }
    @Override public Identifier getTextureLocation(Shape.State s) { return s.coat; }
}
