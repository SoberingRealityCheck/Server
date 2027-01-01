package dev.elysium.pottery.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.elysium.pottery.ElysiumPottery;
import dev.elysium.pottery.clay.Pot;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/** What is in a pot, seen from above: a level surface in the colours of the drink or dish it is. */
final class Filling {
    private static final Map<String, RenderType> MADE = new HashMap<>();

    private Filling() {}

    static void submit(Pot pot, RenderType look, float share, PoseStack pose, SubmitNodeCollector to, int light) {
        if (look == null || pot.height() < 3) return;
        float y = 1.1f + (pot.height() - 2.1f) * (.35f + .55f * share);
        int low = (int) y;
        float r = pot.radius(low) + (pot.radius(low + 1) - pot.radius(low)) * (y - low) - .95f;
        if (r > .3f) to.submitCustomGeometry(pose, look, (at, v) -> Turned.lid(at, v, r, y, 1, -1, light));
    }

    static RenderType look(ItemStack stack) {
        if (stack.isEmpty()) return null;
        var model = stack.get(DataComponents.ITEM_MODEL);
        var potion = stack.get(DataComponents.POTION_CONTENTS);
        String key = model + (potion == null ? "" : "#" + potion.getColor());
        RenderType had = MADE.get(key);
        if (had != null) return had;
        int[] palette = potion != null ? shades(potion.getColor()) : palette(stack);
        NativeImage image = new NativeImage(16, 16, false);
        RandomSource random = RandomSource.create(key.hashCode());
        int n = palette.length;
        for (int i = 0; i < 256; i++) image.setPixel(i % 16, i / 16, palette[Math.clamp(n / 2 + (int) (random.nextGaussian() * n * (potion != null ? .22 : .12)), 0, n - 1)]);
        for (int k = potion != null ? 0 : 26; k > 0; k--) {               // lumps, two or three texels each
            int x = random.nextInt(16), y = random.nextInt(16), c = palette[random.nextInt(n)];
            image.setPixel(x, y, c);
            image.setPixel((x + 1) % 16, y, c);
            if (random.nextBoolean()) image.setPixel(x, (y + 1) % 16, c);
        }
        Identifier id = ElysiumPottery.id("filling/" + MADE.size());
        Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(() -> "pottery filling " + key, image));
        RenderType made = RenderTypes.entityCutoutCull(id);
        MADE.put(key, made);
        return made;
    }

    private static int[] shades(int c) {
        int[] out = new int[5];
        for (int i = 0; i < 5; i++) { float f = .66f + .05f * i; int v = 0xFF; for (int k = 16; k >= 0; k -= 8) v = v << 8 | Math.min(255, (int) ((c >> k & 255) * f) + 14); out[i] = v; }
        return out;
    }

    /** The food's own colours, from where its picture shows them: the top of a bowl or bucket, the belly of a bottle. */
    private static int[] palette(ItemStack stack) {
        List<Integer> found = new ArrayList<>();
        try {
            ItemStackRenderState state = new ItemStackRenderState();
            Minecraft mc = Minecraft.getInstance();
            mc.getItemModelResolver().updateForTopItem(state, stack, ItemDisplayContext.GUI, mc.level, null, 0);
            var sprite = state.pickParticleMaterial(RandomSource.create(0)).sprite().contents();
            int w = sprite.width(), h = sprite.height();
            NativeImage image = ((dev.elysium.pottery.mixin.SpriteAccess) sprite).elysium$image();
            boolean bottle = stack.is(net.minecraft.world.item.Items.HONEY_BOTTLE) || stack.is(net.minecraft.world.item.Items.POTION);
            for (int y = bottle ? h / 2 : h / 4; y < (bottle ? h * 7 / 8 : h * 9 / 16); y++) for (int x = w / 4; x < w * 3 / 4; x++) { int c = image.getPixel(x, y); if (c >>> 24 > 200) found.add(c); }
        } catch (RuntimeException ignored) { }
        if (found.isEmpty()) return shades(0x8A5A32);
        float vivid = 0;
        for (int c : found) vivid = Math.max(vivid, strength(c));
        float least = vivid > .5f ? vivid * .4f : 0;                       // glass and bowl are greyer than what they hold
        found.removeIf(c -> strength(c) < least);
        found.sort(java.util.Comparator.comparingInt(c -> 3 * (c >> 16 & 255) + 6 * (c >> 8 & 255) + (c & 255)));
        List<Integer> kept = found.subList(found.size() / 6, found.size());   // leaves out the picture's dark outline
        return kept.stream().mapToInt(i -> i).toArray();
    }

    private static float strength(int c) {
        int r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255, most = Math.max(r, Math.max(g, b));
        return most == 0 ? 0 : (most - Math.min(r, Math.min(g, b))) / (float) most;
    }
}
