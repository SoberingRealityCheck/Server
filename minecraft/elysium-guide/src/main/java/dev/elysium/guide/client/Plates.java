package dev.elysium.guide.client;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import dev.elysium.guide.ElysiumGuide;
import dev.elysium.guide.Guide;
import dev.elysium.guide.Study;
import dev.elysium.guide.mixin.PipAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.pip.GuiEntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.client.renderer.state.gui.pip.GuiEntityRenderState;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.CompletableFuture;

/**
 * The drawings on the animal pages. The game's own model is posed and drawn off screen, read back, and worked over by
 * {@link Sketch}, so every animal of every mod has a drawing in one hand. A few are kept at a time.
 */
final class Plates {
    static final int W = 114, H = 86;                      // on the page
    private static final int DETAIL = 3, PW = W * DETAIL, PH = H * DETAIL, KEPT = 24;

    /** A portrait on its way. The first drawing only finds out how large the animal really is, antlers and all. */
    private static final class Sitting {
        final String species;
        EntityRenderState state;
        Quaternionf turn;
        float scale, high;
        int tries;
        Sitting(String species) { this.species = species; }
    }

    private static final Map<String, int[]> PORTRAITS = new HashMap<>();      // species: its picture; empty if it has none
    private static final Map<String, Identifier> DRAWN = new LinkedHashMap<>(16, 0.75f, true);
    private static final java.util.Set<String> DRAWING = new java.util.HashSet<>();
    private static final Deque<Sitting> QUEUE = new ArrayDeque<>();
    private static boolean busy;
    private static Studio studio;

    /** The same renderer the inventory uses, which keeps its picture instead of placing it on the screen. */
    private static class Studio extends GuiEntityRenderer {
        Studio() { super(Minecraft.getInstance().getEntityRenderDispatcher()); }
        @Override protected void blitTexture(GuiEntityRenderState state, GuiRenderState gui) {}
    }

    /** The drawing of a species at a stage, or null while it is being made or if it cannot be. */
    static Identifier get(String book, Guide.Species s, int stage) {
        String key = book + "|" + s.id() + "|" + stage;
        Identifier done = DRAWN.get(key);
        if (done != null) return done;
        int[] portrait = PORTRAITS.get(s.id());
        if (portrait == null) {
            PORTRAITS.put(s.id(), new int[0]);
            Sitting sitting = new Sitting(s.id());
            if (pose(sitting, s, new Random((book + s.id()).hashCode()))) QUEUE.add(sitting);
        } else if (portrait.length > 0 && DRAWING.add(key)) {
            long seed = (book + s.id()).hashCode() * 31L;
            CompletableFuture.supplyAsync(() -> Sketch.draw(portrait, PW, PH, stage, seed))
                    .whenComplete((page, wrong) -> Minecraft.getInstance().execute(() -> {
                        DRAWING.remove(key);
                        if (page != null) keep(key, page);
                        else ElysiumGuide.LOG.warn("could not draw {}", key, wrong);
                    }));
        }
        return null;
    }

    private static void keep(String key, int[] page) {
        NativeImage image = new NativeImage(PW, PH, false);
        for (int i = 0; i < page.length; i++) image.setPixel(i % PW, i / PW, page[i]);
        Identifier id = ElysiumGuide.id("plate/" + Integer.toHexString(key.hashCode()));
        Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(() -> key, image));
        DRAWN.put(key, id);
        if (DRAWN.size() > KEPT) {
            var oldest = DRAWN.entrySet().iterator();
            Minecraft.getInstance().getTextureManager().release(oldest.next().getValue());
            oldest.remove();
        }
    }

    /** Stands the animal three quarters to the side, at an angle of its own. */
    private static boolean pose(Sitting sitting, Guide.Species s, Random pick) {
        try {
            Study study = Study.of(s);
            var types = BuiltInRegistries.ENTITY_TYPE;
            var type = study.plate().isEmpty() ? null : types.getOptional(Identifier.parse(study.plate())).orElse(null);
            if (type == null) type = types.getOptional(Identifier.parse(s.entity())).orElse(null);
            Entity e = type == null ? null : type.create(Minecraft.getInstance().level, EntitySpawnReason.LOAD);
            if (e == null) return false;
            e.setId(-1 - pick.nextInt(1 << 20));                 // renderers ask for one, and this animal is in no world
            dress(e, s.id(), pick);
            EntityRenderState state = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(e).createRenderState(e, 1);
            state.shadowPieces.clear();
            state.outlineColor = 0;
            state.nameTag = null;
            state.lightCoords = 0xf000f0;
            state.ageInTicks = 20 + pick.nextInt(200);
            float side = (pick.nextBoolean() ? 1 : -1) * (42 + pick.nextFloat() * 20);
            if (state instanceof LivingEntityRenderState living) {
                living.bodyRot = 180 + side;
                living.yRot = (pick.nextFloat() - 0.7f) * 22 * Math.signum(side);
                living.xRot = pick.nextFloat() * 8 - 4;
                living.walkAnimationSpeed = 0;
            }
            sitting.state = state;
            sitting.turn = new Quaternionf().rotateZ((float) Math.PI).rotateX((float) Math.toRadians(-7 - pick.nextFloat() * 5));
            sitting.high = state.boundingBoxHeight / 2;
            sitting.scale = Math.min(PW, PH) * 0.42f / Math.max(state.boundingBoxHeight, state.boundingBoxWidth);
            return true;
        } catch (RuntimeException | LinkageError ex) {
            ElysiumGuide.LOG.warn("could not pose {} for its drawing", s.id(), ex);
            return false;
        }
    }

    /** Gives the animal the regional coat its page is about. */
    private static void dress(Entity e, String species, Random pick) {
        List<String> coats = Guide.SKINS.entrySet().stream().filter(k -> k.getValue().equals(species)).map(Map.Entry::getKey).toList();
        if (coats.isEmpty()) return;
        String coat = coats.get(pick.nextInt(coats.size()));
        try {
            e.getClass().getMethod("setVariantString", String.class).invoke(e, coat);       // Naturalist
        } catch (ReflectiveOperationException ex) {
            Identifier id = Identifier.parse(coat);
            wear(e, DataComponents.COW_VARIANT, Registries.COW_VARIANT, id);
            wear(e, DataComponents.PIG_VARIANT, Registries.PIG_VARIANT, id);
            wear(e, DataComponents.WOLF_VARIANT, Registries.WOLF_VARIANT, id);
        }
    }

    private static <T> void wear(Entity e, DataComponentType<net.minecraft.core.Holder<T>> part, ResourceKey<Registry<T>> list, Identifier coat) {
        if (e.get(part) == null) return;
        e.level().registryAccess().lookupOrThrow(list).get(ResourceKey.create(list, coat)).ifPresent(h -> e.setComponent(part, h));
    }

    /** Works on one portrait at a time, between frames. */
    static void tick() {
        if (busy || QUEUE.isEmpty()) return;
        Sitting s = QUEUE.peek();
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { QUEUE.clear(); return; }
        try {
            busy = true;
            if (studio == null) studio = new Studio();
            studio.prepare(new GuiEntityRenderState(s.state, new Vector3f(0, s.high, 0), s.turn, null, 0, 0, PW, PH, s.scale, null),
                    null, mc.gameRenderer.featureRenderDispatcher(), 1);
            mc.gameRenderer.lighting().setupFor(Lighting.Entry.LEVEL);
            read(((PipAccessor) studio).elysium_guide$texture(), argb -> developed(s, argb));
        } catch (RuntimeException | LinkageError ex) {
            ElysiumGuide.LOG.warn("could not draw a portrait of {}", s.species, ex);
            QUEUE.poll();
            busy = false;
        }
    }

    private static void developed(Sitting s, int[] argb) {
        busy = false;
        int left = PW, right = -1, top = PH, foot = -1;
        for (int i = 0; i < argb.length; i++) {
            if (argb[i] >>> 24 <= 100) continue;
            left = Math.min(left, i % PW); right = Math.max(right, i % PW);
            top = Math.min(top, i / PW); foot = Math.max(foot, i / PW);
        }
        if (right < 0) { QUEUE.remove(s); return; }                                     // nothing to see
        boolean cut = left == 0 || top == 0 || right == PW - 1 || foot == PH - 1;
        float fit = cut ? 0.6f : Math.min(PW * 0.86f / (right - left + 1), PH * 0.84f / (foot - top + 1));
        if (s.tries++ < 3 && (cut || Math.abs(fit - 1) > 0.06f)) {
            // The animal's middle, not its box's, goes in the middle of the page.
            if (!cut) s.high += ((top + foot) / 2f - PH / 2f) / s.scale * -1;
            s.scale *= fit;
            return;
        }
        QUEUE.remove(s);
        int dx = PW / 2 - (left + right) / 2, dy = Math.round(PH * 0.93f) - foot;       // all stand on the same line
        int[] page = new int[argb.length];
        for (int y = 0; y < PH; y++) for (int x = 0; x < PW; x++) {
            int sx = x - dx, sy = y - dy;
            if (sx >= 0 && sy >= 0 && sx < PW && sy < PH) page[y * PW + x] = argb[sy * PW + sx];
        }
        PORTRAITS.put(s.species, page);
    }

    private static void read(GpuTexture picture, java.util.function.Consumer<int[]> then) {
        GpuBuffer buffer = RenderSystem.getDevice().createBuffer(() -> "Field Guide portrait", GpuBuffer.USAGE_MAP_READ | GpuBuffer.USAGE_COPY_DST, (long) PW * PH * 4);
        RenderSystem.getDevice().createCommandEncoder().copyTextureToBuffer(picture, buffer, 0L, () -> {
            int[] argb = new int[PW * PH];
            try (var view = buffer.map(true, false)) {
                for (int y = 0; y < PH; y++) for (int x = 0; x < PW; x++) {
                    int abgr = view.data().getInt((x + y * PW) * 4);
                    argb[(PH - 1 - y) * PW + x] = abgr & 0xff00ff00 | (abgr & 255) << 16 | abgr >> 16 & 255;
                }
            } finally {
                buffer.close();
            }
            then.accept(argb);
        }, 0);
    }

    /** Leaving a world: pictures stay, half-made ones do not. */
    static void forget() {
        for (Sitting s : QUEUE) PORTRAITS.remove(s.species);
        QUEUE.clear();
    }

    private Plates() {}
}
