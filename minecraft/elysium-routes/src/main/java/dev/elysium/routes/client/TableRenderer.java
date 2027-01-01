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
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Lays the map on a table: the same charcoal drawing as the atlas, the routes in red over it, and a small standing piece for each mech. */
public final class TableRenderer implements BlockEntityRenderer<WarTableEntity, TableRenderer.State> {
    public static final class State extends BlockEntityRenderState {
        Identifier map;
        /** The corner of this block on the sheet, and its size, in blocks; which of its sides are the table's edge. */
        int x, z, wide, deep;
        boolean head;
        final List<float[]> pieces = new ArrayList<>();
        final ItemStackRenderState piece = new ItemStackRenderState();
    }

    /** What one block knows of its table. */
    private static final class Part {
        long until;
        WarTableEntity head;
        int x, z, wide, deep;
        Sheet sheet;
    }

    /** One table's map, painted off the game's thread whenever something on it changed. */
    private static final class Sheet {
        private static int made;
        final Identifier id = ElysiumRoutes.id("table/" + made++);
        boolean shown, painting;
        long looked, stamp = -1;
        List<Piece> pieces;
        double scale, midX = Double.NaN, midZ;
        int wide, deep, px;
        SketchPainter.Sketch sketch;
        SketchPainter.Relief relief;
        long left, top;
    }

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(task -> {
        Thread t = new Thread(task, "Elysium war table");
        t.setDaemon(true);
        return t;
    });
    /** Pixels to a block of table, and across the largest sheet. */
    private static final int FINE = 128, LARGEST = 640;
    private static final float HIGH = 14 / 16f + 0.003f, RIM = 1 / 16f;
    /** The paper of the atlas's own book. */
    private static int[] paper;
    private static int paperWide, paperHigh;

    private ItemStack token;

    public TableRenderer(BlockEntityRendererProvider.Context context) { }

    @Override public State createRenderState() { return new State(); }

    @Override public void extractRenderState(WarTableEntity e, State s, float partial, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay breaking) {
        BlockEntityRenderer.super.extractRenderState(e, s, partial, camera, breaking);
        s.map = null;
        s.pieces.clear();
        Level level = e.getLevel();
        if (level == null) return;
        Part part = e.drawn instanceof Part p ? p : new Part();
        e.drawn = part;
        if (level.getGameTime() > part.until || part.head == null || part.head.isRemoved()) {
            part.until = level.getGameTime() + 20;
            part.head = WarTableEntity.head(level, e.getBlockPos());
            int x0 = Integer.MAX_VALUE, z0 = x0, x1 = Integer.MIN_VALUE, z1 = x1;
            for (BlockPos p : WarTableEntity.whole(level, e.getBlockPos())) { x0 = Math.min(x0, p.getX()); z0 = Math.min(z0, p.getZ()); x1 = Math.max(x1, p.getX()); z1 = Math.max(z1, p.getZ()); }
            part.x = e.getBlockPos().getX() - x0;
            part.z = e.getBlockPos().getZ() - z0;
            part.wide = x1 - x0 + 1;
            part.deep = z1 - z0 + 1;
        }
        if (part.head == null) return;
        Part lead = part.head == e ? part : part.head.drawn instanceof Part p ? p : null;
        if (lead == null) return;
        if (part.head == e) {
            if (part.sheet == null) part.sheet = new Sheet();
            refresh(part.sheet, e, part.wide, part.deep);
        }
        Sheet sheet = lead.sheet;
        if (sheet == null || !sheet.shown || sheet.wide != part.wide || sheet.deep != part.deep) return;
        s.map = sheet.id;
        s.x = part.x;
        s.z = part.z;
        s.wide = part.wide;
        s.deep = part.deep;
        s.head = part.head == e;
        if (!s.head) return;
        for (Piece p : e.pieces()) {
            double x = (p.x() * sheet.scale - sheet.left) / sheet.px, z = (p.z() * sheet.scale - sheet.top) / sheet.px;
            if (x > 0.1 && z > 0.1 && x < part.wide - 0.1 && z < part.deep - 0.1) s.pieces.add(new float[]{(float) x - part.x, (float) z - part.z, p.turned()});
        }
        if (token == null) token = new ItemStack(ElysiumWalkers.CONNECTOR);
        if (!s.pieces.isEmpty()) Minecraft.getInstance().getItemModelResolver().updateForTopItem(s.piece, token, ItemDisplayContext.NONE, level, null, 0);
    }

    @Override public void submit(State s, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
        if (s.map == null) return;
        out.submitCustomGeometry(pose, RenderTypes.entityCutout(s.map), (at, to) -> {
            // The wood shows all round the outside, and nowhere between two blocks of one table.
            float x0 = s.x == 0 ? RIM : 0, z0 = s.z == 0 ? RIM : 0, x1 = s.x == s.wide - 1 ? 1 - RIM : 1, z1 = s.z == s.deep - 1 ? 1 - RIM : 1;
            corner(at, to, s, x0, z0);
            corner(at, to, s, x0, z1);
            corner(at, to, s, x1, z1);
            corner(at, to, s, x1, z0);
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
        to.addVertex(at, x, HIGH, z).setColor(-1).setUv((s.x + x) / s.wide, (s.z + z) / s.deep).setOverlay(OverlayTexture.NO_OVERLAY).setLight(s.lightCoords).setNormal(at, 0, 1, 0);
    }

    // ---- painting

    private static void refresh(Sheet sheet, WarTableEntity e, int wide, int deep) {
        long now = System.currentTimeMillis();
        if (sheet.painting || now - sheet.looked < 500) return;
        sheet.looked = now;
        SurfaceTiling land = WorldAtlasData.getOrCreate(e.getLevel().dimension()).surface();
        boolean resized = sheet.wide != wide || sheet.deep != deep, moved = frame(sheet, e, wide, deep);
        boolean ground = moved || resized || sheet.sketch == null && land.stamp() != sheet.stamp || land.stamp() != sheet.stamp && now % 8 == 0;
        if (!ground && e.pieces().equals(sheet.pieces)) return;
        sheet.pieces = e.pieces();
        sheet.painting = true;
        long stamp = land.stamp();
        int w = wide * sheet.px, h = deep * sheet.px;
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
                sheet.wide = wide;
                sheet.deep = deep;
                sheet.shown = true;
            });
        });
    }

    /** Fits the map to what is on it: every mech and every stop, as large as they will go. True if that changed the frame. */
    private static boolean frame(Sheet sheet, WarTableEntity e, int wide, int deep) {
        Vec3 here = WarTableEntity.place(e.getLevel(), e.getBlockPos());
        double x0 = here.x, x1 = here.x, z0 = here.z, z1 = here.z;
        for (Piece p : e.pieces()) {
            x0 = Math.min(x0, p.x()); x1 = Math.max(x1, p.x()); z0 = Math.min(z0, p.z()); z1 = Math.max(z1, p.z());
            for (Route.Stop s : p.route().stops()) { x0 = Math.min(x0, s.x()); x1 = Math.max(x1, s.x()); z0 = Math.min(z0, s.z()); z1 = Math.max(z1, s.z()); }
        }
        int px = Math.min(FINE, LARGEST / Math.max(wide, deep)), w = wide * px, h = deep * px;
        double scale = 1, room = 0.86;
        while (scale > 1 / 512.0 && ((x1 - x0) * scale > w * room || (z1 - z0) * scale > h * room)) scale /= 2;
        // Leaves the map where it is while everything still fits on it: a table that slides about can't be read.
        if (!Double.isNaN(sheet.midX) && sheet.px == px && scale <= sheet.scale * 2 && scale >= sheet.scale && sheet.wide == wide && sheet.deep == deep) {
            double l = sheet.left / sheet.scale, t = sheet.top / sheet.scale, edge = 0.04 * Math.min(w, h) / sheet.scale;
            if (x0 > l + edge && z0 > t + edge && x1 < l + w / sheet.scale - edge && z1 < t + h / sheet.scale - edge) return false;
        }
        sheet.px = px;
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
            boolean done = p.doing() == March.State.ARRIVED;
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
                Charcoal.stroke(page, w, h, x, y, on(sheet, stops.get(next).x(), true), on(sheet, stops.get(next).z(), false), 4.2, Charcoal.RED, 1);
            }
            for (int n = 0; n < stops.size(); n++) {
                double sx = on(sheet, stops.get(n).x(), true), sy = on(sheet, stops.get(n).z(), false);
                Route.Stop from = n > 0 ? stops.get(n - 1) : p.route().patrol() && stops.size() > 2 ? stops.getLast() : null;
                float strength = p.route().patrol() || n > next && !done ? 1 : 0.4f;
                if (from != null) Charcoal.stroke(page, w, h, on(sheet, from.x(), true), on(sheet, from.z(), false), sx, sy, 4.2, Charcoal.RED, strength);
                boolean last = n == stops.size() - 1 && !p.route().patrol();
                double r = last ? 7 : 3.5;
                float mark = p.route().patrol() || n >= next && !done ? 1 : 0.4f;
                Charcoal.stroke(page, w, h, sx - r, sy - r, sx + r, sy + r, last ? 4.5 : 6, Charcoal.RED, mark);
                Charcoal.stroke(page, w, h, sx + r, sy - r, sx - r, sy + r, last ? 4.5 : 6, Charcoal.RED, mark);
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
