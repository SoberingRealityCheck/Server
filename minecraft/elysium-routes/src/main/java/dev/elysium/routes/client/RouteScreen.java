package dev.elysium.routes.client;

import dev.elysium.map.MapRuler;
import dev.elysium.routes.March;
import dev.elysium.routes.OrderPayload;
import dev.elysium.routes.Piece;
import dev.elysium.routes.Route;
import dev.elysium.routes.WarTableEntity;
import dev.elysium.walkers.ElysiumWalkers;
import folk.sisby.antique_atlas.gui.AtlasOverlay;
import folk.sisby.antique_atlas.gui.AtlasRenderer;
import folk.sisby.antique_atlas.gui.AtlasScreen;
import folk.sisby.antique_atlas.gui.BookmarkButton;
import folk.sisby.antique_atlas.WorldAtlasData;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * The atlas opened on a war table: a click puts a stop on the map, and the chosen mech walks from one to the next. On a sky table it is an airship, the
 * routes are light, and a strip along the foot of the page shows the land and the stops from the side, where their heights are set.
 */
public final class RouteScreen extends AtlasScreen {
    /** Chunks to a tile when it opens: about seven hundred blocks across the page. */
    private static final int OPENING = 2;
    private static final double NEAR = 6;

    private final WarTableEntity table;
    private final boolean sky;
    private final double wasX = mapOffsetX, wasZ = mapOffsetY;
    private final int wasPixels = tilePixels, wasChunks = tileChunks;
    private final List<Tab> tabs = new ArrayList<>();
    private UUID chosen;
    /** What was drawn here and the table hasn't said back yet. */
    private Route drawn;
    private long drawnAt;
    private int held = -1;
    private double pressX, pressY;
    private boolean pressed;

    private RouteScreen(WarTableEntity table) {
        this.table = table;
        sky = table.sky();
        tab("march", sky ? "minecraft:textures/item/wind_charge.png" : "minecraft:textures/item/iron_boots.png", sky ? 0x4E7F7C : 0x8C2F1C, t -> send(route(), !going()));
        tab("patrol", "minecraft:textures/item/lead.png", 0xB08A4A, t -> send(new Route(route().stops(), !route().patrol(), route().pace()), going()));
        tab("pace", null, 0x7C8C5A, t -> send(new Route(route().stops(), route().patrol(), route().pace() % 5 + 1), going()));
        tab("clear", "antique_atlas:textures/gui/eraser.png", 0xB9AE96, t -> send(route().with(List.of()), false));
        tab("next", "minecraft:textures/item/spyglass.png", 0x5E7C8C, t -> next());
    }

    static void open(WarTableEntity table) {
        RouteScreen s = new RouteScreen(table);
        Minecraft mc = Minecraft.getInstance();
        s.init();
        s.prepareToOpen();
        while (tileChunks > OPENING) s.zoomIn(false, 16);
        while (tilePixels > 16 || tileChunks < OPENING) s.zoomOut(false, OPENING);
        s.playerBookmark.setSelected(false);
        Piece p = s.piece();
        var here = WarTableEntity.place(table.getLevel(), table.getBlockPos());
        s.setMapPosition(p == null ? (int) here.x : p.x(), p == null ? (int) here.z : p.z());
        s.tick();
        mc.gui.setScreen(s);
    }

    /** A game played alone goes on, or no order would be heard until the map was put away. */
    @Override public boolean isPauseScreen() { return false; }

    /** The atlas itself stays where its owner left it. */
    @Override public void removed() {
        super.removed();
        mapOffsetX = wasX;
        mapOffsetY = wasZ;
        tilePixels = wasPixels;
        tileChunks = wasChunks;
    }

    // ---- what is on the table

    private List<Piece> pieces() { return table.pieces(); }
    private Piece piece() {
        for (Piece p : pieces()) if (p.id().equals(chosen)) return p;
        if (pieces().isEmpty()) return null;
        chosen = pieces().getFirst().id();
        drawn = null;
        return pieces().getFirst();
    }
    private Route route() {
        Piece p = piece();
        if (drawn != null && (p == null || p.route().equals(drawn) || System.currentTimeMillis() - drawnAt > 2000)) drawn = null;
        return drawn != null ? drawn : p == null ? Route.NONE : p.route();
    }
    private boolean going() {
        Piece p = piece();
        return p != null && p.doing() != March.State.HALTED && p.doing() != March.State.ARRIVED;
    }
    private void send(Route route, boolean go) {
        Piece p = piece();
        if (p == null) return;
        drawn = route;
        drawnAt = System.currentTimeMillis();
        ClientPlayNetworking.send(new OrderPayload(table.getBlockPos(), p.id(), route, go && !route.stops().isEmpty()));
    }
    private void draw(Route route) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, 1.3F, 0.35F));
        send(route, going());
    }
    private void next() {
        for (int i = 0; i < pieces().size(); i++) if (pieces().get(i).id().equals(chosen)) { choose(pieces().get((i + 1) % pieces().size())); return; }
    }
    private void choose(Piece p) {
        chosen = p.id();
        drawn = null;
        playerBookmark.setSelected(false);
        setMapPosition(p.x(), p.z());
    }

    static Component title(Piece p) {
        return !p.name().isBlank() ? Component.literal(p.name()) : p.legs() == 0 ? Component.translatable("gui.elysium_routes.far_mech") : p.legs() == Piece.SHIP ? Component.translatable("gui.elysium_routes.ship") : Component.translatable("gui.elysium_routes.mech", p.legs());
    }

    /** The sky table's own words where it has them. */
    private String word(String key) { return "gui.elysium_routes." + (sky ? "sky." : "") + key; }

    // ---- drawing

    private double mapX(double x) { return worldXToScreenX(x + 0.5); }
    private double mapY(double z) { return worldZToScreenY(z + 0.5); }

    void draw(AtlasOverlay.RenderContext c) {
        GuiGraphicsExtractor g = c.graphics();
        g.pose().pushMatrix();
        g.pose().translate(-getGuiX(), -getGuiY());
        Piece mine = piece();
        // Light needs the dark: the paper is dimmed under it.
        if (sky) g.fill(getGuiX(), getGuiY(), getGuiX() + bookWidth, getGuiY() + bookHeight, 0xB4000000 | Glow.DARK);
        for (Piece p : pieces()) if (p != mine) route(g, p, p.route(), 0.4f);
        if (mine != null) route(g, mine, route(), 1);
        for (Piece p : pieces()) {
            double a = Math.toRadians(p.turned()), x = mapX(p.x()), y = mapY(p.z());
            if (sky) { dart(g, x, y, a, p == mine ? 1 : 0.6f); continue; }
            Charcoal.stroke(g, x, y, x - Math.sin(a) * 11, y + Math.cos(a) * 11, 1.6, Charcoal.GRAPHITE, 1, 3);
            g.pose().pushMatrix();
            g.pose().translate((float) x, (float) y);
            float size = p == mine ? 0.75f : 0.55f;
            g.pose().scale(size, size);
            g.item(new ItemStack(ElysiumWalkers.CONNECTOR), -8, -8);
            g.pose().popMatrix();
        }
        if (sky && mine != null) side.draw(g, mine);
        g.pose().popMatrix();
    }

    private static void dart(GuiGraphicsExtractor g, double x, double y, double a, float strength) {
        double fx = -Math.sin(a), fy = Math.cos(a);
        double[][] c = {{x + fx * 8, y + fy * 8}, {x - fx * 5 - fy * 4.5, y - fy * 5 + fx * 4.5}, {x - fx * 2.5, y - fy * 2.5}, {x - fx * 5 + fy * 4.5, y - fy * 5 - fx * 4.5}};
        for (int k = 0; k < 4; k++) Glow.line(g, c[k][0], c[k][1], c[(k + 1) % 4][0], c[(k + 1) % 4][1], 1.3, Glow.LIGHT, strength);
    }

    private void route(GuiGraphicsExtractor g, Piece p, Route r, float strength) {
        if (r.stops().isEmpty()) return;
        int next = Math.min(p.next(), r.stops().size() - 1);
        boolean done = p.doing() == March.State.ARRIVED;
        double x = mapX(p.x()), y = mapY(p.z());
        if (!done) {
            // Its own way first, in pencil, under the line it was told to follow.
            double wx = x, wy = y;
            for (int k = 0; k + 1 < p.way().size(); k += 2) {
                double tx = mapX(p.way().get(k)), ty = mapY(p.way().get(k + 1));
                Charcoal.stroke(g, wx, wy, tx, ty, 1, Charcoal.GRAPHITE, 0.7f * strength, 17);
                wx = tx;
                wy = ty;
            }
            line(g, x, y, r.stops().get(next), next, strength);
        }
        for (int n = 0; n < r.stops().size(); n++) {
            Route.Stop s = r.stops().get(n);
            // What lies behind it is half rubbed out, unless it will come round again.
            float now = n >= next && !done || r.patrol() ? strength : 0.4f * strength;
            if (n > 0) line(g, mapX(r.stops().get(n - 1).x()), mapY(r.stops().get(n - 1).z()), s, n, n > next && !done || r.patrol() ? strength : 0.4f * strength);
            else if (r.patrol() && r.stops().size() > 2) { Route.Stop last = r.stops().getLast(); line(g, mapX(last.x()), mapY(last.z()), s, 99, strength); }
            mark(g, mapX(s.x()), mapY(s.z()), n == r.stops().size() - 1 && !r.patrol(), now, n == held || held < 0 && n == over(getMouseX(), getMouseY()) && p == piece(), s);
        }
    }

    private void line(GuiGraphicsExtractor g, double x, double y, Route.Stop to, int seed, float strength) {
        if (sky) { Glow.dashes(g, x, y, mapX(to.x()), mapY(to.z()), 1.2, Glow.LIGHT, strength); return; }
        Charcoal.stroke(g, x, y, mapX(to.x()), mapY(to.z()), 2.4, Charcoal.RED, strength, seed * 31L + 7);
    }

    /** A dab to pass by, and a cross to stop at. */
    private void mark(GuiGraphicsExtractor g, double x, double y, boolean last, float strength, boolean hot, Route.Stop s) {
        double r = (last ? 4 : 2.2) + (hot ? 1 : 0);
        if (sky) {
            Glow.mark(g, x, y, r + 1, last, strength);
            if (s.height() == Route.Stop.GROUND || strength < 0.5f) return;
            g.pose().pushMatrix();
            g.pose().translate((float) x + 7, (float) y - 3);
            g.pose().scale(0.75f, 0.75f);
            g.text(font, "Y " + s.height(), 0, 0, 0xFF000000 | Glow.LIGHT, false);
            g.pose().popMatrix();
            return;
        }
        double lean = ((s.x() * 31 + s.z()) & 7) / 7.0 - 0.5;
        Charcoal.stroke(g, x - r, y - r + lean, x + r, y + r - lean, last ? 2.6 : 3.6, Charcoal.RED, strength, s.x());
        Charcoal.stroke(g, x + r + lean, y - r, x - r - lean, y + r, last ? 2.6 : 3.6, Charcoal.RED, strength, s.z());
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partial) {
        Piece p = piece();
        for (Tab t : tabs) t.look();
        super.extractRenderState(g, mouseX, mouseY, partial);
        Component say;
        if (p == null) say = Component.translatable(word("nobody"));
        else if (route().stops().isEmpty()) say = Component.translatable(word("draw"), title(p));
        else {
            Route r = route();
            int next = Math.min(p.next(), r.stops().size() - 1);
            double left = Math.hypot(r.stops().get(next).x() - p.x(), r.stops().get(next).z() - p.z());
            for (int n = next + 1; n < r.stops().size(); n++) left += Math.hypot(r.stops().get(n).x() - r.stops().get(n - 1).x(), r.stops().get(n).z() - r.stops().get(n - 1).z());
            boolean metres = dev.elysium.map.CubicWorld.is(Level.OVERWORLD) && dim() == Level.OVERWORLD;
            say = Component.translatable("gui.elysium_routes.state." + p.doing().name().toLowerCase(java.util.Locale.ROOT), title(p), next + 1, r.stops().size(), MapRuler.label(left, metres));
        }
        int wide = font.width(say), x = getGuiX() + bookWidth / 2 - wide / 2, y = getGuiY() + bookHeight - AtlasRenderer.MAP_BORDER_HEIGHT - 14;
        g.fill(x - 4, y - 3, x + wide + 3, y + 11, 0xFF7A4E26);
        g.fill(x - 3, y - 2, x + wide + 2, y + 10, 0xF2EBD4A4);
        g.text(font, say, x, y, 0xFF4A2A18, false);
    }

    // ---- hands on the map

    private int over(double mouseX, double mouseY) {
        int best = -1;
        double least = NEAR;
        List<Route.Stop> stops = route().stops();
        for (int n = 0; n < stops.size(); n++) {
            double d = Math.hypot(mapX(stops.get(n).x()) - mouseX, mapY(stops.get(n).z()) - mouseY);
            if (d < least) { least = d; best = n; }
        }
        return best;
    }

    /** Where in the route a click belongs: between two stops if it falls on the line between them, and otherwise at the end. */
    private int place(double mouseX, double mouseY) {
        List<Route.Stop> stops = route().stops();
        for (int n = 1; n < stops.size(); n++) {
            double ax = mapX(stops.get(n - 1).x()), ay = mapY(stops.get(n - 1).z()), bx = mapX(stops.get(n).x()) - ax, by = mapY(stops.get(n).z()) - ay, all = bx * bx + by * by;
            double t = all < 1 ? 0 : Math.clamp(((mouseX - ax) * bx + (mouseY - ay) * by) / all, 0, 1);
            if (Math.hypot(ax + t * bx - mouseX, ay + t * by - mouseY) < NEAR * 0.7) return n;
        }
        return stops.size();
    }

    private Route.Stop stop(double mouseX, double mouseY, int place) {
        int x = screenXToWorldX(mouseX), z = screenYToWorldZ(mouseY);
        if (!sky) return new Route.Stop(x, z);
        List<Route.Stop> stops = route().stops();
        // As high as the stop before it, and clear of the land.
        float land = land(x, z);
        int high = place > 0 && stops.get(place - 1).height() != Route.Stop.GROUND ? stops.get(place - 1).height() : Math.max(piece().y(), Float.isNaN(land) ? piece().y() + 40 : Math.round(land) + 40);
        return new Route.Stop(x, z, Float.isNaN(land) ? high : Math.max(high, Math.round(land) + 12));
    }
    private Route.Stop moved(Route.Stop was, double mouseX, double mouseY) { return new Route.Stop(screenXToWorldX(mouseX), screenYToWorldZ(mouseY), was.height()); }
    private float land(int x, int z) { return WorldAtlasData.getOrCreate(table.getLevel().dimension()).surface().heightAt(x, z); }
    private void lift(int n, int high) { Route.Stop s = route().stops().get(n); drawn = route().move(n, new Route.Stop(s.x(), s.z(), Math.clamp(high, -2000, 9000))); drawnAt = System.currentTimeMillis(); }
    private int high(Route.Stop s) { float land = land(s.x(), s.z()); return s.height() != Route.Stop.GROUND ? s.height() : Float.isNaN(land) ? piece().y() : Math.round(land) + 24; }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        updateMouse(event.x(), event.y());
        boolean free = isMouseOverMap && markerModal.getParent() == null && state.is(NORMAL) && piece() != null && !Minecraft.getInstance().hasShiftDown();
        if (sky && free && event.button() == 0 && side.press(event.x(), event.y())) return true;
        int on = free ? over(event.x(), event.y()) : -1;
        if (on >= 0 && event.button() == 1) { draw(route().drop(on)); return true; }
        if (on >= 0 && event.button() == 0) { held = on; return true; }
        boolean done = super.mouseClicked(event, doubled);
        pressed = free && event.button() == 0 && isDragging;
        pressX = event.x();
        pressY = event.y();
        return done;
    }

    @Override public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (side.held >= 0) { side.drag(event.y()); return true; }
        if (held >= 0) {
            updateMouse(event.x(), event.y());
            if (isMouseOverMap && held < route().stops().size()) { drawn = route().move(held, moved(route().stops().get(held), event.x(), event.y())); drawnAt = System.currentTimeMillis(); }
            return true;
        }
        if (Math.hypot(event.x() - pressX, event.y() - pressY) > 3) pressed = false;
        return super.mouseDragged(event, dx, dy);
    }

    @Override public boolean mouseReleased(MouseButtonEvent event) {
        if (side.held >= 0) { side.held = -1; if (drawn != null) draw(drawn); return true; }
        if (held >= 0) {
            held = -1;
            if (drawn != null) draw(drawn);
            return true;
        }
        boolean add = pressed && event.button() == 0;
        pressed = false;
        boolean done = super.mouseReleased(event);
        if (!add) return done;
        // Somebody's own mech under the cursor is chosen and not walked over.
        for (Piece p : pieces()) if (!p.id().equals(chosen) && Math.hypot(mapX(p.x()) - event.x(), mapY(p.z()) - event.y()) < NEAR) { choose(p); return true; }
        if (route().stops().size() < Route.MOST) { int at = place(event.x(), event.y()); draw(route().add(at, stop(event.x(), event.y(), at))); }
        return true;
    }

    /** The wheel over a stop lifts and lowers it: five blocks a notch, one with Ctrl held. */
    @Override public boolean mouseScrolled(double mouseX, double mouseY, double dx, double dy) {
        if (sky && dy != 0 && piece() != null) {
            int on = side.inside(mouseX, mouseY) ? side.over(mouseX) : over(mouseX, mouseY);
            if (on >= 0) { lift(on, high(route().stops().get(on)) + (int) Math.signum(dy) * (Minecraft.getInstance().hasControlDown() ? 1 : 5)); send(drawn, going()); return true; }
            if (side.inside(mouseX, mouseY)) return true;
        }
        return super.mouseScrolled(mouseX, mouseY, dx, dy);
    }

    private final Side side = new Side();

    /** The route from the side: how far along the foot, how high up. */
    private final class Side {
        private static final int TALL = 46, SAMPLES = 120;
        int held = -1;
        private double low, rise, grabbed;
        private int from;
        private float[] land;
        private List<Route.Stop> landOf;
        private long landAt;
        private double[] along = {};

        private int left() { return getGuiX() + AtlasRenderer.MAP_BORDER_WIDTH + 6; }
        private int wide() { return bookWidth - 2 * AtlasRenderer.MAP_BORDER_WIDTH - 12; }
        private int foot() { return getGuiY() + bookHeight - AtlasRenderer.MAP_BORDER_HEIGHT - 22; }
        boolean inside(double x, double y) { return !route().stops().isEmpty() && x >= left() && x <= left() + wide() && y >= foot() - TALL && y <= foot(); }

        /** Where each stop comes along the strip, from 0 to 1; the ship stands at the start, behind the stop it makes for. */
        private void lay(Piece p) {
            List<Route.Stop> stops = route().stops();
            along = new double[stops.size()];
            double sum = 0, x = p.x(), z = p.z();
            for (int n = 0; n < along.length; n++) { Route.Stop s = stops.get(n); sum += Math.hypot(s.x() - x, s.z() - z); along[n] = sum; x = s.x(); z = s.z(); }
            for (int n = 0; n < along.length; n++) along[n] /= Math.max(1, sum);
            long now = System.currentTimeMillis();
            boolean same = landOf != null && landOf.size() == stops.size();
            if (same) for (int n = 0; n < stops.size(); n++) same &= landOf.get(n).x() == stops.get(n).x() && landOf.get(n).z() == stops.get(n).z();
            if (!same || now - landAt > 2000) {
                landOf = stops;
                landAt = now;
                land = new float[SAMPLES + 1];
                int leg = 0;
                for (int k = 0; k <= SAMPLES; k++) {
                    double at = k / (double) SAMPLES;
                    while (leg < along.length - 1 && along[leg] < at) leg++;
                    double a = leg == 0 ? 0 : along[leg - 1], t = along[leg] - a < 1e-9 ? 1 : Math.clamp((at - a) / (along[leg] - a), 0, 1);
                    double x0 = leg == 0 ? p.x() : stops.get(leg - 1).x(), z0 = leg == 0 ? p.z() : stops.get(leg - 1).z();
                    land[k] = RouteScreen.this.land((int) Math.round(x0 + (stops.get(leg).x() - x0) * t), (int) Math.round(z0 + (stops.get(leg).z() - z0) * t));
                }
            }
            // Short gaps, mostly water nobody has measured, lie as low as their lower side.
            for (int k = 1; k < land.length; k++) if (Float.isNaN(land[k]) && !Float.isNaN(land[k - 1])) {
                int to = k;
                while (to < land.length && Float.isNaN(land[to])) to++;
                if (to < land.length && to - k <= 12) { float low = Math.min(land[k - 1], land[to]); for (int i = k; i < to; i++) land[i] = low; }
            }
            // The scale stays as it is while a stop is being dragged up or down.
            if (held >= 0) return;
            double lo = p.y(), hi = p.y();
            for (float h : land) if (!Float.isNaN(h)) { lo = Math.min(lo, h); hi = Math.max(hi, h); }
            for (Route.Stop s : stops) { lo = Math.min(lo, high(s)); hi = Math.max(hi, high(s)); }
            low = lo - 6;
            rise = (TALL - 4) / Math.max(80, (hi - lo) * 1.25 + 12);
        }
        private double x(double along) { return left() + along * wide(); }
        private double y(double high) { return Math.clamp(foot() - (high - low) * rise, foot() - TALL + 1, foot()); }

        void draw(GuiGraphicsExtractor g, Piece p) {
            if (route().stops().isEmpty()) { held = -1; return; }
            lay(p);
            int x0 = left(), x1 = x0 + wide(), y1 = foot(), y0 = y1 - TALL;
            g.fill(x0 - 2, y0, x1 + 2, y1 + 2, 0xD0000000 | Glow.DARK);
            double px = 0, py = 0;
            for (int k = 0; k <= SAMPLES; k++) {
                double x = x(k / (double) SAMPLES), y = Float.isNaN(land[k]) ? y1 : y(land[k]);
                if (k > 0 && !Float.isNaN(land[k]) && !Float.isNaN(land[k - 1])) {
                    g.fill((int) Math.floor(px), (int) Math.round(y), (int) Math.floor(x) + (k == SAMPLES ? 1 : 0), y1 + 1, 0x38000000 | Glow.DIM);
                    Glow.line(g, px, py, x, y, 0.5, Glow.DIM, 0.9f);
                }
                px = x;
                py = y;
            }
            px = x(0);
            py = y(p.y());
            Glow.line(g, px, py - 3, px, py + 3, 1.2, Glow.LIGHT, 1);
            int on = held >= 0 ? held : inside(getMouseX(), getMouseY()) ? over(getMouseX()) : RouteScreen.this.over(getMouseX(), getMouseY());
            List<Route.Stop> stops = route().stops();
            for (int n = 0; n < stops.size(); n++) {
                double x = x(along[n]), y = y(high(stops.get(n)));
                Glow.line(g, px, py, x, y, 0.9, Glow.LIGHT, 0.9f);
                Glow.line(g, x, y, x, y1, 0.4, Glow.LIGHT, 0.35f);
                px = x;
                py = y;
            }
            for (int n = 0; n < stops.size(); n++) {
                double x = x(along[n]), y = y(high(stops.get(n)));
                Glow.mark(g, x, y, n == on ? 4 : 2.6, n == stops.size() - 1 && !route().patrol(), 1);
                if (n != on) continue;
                String say = "Y " + high(stops.get(n));
                float under = RouteScreen.this.land(stops.get(n).x(), stops.get(n).z());
                if (!Float.isNaN(under)) say += "  (" + Component.translatable("gui.elysium_routes.sky.over", high(stops.get(n)) - Math.round(under)).getString() + ")";
                int tx = (int) Math.clamp(x - font.width(say) / 2.0, x0, x1 - font.width(say));
                g.fill(tx - 2, y0 - 11, tx + font.width(say) + 2, y0 - 1, 0xD0000000 | Glow.DARK);
                g.text(font, say, tx, y0 - 10, 0xFF000000 | Glow.LIGHT, false);
            }
        }

        int over(double mouseX) {
            int best = -1;
            double least = 9;
            for (int n = 0; n < along.length && n < route().stops().size(); n++) { double d = Math.abs(x(along[n]) - mouseX); if (d < least) { least = d; best = n; } }
            return best;
        }
        boolean press(double x, double y) {
            if (!inside(x, y)) return false;
            held = over(x);
            if (held >= 0) { grabbed = y; from = high(route().stops().get(held)); }
            return true;
        }
        void drag(double y) { if (held < route().stops().size()) lift(held, from + (int) Math.round((grabbed - y) / rise)); }
    }

    // ---- the tabs along the top

    private void tab(String name, String icon, int tint, Consumer<Tab> does) {
        Tab t = new Tab(name, icon == null ? null : Identifier.parse(icon), tint);
        t.addListener(b -> does.accept(t));
        addChild(t).offsetGuiCoords(24 + tabs.size() * (BookmarkButton.HEIGHT + 2), -13);
        tabs.add(t);
    }

    private final class Tab extends BookmarkButton {
        private final String name;
        Tab(String name, Identifier icon, int tint) {
            super(Component.empty(), icon, tint, null, name.equals("clear") ? 12 : 16, name.equals("clear") ? 14 : 16, true, true);
            this.name = name;
        }
        void look() {
            Route r = route();
            boolean on = name.equals("march") && going() || name.equals("patrol") && r.patrol();
            setSelected(on);
            setTitle(name.equals("pace") ? Component.translatable(word("pace"), r.pace()) : Component.translatable(word(name + (on ? ".on" : ""))));
            setClipped(name.equals("next") && pieces().size() < 2);
        }
        @Override public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partial) {
            super.extractRenderState(g, mouseX, mouseY, partial);
            if (!name.equals("pace")) return;
            String pace = new String[]{"I", "II", "III", "IV", "V"}[route().pace() - 1];
            g.text(font, pace, getGuiX() + 9 - font.width(pace) / 2, getGuiY() + 8, 0xFF2E2420, false);
        }
    }
}
