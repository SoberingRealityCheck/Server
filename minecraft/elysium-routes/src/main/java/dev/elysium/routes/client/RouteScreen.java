package dev.elysium.routes.client;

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
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

/** The atlas opened on a war table: a click puts a stop on the map, and the chosen mech walks from one to the next. */
public final class RouteScreen extends AtlasScreen {
    /** Chunks to a tile when it opens: about seven hundred blocks across the page. */
    private static final int OPENING = 2;
    private static final double NEAR = 6;

    private WarTableEntity table;
    private final double wasX = mapOffsetX, wasZ = mapOffsetY;
    private final int wasPixels = tilePixels, wasChunks = tileChunks;
    private final List<Tab> tabs = new ArrayList<>();
    private UUID chosen;
    /** What was drawn here and the table hasn't said back yet. */
    private Route drawn;
    private long drawnAt;
    /** The route as it was when a hand was laid on it, and what it was before each change. */
    private Route under;
    private final ArrayDeque<Route> past = new ArrayDeque<>();
    private int held = -1;
    private double pressX, pressY;
    private boolean pressed;

    private RouteScreen(WarTableEntity table) {
        this.table = table;
        tab("march", "minecraft:textures/item/iron_boots.png", 0x8C2F1C, t -> send(route(), !going()));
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

    /** Put away when the table is gone, or its player has left it or been carried off. */
    @Override public void tick() {
        super.tick();
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        if (mc.level.getBlockEntity(table.getBlockPos()) instanceof WarTableEntity now && WarTableEntity.place(mc.level, now.getBlockPos()).distanceToSqr(mc.player.position()) < 16 * 16) table = now;
        else onClose();
    }

    /** Ctrl+Z takes back the last change. */
    @Override public boolean keyPressed(KeyEvent event) {
        if (markerModal.getParent() != null || event.key() != GLFW.GLFW_KEY_Z || !Minecraft.getInstance().hasControlDown()) return super.keyPressed(event);
        undo();
        return true;
    }
    private void undo() {
        if (held >= 0 || past.isEmpty() || piece() == null) return;
        Route was = past.pop();
        int before = past.size();
        draw(was);
        // Taking back is no change to take back.
        if (past.size() > before) past.pop();
    }
    /** For the films, which have no keyboard. */
    public static void undoes(Object screen) { ((RouteScreen) screen).undo(); }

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
        if (drawn != null && held < 0 && (p == null || p.route().equals(drawn) || System.currentTimeMillis() - drawnAt > 2000)) drawn = null;
        return drawn != null ? drawn : p == null ? Route.NONE : p.route();
    }
    private boolean going() {
        Piece p = piece();
        return p != null && p.doing() != March.State.HALTED && p.doing() != March.State.ARRIVED && p.doing() != March.State.LOST;
    }
    private void send(Route route, boolean go) {
        Piece p = piece();
        if (p == null) return;
        Route over = under != null ? under : route();
        under = null;
        if (!over.equals(route)) past.push(over);
        drawn = route;
        drawnAt = System.currentTimeMillis();
        ClientPlayNetworking.send(new OrderPayload(table.getBlockPos(), p.id(), over.mark(), route, go && !route.stops().isEmpty()));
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
        past.clear();
        playerBookmark.setSelected(false);
        setMapPosition(p.x(), p.z());
    }

    static Component title(Piece p) {
        return !p.name().isBlank() ? Component.literal(p.name()) : p.legs() == 0 ? Component.translatable("gui.elysium_routes.far_mech") : Component.translatable("gui.elysium_routes.mech", p.legs());
    }

    /** Always in kilometres, a block being a metre, with as many figures as the atlas's ruler gives them. */
    static Component km(double blocks) {
        double km = blocks / 1000;
        return Component.translatable("gui.elysium_map.kilometres", (km < 9.995 ? "%.2f" : km < 99.95 ? "%.1f" : "%,.0f").formatted(km));
    }

    // ---- drawing

    private double mapX(double x) { return worldXToScreenX(x + 0.5); }
    private double mapY(double z) { return worldZToScreenY(z + 0.5); }

    void draw(AtlasOverlay.RenderContext c) {
        GuiGraphicsExtractor g = c.graphics();
        g.pose().pushMatrix();
        g.pose().translate(-getGuiX(), -getGuiY());
        Piece mine = piece();
        for (Piece p : pieces()) if (p != mine) route(g, p, p.route(), 0.4f);
        if (mine != null) route(g, mine, route(), 1);
        for (Piece p : pieces()) {
            double a = Math.toRadians(p.turned()), x = mapX(p.x()), y = mapY(p.z());
            Charcoal.stroke(g, x, y, x - Math.sin(a) * 11, y + Math.cos(a) * 11, 1.6, Charcoal.GRAPHITE, 1, 3);
            g.pose().pushMatrix();
            g.pose().translate((float) x, (float) y);
            float size = p == mine ? 0.75f : 0.55f;
            g.pose().scale(size, size);
            g.item(new ItemStack(ElysiumWalkers.CONNECTOR), -8, -8);
            g.pose().popMatrix();
        }
        g.pose().popMatrix();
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
        Charcoal.stroke(g, x, y, mapX(to.x()), mapY(to.z()), 2.4, Charcoal.RED, strength, seed * 31L + 7);
    }

    /** A dab to pass by, and a cross to stop at. */
    private static void mark(GuiGraphicsExtractor g, double x, double y, boolean last, float strength, boolean hot, Route.Stop s) {
        double r = (last ? 4 : 2.2) + (hot ? 1 : 0), lean = ((s.x() * 31 + s.z()) & 7) / 7.0 - 0.5;
        Charcoal.stroke(g, x - r, y - r + lean, x + r, y + r - lean, last ? 2.6 : 3.6, Charcoal.RED, strength, s.x());
        Charcoal.stroke(g, x + r + lean, y - r, x - r - lean, y + r, last ? 2.6 : 3.6, Charcoal.RED, strength, s.z());
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partial) {
        Piece p = piece();
        for (Tab t : tabs) t.look();
        super.extractRenderState(g, mouseX, mouseY, partial);
        Component say;
        if (p == null) say = Component.translatable("gui.elysium_routes.nobody");
        else if (route().stops().isEmpty()) say = Component.translatable("gui.elysium_routes.draw", title(p));
        else {
            Route r = route();
            int next = Math.min(p.next(), r.stops().size() - 1);
            double left = Math.hypot(r.stops().get(next).x() - p.x(), r.stops().get(next).z() - p.z());
            for (int n = next + 1; n < r.stops().size(); n++) left += Math.hypot(r.stops().get(n).x() - r.stops().get(n - 1).x(), r.stops().get(n).z() - r.stops().get(n - 1).z());
            say = Component.translatable("gui.elysium_routes.state." + p.doing().name().toLowerCase(java.util.Locale.ROOT), title(p), next + 1, r.stops().size(), km(left));
        }
        if (p != null && held < 0 && isMouseOverMap && over(mouseX, mouseY) >= 0) say = Component.translatable("gui.elysium_routes.stop");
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

    private static boolean near(double x, double y, double ax, double ay, double bx, double by) {
        bx -= ax;
        by -= ay;
        double all = bx * bx + by * by, t = all < 1 ? 0 : Math.clamp(((x - ax) * bx + (y - ay) * by) / all, 0, 1);
        return Math.hypot(ax + t * bx - x, ay + t * by - y) < NEAR * 0.7;
    }

    /** Where in the route a click belongs: between two stops if it falls on the line between them, and otherwise at the end. */
    private int place(double mouseX, double mouseY) {
        List<Route.Stop> stops = route().stops();
        for (int n = 1; n < stops.size(); n++) if (near(mouseX, mouseY, mapX(stops.get(n - 1).x()), mapY(stops.get(n - 1).z()), mapX(stops.get(n).x()), mapY(stops.get(n).z()))) return n;
        // Or on the way it is walking now: then it comes before the stop it is making for.
        Piece p = piece();
        if (p != null && !stops.isEmpty() && p.doing() != March.State.ARRIVED) {
            int next = Math.min(p.next(), stops.size() - 1);
            if (near(mouseX, mouseY, mapX(p.x()), mapY(p.z()), mapX(stops.get(next).x()), mapY(stops.get(next).z()))) return next;
        }
        return stops.size();
    }

    private Route.Stop stop(double mouseX, double mouseY) { return new Route.Stop(screenXToWorldX(mouseX), screenYToWorldZ(mouseY)); }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        updateMouse(event.x(), event.y());
        boolean free = isMouseOverMap && markerModal.getParent() == null && state.is(NORMAL) && piece() != null && !Minecraft.getInstance().hasShiftDown();
        int on = free ? over(event.x(), event.y()) : -1;
        if (on >= 0 && event.button() == 1) { draw(route().drop(on)); return true; }
        if (on >= 0 && event.button() == 0) { held = on; under = route(); return true; }
        boolean done = super.mouseClicked(event, doubled);
        pressed = free && event.button() == 0 && isDragging;
        pressX = event.x();
        pressY = event.y();
        return done;
    }

    @Override public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (held >= 0) {
            updateMouse(event.x(), event.y());
            if (isMouseOverMap && held < route().stops().size()) { drawn = route().move(held, stop(event.x(), event.y())); drawnAt = System.currentTimeMillis(); }
            return true;
        }
        if (Math.hypot(event.x() - pressX, event.y() - pressY) > 3) pressed = false;
        return super.mouseDragged(event, dx, dy);
    }

    @Override public boolean mouseReleased(MouseButtonEvent event) {
        if (held >= 0) {
            held = -1;
            if (drawn != null) draw(drawn); else under = null;
            return true;
        }
        boolean add = pressed && event.button() == 0;
        pressed = false;
        boolean done = super.mouseReleased(event);
        if (!add) return done;
        // Somebody's own mech under the cursor is chosen and not walked over.
        for (Piece p : pieces()) if (!p.id().equals(chosen) && Math.hypot(mapX(p.x()) - event.x(), mapY(p.z()) - event.y()) < NEAR) { choose(p); return true; }
        if (route().stops().size() < Route.MOST) draw(route().add(place(event.x(), event.y()), stop(event.x(), event.y())));
        return true;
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
            setTitle(name.equals("pace") ? Component.translatable("gui.elysium_routes.pace", r.pace()) : Component.translatable("gui.elysium_routes." + name + (on ? ".on" : "")));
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
