package dev.elysium.routes.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.elysium.map.SketchPainter;
import dev.elysium.map.SurfaceTiling;
import dev.elysium.routes.ElysiumRoutes;
import dev.elysium.routes.March;
import dev.elysium.routes.Piece;
import dev.elysium.routes.Route;
import dev.elysium.routes.WarTableEntity;
import dev.elysium.walkers.ElysiumWalkers;
import folk.sisby.antique_atlas.AntiqueAtlas;
import folk.sisby.antique_atlas.WorldAtlasData;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Lays the map on a table: the same charcoal drawing as the atlas, the routes in red over it, and a small standing piece for each mech. */
public final class TableRenderer implements BlockEntityRenderer<WarTableEntity, TableRenderer.State> {
    public static final class State extends BlockEntityRenderState {
        Identifier map;
        SkyRenderer.Show sky;
        final List<float[]> pieces = new ArrayList<>();
        final ItemStackRenderState piece = new ItemStackRenderState();
    }

    /** One table's map, painted off the game's thread whenever something on it changed. */
    private static final class Sheet {
        private static int made;
        final Identifier id = ElysiumRoutes.id("table/" + made++);
        boolean shown, painting;
        long looked, stamp = -1;
        List<Piece> pieces;
        double scale, midX = Double.NaN, midZ;
        SketchPainter.Sketch sketch;
        SketchPainter.Relief relief;
        long left, top;
    }

    static final ExecutorService WORKER = Executors.newSingleThreadExecutor(task -> {
        Thread t = new Thread(task, "Elysium war table");
        t.setDaemon(true);
        return t;
    });
    /** Pixels across the table. */
    private static final int SIZE = 256;
    private static final float HIGH = 14 / 16f + 0.003f, RIM = 1 / 16f;
    /** The paper of the atlas's own book. */
    private static int[] paper;
    private static int paperWide, paperHigh;

    private ItemStack token;

    public TableRenderer(BlockEntityRendererProvider.Context context) { }

    /** What a sky table shows is wider and higher than the table. */
    @Override public boolean shouldRenderOffScreen() { return true; }

    @Override public State createRenderState() { return new State(); }

    @Override public void extractRenderState(WarTableEntity e, State s, float partial, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay breaking) {
        BlockEntityRenderer.super.extractRenderState(e, s, partial, camera, breaking);
        s.map = null;
        s.pieces.clear();
        s.sky = null;
        Level level = e.getLevel();
        if (level == null) return;
        if (e.sky()) { s.sky = SkyRenderer.refresh(e); return; }
        Sheet sheet = e.drawn instanceof Sheet was ? was : new Sheet();
        e.drawn = sheet;
        refresh(sheet, e);
        if (!sheet.shown) return;
        s.map = sheet.id;
        for (Piece p : e.pieces()) {
            double x = (p.x() * sheet.scale - sheet.left) / SIZE, z = (p.z() * sheet.scale - sheet.top) / SIZE;
            if (x > 0.1 && z > 0.1 && x < 0.9 && z < 0.9) s.pieces.add(new float[]{(float) x, (float) z, p.turned()});
        }
        if (token == null) token = new ItemStack(ElysiumWalkers.CONNECTOR);
        if (!s.pieces.isEmpty()) Minecraft.getInstance().getItemModelResolver().updateForTopItem(s.piece, token, ItemDisplayContext.NONE, level, null, 0);
    }

    @Override public void submit(State s, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
        if (s.sky != null) SkyRenderer.submit(s.sky, pose, out);
        if (s.map == null) return;
        out.submitCustomGeometry(pose, RenderTypes.entityCutout(s.map), (at, to) -> {
            // The wood shows all round.
            corner(at, to, s, RIM, RIM);
            corner(at, to, s, RIM, 1 - RIM);
            corner(at, to, s, 1 - RIM, 1 - RIM);
            corner(at, to, s, 1 - RIM, RIM);
        });
        for (float[] p : s.pieces) {
            pose.pushPose();
            pose.translate(p[0], HIGH + 0.06f, p[1]);
            pose.mulPose(Axis.YP.rotationDegrees(180 - p[2]));
            pose.scale(0.12f, 0.12f, 0.12f);
            s.piece.submit(pose, out, s.lightCoords, OverlayTexture.NO_OVERLAY, 0);
            pose.popPose();
        }
    }

    private static void corner(PoseStack.Pose at, VertexConsumer to, State s, float x, float z) {
        to.addVertex(at, x, HIGH, z).setColor(-1).setUv(x, z).setOverlay(OverlayTexture.NO_OVERLAY).setLight(s.lightCoords).setNormal(at, 0, 1, 0);
    }

    // ---- painting

    /** Every sheet with a picture in the graphics card's memory; those nobody has looked at for a while give it back. */
    private static final List<Sheet> SHOWN = new ArrayList<>();
    private static void sweep(long now) {
        SHOWN.removeIf(s -> {
            if (s.painting || now - s.looked < 30_000) return false;
            Minecraft.getInstance().getTextureManager().release(s.id);
            s.shown = false;
            s.pieces = null;
            return true;
        });
    }

    private static void refresh(Sheet sheet, WarTableEntity e) {
        long now = System.currentTimeMillis();
        if (sheet.painting || now - sheet.looked < 500) return;
        sheet.looked = now;
        sweep(now);
        SurfaceTiling land = WorldAtlasData.getOrCreate(e.getLevel().dimension()).surface();
        boolean moved = frame(sheet, e);
        boolean ground = moved || sheet.sketch == null && land.stamp() != sheet.stamp || land.stamp() != sheet.stamp && now % 8 == 0;
        if (!ground && e.pieces().equals(sheet.pieces)) return;
        sheet.pieces = e.pieces();
        sheet.painting = true;
        long stamp = land.stamp();
        int w = SIZE, h = SIZE;
        List<Piece> pieces = sheet.pieces;
        paper();
        WORKER.execute(() -> {
            int[] page = null;
            try {
                if (ground) {
                    int size = Math.max(w, h);
                    sheet.relief = SketchPainter.relief(land::patch, land.far(), sheet.scale, sheet.left, sheet.top, w, h, land.page());
                    sheet.sketch = SketchPainter.paint(land::patch, land.far(), land.marks(), sheet.scale, sheet.left, sheet.top, size, land.page());
                }
                page = page(sheet, pieces, w, h);
            } catch (Throwable t) { ElysiumRoutes.LOG.error("Could not draw a table's map", t); }
            int[] done = page;
            Minecraft.getInstance().execute(() -> {
                sheet.painting = false;
                if (ground) sheet.stamp = stamp;
                if (done == null) return;
                DynamicTexture texture = new DynamicTexture(sheet.id::toString, w, h, false);
                NativeImage image = texture.getPixels();
                for (int i = 0; i < done.length; i++) image.setPixel(i % w, i / w, done[i]);
                texture.upload();
                Minecraft.getInstance().getTextureManager().register(sheet.id, texture);
                if (!sheet.shown) SHOWN.add(sheet);
                sheet.shown = true;
            });
        });
    }

    /** Fits the map to what is on it: every mech and every stop, as large as they will go. True if that changed the frame. */
    private static boolean frame(Sheet sheet, WarTableEntity e) {
        Vec3 here = WarTableEntity.place(e.getLevel(), e.getBlockPos());
        double x0 = here.x, x1 = here.x, z0 = here.z, z1 = here.z;
        for (Piece p : e.pieces()) {
            x0 = Math.min(x0, p.x()); x1 = Math.max(x1, p.x()); z0 = Math.min(z0, p.z()); z1 = Math.max(z1, p.z());
            for (Route.Stop s : p.route().stops()) { x0 = Math.min(x0, s.x()); x1 = Math.max(x1, s.x()); z0 = Math.min(z0, s.z()); z1 = Math.max(z1, s.z()); }
        }
        int w = SIZE, h = SIZE;
        double scale = 1, room = 0.86;
        while (scale > 1 / 512.0 && ((x1 - x0) * scale > w * room || (z1 - z0) * scale > h * room)) scale /= 2;
        // Leaves the map where it is while everything still fits on it: a table that slides about can't be read.
        if (!Double.isNaN(sheet.midX) && scale <= sheet.scale * 2 && scale >= sheet.scale) {
            double l = sheet.left / sheet.scale, t = sheet.top / sheet.scale, edge = 0.04 * Math.min(w, h) / sheet.scale;
            if (x0 > l + edge && z0 > t + edge && x1 < l + w / sheet.scale - edge && z1 < t + h / sheet.scale - edge) return false;
        }
        sheet.scale = scale;
        sheet.midX = (x0 + x1) / 2;
        sheet.midZ = (z0 + z1) / 2;
        sheet.left = Math.round(sheet.midX * scale - w / 2.0);
        sheet.top = Math.round(sheet.midZ * scale - h / 2.0);
        return true;
    }

    private static int[] page(Sheet sheet, List<Piece> pieces, int w, int h) {
        int[] page = new int[w * h];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) page[y * w + x] = paper[bounce(y, paperHigh) * paperWide + bounce(x, paperWide)];
        if (sheet.sketch != null) {
            int size = Math.max(w, h);
            int[] land = sheet.sketch.shaded(sheet.relief == null ? new SketchPainter.Relief(0, 1000) : sheet.relief);
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) { int p = land[y * size + x]; if (p >>> 24 != 0) Charcoal.blend(page, y * w + x, p, (p >>> 24) / 255f); }
        }
        for (Piece p : pieces) {
            List<Route.Stop> stops = p.route().stops();
            if (stops.isEmpty()) continue;
            boolean done = p.done();
            int next = Math.min(p.next(), stops.size() - 1);
            double x = on(sheet, p.x(), true), y = on(sheet, p.z(), false);
            if (!done) {
                double wx = x, wy = y;
                for (int k = 0; k + 1 < p.way().size(); k += 2) {
                    double tx = on(sheet, p.way().get(k), true), ty = on(sheet, p.way().get(k + 1), false);
                    Charcoal.stroke(page, w, h, wx, wy, tx, ty, 1.8, Charcoal.GRAPHITE, 0.75f);
                    wx = tx;
                    wy = ty;
                }
                Charcoal.stroke(page, w, h, x, y, on(sheet, stops.get(next).x(), true), on(sheet, stops.get(next).z(), false), 6.5, Charcoal.RED, 1);
            }
            for (int n = 0; n < stops.size(); n++) {
                double sx = on(sheet, stops.get(n).x(), true), sy = on(sheet, stops.get(n).z(), false);
                Route.Stop from = n > 0 ? stops.get(n - 1) : p.route().patrol() && stops.size() > 2 ? stops.getLast() : null;
                float strength = p.route().patrol() || n > next && !done ? 1 : 0.4f;
                if (from != null) Charcoal.stroke(page, w, h, on(sheet, from.x(), true), on(sheet, from.z(), false), sx, sy, 6.5, Charcoal.RED, strength);
                boolean last = n == stops.size() - 1 && !p.route().patrol();
                double r = last ? 10 : 5;
                float mark = p.route().patrol() || n >= next && !done ? 1 : 0.4f;
                Charcoal.stroke(page, w, h, sx - r, sy - r, sx + r, sy + r, last ? 6 : 8, Charcoal.RED, mark);
                Charcoal.stroke(page, w, h, sx + r, sy - r, sx - r, sy + r, last ? 6 : 8, Charcoal.RED, mark);
            }
        }
        return page;
    }

    private static double on(Sheet s, double at, boolean x) { return (at + 0.5) * s.scale - (x ? s.left : s.top); }
    private static int bounce(int n, int size) { n %= 2 * size; return n < size ? n : 2 * size - 1 - n; }

    private static void paper() {
        if (paper != null) return;
        // A page of the book, clear of its border and its fold.
        int x0 = 30, y0 = 24, wide = 110, high = 168;
        int[] found = new int[wide * high];
        try (var in = Minecraft.getInstance().getResourceManager().open(AntiqueAtlas.id("textures/gui/book.png")); NativeImage image = NativeImage.read(in)) {
            for (int y = 0; y < high; y++) for (int x = 0; x < wide; x++) found[y * wide + x] = 0xFF000000 | image.getPixel(x0 + x, y0 + y);
        } catch (java.io.IOException | RuntimeException e) { java.util.Arrays.fill(found, 0xFFEBD4A4); }
        paperWide = wide;
        paperHigh = high;
        paper = found;
    }
}
