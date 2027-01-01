package dev.elysium.pottery.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.elysium.pottery.ElysiumPottery;
import dev.elysium.pottery.clay.Pot;
import java.util.function.Consumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/** A pot as an item. In a slot each one is drawn as large as fits, so that a cup can be told from a bowl. */
public record PotItemRenderer(boolean fit) implements SpecialModelRenderer<PotItemRenderer.Held> {
    public record Held(Pot pot, ItemStack in) {
        @Override public boolean equals(Object o) { return o instanceof Held h && h.pot.equals(pot) && ItemStack.matches(h.in, in); }
        @Override public int hashCode() { return pot.hashCode() * 31 + ItemStack.hashItemAndComponents(in) + in.getCount(); }
    }

    public record Unbaked(boolean fit) implements SpecialModelRenderer.Unbaked<Held> {
        public static final MapCodec<Unbaked> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(Codec.BOOL.optionalFieldOf("fit", false).forGetter(Unbaked::fit)).apply(i, Unbaked::new));
        @Override public MapCodec<Unbaked> type() { return CODEC; }
        @Override public SpecialModelRenderer<Held> bake(SpecialModelRenderer.BakingContext c) { return new PotItemRenderer(fit); }
    }

    @Override public Held extractArgument(ItemStack stack) {
        Pot pot = stack.get(ElysiumPottery.POT);
        return pot == null ? null : new Held(pot, stack.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).copyOne());
    }

    @Override public void submit(Held held, PoseStack pose, SubmitNodeCollector to, int light, int overlay, boolean foil, int outline) {
        if (held == null) return;
        PotSkin skin = PotSkin.of(held.pot);
        pose.pushPose();
        pose.translate(.5f, 0, .5f);
        if (fit) {
            float size = Math.max(held.pot.height() + .6f * held.pot.widest(), 2 * held.pot.widest() + (held.pot.handle() == 0 ? 0 : 2.5f * held.pot.handle())), f = 15 / size;
            pose.translate(0, .5f - held.pot.height() * f / 32, 0);
            pose.scale(f, f, f);
        }
        skin.submit(pose, to, light, overlay, -1, PotRenderer.LIGHT, true, PotRenderer.LIGHT, true);
        if (!held.in.isEmpty()) Filling.submit(held.pot, Filling.look(held.in), held.in.getCount() / (float) held.in.getMaxStackSize(), pose, to, light);
        pose.popPose();
    }

    @Override public void getExtents(Consumer<Vector3fc> out) {
        for (int i = 0; i < 8; i++) out.accept(new Vector3f(i & 1, i >> 1 & 1, i >> 2));
    }
}
