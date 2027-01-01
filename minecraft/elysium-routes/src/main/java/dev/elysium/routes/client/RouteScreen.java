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
import folk.sisby.antique_atlas.WorldAtlasData;
import folk.sisby.antique_atlas.MarkerTexture;
import folk.sisby.surveyor.landmark.Landmark;
import folk.sisby.surveyor.landmark.component.LandmarkComponentTypes;
import net.minecraft.core.BlockPos;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;

/**
 * The atlas opened on a war table: a click puts a stop on the map, and the chosen mech walks from one to the next. On a sky table it is an airship, the
 * routes are light, and a strip along the foot of the page shows the land and the stops from the side, where their heights are set.
 */
public final class RouteScreen extends AtlasScreen {
    /** Chunks to a tile when it opens: about seven hundred blocks across the page. */
    private static final int OPENING = 2;
    private static final double NEAR = 6;

    private WarTableEntity table;
    private final boolean sky;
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
    /** The hologram on the page, on a sky table. */
    private final ReliefView view;

    private RouteScreen(WarTableEntity table) {
        this.table = table;
        sky = table.sky();
        view = sky ? new ReliefView(WorldAtlasData.getOrCreate(table.getLevel().dimension()).surface()) : null;
        tab("march", sky ? "minecraft:textures/item/wind_charge.png" : "minecraft:textures/item/iron_boots.png", sky ? 0x4E7F7C : 0x8C2F1C, t -> send(route(), !going()));
        tab("patrol", "minecraft:textures/item/lead.png", 0xB08A4A, t -> send(new Route(route().stops(), !route().patrol(), route().pace(), route().land()), going()));
        tab("pace", null, 0x7C8C5A, t -> send(new Route(route().stops(), route().patrol(), route().pace() % 5 + 1, route().land()), going()));
        tab("clear", "antique_atlas:textures/gui/eraser.png", 0xB9AE96, t -> send(route().with(List.of()), false));
        if (sky) {
            tab("land", "minecraft:textures/item/feather.png", 0x8C9A6A, t -> send(new Route(route().stops(), route().patrol(), route().pace(), !route().land()), going()));
            tab("view", "minecraft:textures/item/prismarine_crystals.png", 0x4E7F7C, t -> relief(!ReliefView.on));
        }
        tab("next", "minecraft:textures/item/spyglass.png", 0x5E7C8C, t -> next());
    }

    static void open(WarTableEntity table) {
        Lights.forget();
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
        if (back) ReliefView.on = true;
        if (sky) ReliefView.save();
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
        // Marks of the atlas are made on the flat map.
        boolean marking = !state.is(NORMAL) && !state.is(HIDING_MARKERS) || markerModal.getParent() != null;
        if (relief() && marking) { let(); ReliefView.on = false; back = true; } else if (back && !marking) { ReliefView.on = true; back = false; }
    }

    /** Ctrl+Z takes back the last change. */
    @Override public boolean keyPressed(KeyEvent event) {
        if (markerModal.getParent() != null || event.key() != GLFW.GLFW_KEY_Z || !Minecraft.getInstance().hasControlDown()) return super.keyPressed(event);
        undo();
        return true;
    }
    private void undo() {
        if (holding() || past.isEmpty() || piece() == null) return;
        Route was = past.pop();
        int before = past.size();
        draw(was);
        // Taking back is no change to take back.
        if (past.size() > before) past.pop();
    }
    /** For the films, which have no keyboard. */
    public static void undoes(Object screen) { ((RouteScreen) screen).undo(); }

    // ---- the hologram

    /** The page can be turned to another dimension's map. There is no route on that, and none can be drawn. */
    private boolean here() { return dim() == table.getLevel().dimension(); }
    private boolean relief() { return sky && ReliefView.on && here(); }
    /** It was Relief before a marker was asked for, and will be again. */
    private boolean back;
    private void relief(boolean on) {
        back = false;
        ReliefView.on = on;
        let();
        ReliefView.save();
    }
    /** Whatever is in the hand is let go of, as it was. */
    private void let() {
        if (under != null) { under = null; drawn = null; }
        held = side.held = -1;
        pressed = false;
        if (sky) view.grip = ReliefView.Grip.NONE;
    }
    private double[] seen(int x, int high, int z) { return relief() ? new double[]{view.x(x + 0.5, z + 0.5), view.y(x + 0.5, high, z + 0.5)} : new double[]{mapX(x), mapY(z)}; }
    private double[] seen(Route.Stop s) { return seen(s.x(), sky ? high(s) : 0, s.z()); }
    private double[] foot(Route.Stop s) { return new double[]{view.x(s.x() + 0.5, s.z() + 0.5), view.y(s.x() + 0.5, view.ground(s.x() + 0.5, s.z() + 0.5), s.z() + 0.5)}; }
    /** For the films: where on the screen a place in the world is, in whichever view is on. */
    public static double[] seen(Object screen, int x, int high, int z) { return ((RouteScreen) screen).seen(x, high, z); }
    public static double[] foot(Object screen, Route.Stop s) { return ((RouteScreen) screen).foot(s); }
    public static boolean relief(Object screen) { return ((RouteScreen) screen).relief(); }

    boolean sky() { return sky; }
    private boolean framed;
    private int seeX, seeY;
    /** Called while the atlas draws itself, when the page is done and before the buttons. */
    public void frame(GuiGraphicsExtractor g) {
        framed = true;
        if (relief()) drawRelief(g, seeX, seeY);
        Frames.around(g, sky, getGuiX(), getGuiY(), bookWidth, bookHeight, going());
    }

    /** The bare paper, under the map. */
    public void sheet(GuiGraphicsExtractor g) { g.fill(getGuiX() + 4, getGuiY() + 4, getGuiX() + bookWidth - 4, getGuiY() + bookHeight - 4, Frames.PAPER); }
    /** A map that lies on a table was carried there folded in three. Glass has no folds. */
    public void folds(GuiGraphicsExtractor g) {
        if (sky) return;
        int y0 = getGuiY() + 4, y1 = getGuiY() + bookHeight - 4;
        for (int k = 1; k < 3; k++) {
            int x = getGuiX() + bookWidth * k / 3;
            g.fill(x, y0, x + 1, y1, 0x1A3A2010);
            g.fill(x + 1, y0, x + 2, y1, 0x24FFF6DC);
        }
    }

    private void drawRelief(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        int x0 = getGuiX() + AtlasRenderer.MAP_BORDER_WIDTH, y0 = getGuiY() + AtlasRenderer.MAP_BORDER_HEIGHT, x1 = x0 + mapWidth, y1 = y0 + mapHeight;
        Piece mine = piece();
        Route r = route();
        view.frame(x0, y0, x1, y1, -mapOffsetX / getPixelsPerBlock(), -mapOffsetY / getPixelsPerBlock(), getPixelsPerBlock(), pieces(), r);
        Glow.cut(g, x0, y0, x1, y1);
        view.draw(g);
        pins(g, mouseX, mouseY);
        int over = holding() ? held : reliefOver(mouseX, mouseY);
        Glow.begin();
        for (Piece p : pieces()) if (p != mine) { threads(g, p, p.route(), 0.35f, -1); view.dart(g, p, 0.55f); }
        if (mine != null) { threads(g, mine, r, 1, over); view.dart(g, mine, 1); }
        Glow.end(g);
        if (mine != null) heights(g, r, over);
        Glow.whole(g);
    }

    /** The name somebody has given a craft, when the mouse is on it. */
    private void named(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        for (Piece p : pieces()) if (!p.name().isBlank()) { double[] at = seen(p.x(), p.y(), p.z()); if (Math.hypot(at[0] - mouseX, at[1] - mouseY) < NEAR) { g.setTooltipForNextFrame(font, Component.literal(p.name()), mouseX, mouseY); return; } }
    }

    /** The atlas's own markers, those its reader sees there too, stuck into the land like pins. */
    private void pins(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        if (state.is(HIDING_MARKERS) || worldAtlasData() == null) return;
        record Pin(Landmark mark, MarkerTexture texture, double x, double y) { }
        List<Pin> all = new ArrayList<>();
        for (var e : worldAtlasData().getAllMarkers(tileChunks()).entrySet()) {
            BlockPos at = e.getKey().get(LandmarkComponentTypes.POS);
            if (at == null || view.out(at.getX() + 0.5, at.getZ() + 0.5) > 0.97) continue;
            all.add(new Pin(e.getKey(), e.getValue(), view.x(at.getX() + 0.5, at.getZ() + 0.5), view.y(at.getX() + 0.5, view.ground(at.getX() + 0.5, at.getZ() + 0.5), at.getZ() + 0.5)));
        }
        // From the back to the front.
        all.sort(java.util.Comparator.comparingDouble(Pin::y));
        double tall = view.pin();
        Pin hot = null;
        for (Pin p : all) if (Math.hypot(p.x - mouseX, p.y - tall - mouseY) < 7) hot = p;
        Glow.begin();
        for (Pin p : all) view.pin(g, p.x, p.y, tall, p.texture, p.mark.get(LandmarkComponentTypes.COLOR), p == hot);
        Glow.end(g);
        for (Pin p : all) view.head(g, p.x, p.y, tall, p.texture, p.mark.get(LandmarkComponentTypes.COLOR), p == hot, p == hot || all.size() < 40 ? 3 : all.size() < 100 ? 1 : 0);
        Component name = hot == null || holding() || reliefOver(mouseX, mouseY) >= 0 ? null : hot.mark.get(LandmarkComponentTypes.NAME);
        if (name != null && !name.getString().isEmpty()) g.setTooltipForNextFrame(font, name, mouseX, mouseY);
    }

    private void threads(GuiGraphicsExtractor g, Piece p, Route r, float strength, int hot) {
        List<Route.Stop> stops = r.stops();
        if (stops.isEmpty()) return;
        int next = Math.min(p.next(), stops.size() - 1);
        double[] at = seen(p.x(), p.y(), p.z()), to = seen(stops.get(next));
        if (!p.done()) Glow.dashes(g, at[0], at[1], to[0], to[1], 1.2, Glow.LIGHT, strength);
        for (int n = 0; n < stops.size(); n++) {
            Route.Stop s = stops.get(n), from = n > 0 ? stops.get(n - 1) : r.patrol() && stops.size() > 2 ? stops.getLast() : null;
            double[] here = seen(s), foot = foot(s);
            if (from != null) { double[] f = seen(from); Glow.dashes(g, f[0], f[1], here[0], here[1], 1.2, Glow.LIGHT, n > next && !p.done() || r.patrol() ? strength : 0.4f * strength); }
            float now = n >= next && !p.done() || r.patrol() ? strength : 0.4f * strength;
            Glow.line(g, here[0], here[1], foot[0], foot[1], 0.5, Glow.LIGHT, 0.55f * now);
            view.ring(g, foot[0], foot[1], n == hot && onFoot ? 5 : 3.5, n == hot && onFoot ? 1 : 0.7f * now);
            Glow.mark(g, here[0], here[1], n == hot && !onFoot ? 5 : 3.4, n == stops.size() - 1 && !r.patrol(), now);
        }
    }

    private void heights(GuiGraphicsExtractor g, Route r, int hot) {
        List<Route.Stop> stops = r.stops();
        // The one in the hand first; then those there is room for.
        List<double[]> taken = new ArrayList<>();
        for (int k = -1; k < stops.size(); k++) {
            int n = k < 0 ? hot : k;
            if (n < 0 || n >= stops.size() || k == hot && k >= 0) continue;
            Route.Stop s = stops.get(n);
            double[] here = seen(s);
            String say = "Y " + high(s);
            if (n == hot) { float land = land(s.x(), s.z()); if (!Float.isNaN(land)) say += "  +" + Math.max(0, high(s) - Math.round(land)); }
            double size = n == hot ? 1 : 0.75, x = here[0] + 7, y = here[1] - 3, wide = font.width(say) * size, tall = 9 * size;
            if (x + wide > getGuiX() + bookWidth - AtlasRenderer.MAP_BORDER_WIDTH) x = here[0] - 7 - wide;
            boolean free = true;
            for (double[] t : taken) free &= x > t[0] + t[2] || x + wide < t[0] || y > t[1] + t[3] || y + tall < t[1];
            if (!free) continue;
            taken.add(new double[]{x, y, wide, tall});
            g.pose().pushMatrix();
            g.pose().translate((float) x, (float) y);
            g.pose().scale((float) size, (float) size);
            g.fill(-1, -1, font.width(say) + 1, 9, 0xB0000000 | Glow.DARK);
            g.text(font, say, 0, 0, 0xFF000000 | Glow.LIGHT, false);
            g.pose().popMatrix();
        }
    }

    /** Whether the last stop found under the mouse was found by its foot on the land, and not by its mark in the air. */
    private boolean onFoot;
    private int reliefOver(double mouseX, double mouseY) {
        int best = -1;
        double least = NEAR;
        List<Route.Stop> stops = route().stops();
        for (int n = 0; n < stops.size(); n++) {
            double[] a = seen(stops.get(n)), b = foot(stops.get(n));
            double up = Math.hypot(a[0] - mouseX, a[1] - mouseY), down = Math.hypot(b[0] - mouseX, b[1] - mouseY);
            if (Math.min(up, down) < least) { least = Math.min(up, down); best = n; onFoot = down < up; }
        }
        return best;
    }

    private boolean pressRelief(MouseButtonEvent event, boolean doubled) {
        boolean shift = Minecraft.getInstance().hasShiftDown();
        int on = piece() == null || shift ? -1 : reliefOver(event.x(), event.y());
        pressX = event.x();
        pressY = event.y();
        if (on >= 0 && event.button() == 1) { draw(route().drop(on)); return true; }
        if (on >= 0 && event.button() == 0) {
            held = on;
            under = route();
            from = high(route().stops().get(on));
            view.grip = onFoot ? ReliefView.Grip.MOVE : ReliefView.Grip.LIFT;
            return true;
        }
        if (!shift) {
            // Whatever lies over the page comes first.
            if (!super.mouseClicked(event, doubled) || !isDragging) return true;
            isDragging = false;
        }
        view.grip = event.button() == 0 && !shift ? ReliefView.Grip.TURN : ReliefView.Grip.SHIFT;
        pressed = view.grip == ReliefView.Grip.TURN;
        return true;
    }
    private int from;

    private void dragRelief(MouseButtonEvent event, double dx, double dy) {
        switch (view.grip) {
            case TURN -> { if (!pressed) view.turn(dx, dy); }
            case SHIFT -> { double[] by = view.across(dx, dy); mapOffsetX += by[0]; mapOffsetY += by[1]; clearTargetBookmarks(null); }
            case LIFT -> { if (!pressed && held < route().stops().size()) lift(held, from + (int) Math.round(view.lifted(event.y() - pressY))); }
            case MOVE -> {
                double[] to = view.pick(event.x(), event.y());
                if (to == null || held >= route().stops().size()) return;
                drawn = route().move(held, new Route.Stop((int) Math.floor(to[0]), (int) Math.floor(to[1]), route().stops().get(held).height()));
                drawnAt = System.currentTimeMillis();
            }
            case NONE -> { }
        }
    }

    private void clickRelief(double mouseX, double mouseY) {
        for (Piece p : pieces()) if (!p.id().equals(chosen)) { double[] at = seen(p.x(), p.y(), p.z()); if (Math.hypot(at[0] - mouseX, at[1] - mouseY) < NEAR) { choose(p); return; } }
        List<Route.Stop> stops = route().stops();
        if (piece() == null || stops.size() >= Route.MOST) return;
        int at = place(mouseX, mouseY);
        if (at < stops.size()) {
            // On a line in the air: a stop there, where the line is, and not on the land behind it.
            Piece p = piece();
            boolean first = at == 0 || at == Math.min(p.next(), stops.size() - 1) && !between(mouseX, mouseY, at);
            Route.Stop b = stops.get(at), a = first ? new Route.Stop(p.x(), p.z(), p.y()) : stops.get(at - 1);
            double[] s = seen(a), e = seen(b);
            double ex = e[0] - s[0], ey = e[1] - s[1], t = Math.clamp(((mouseX - s[0]) * ex + (mouseY - s[1]) * ey) / Math.max(1, ex * ex + ey * ey), 0, 1);
            draw(route().add(at, new Route.Stop((int) Math.round(a.x() + (b.x() - a.x()) * t), (int) Math.round(a.z() + (b.z() - a.z()) * t), (int) Math.round(high(a) + (high(b) - high(a)) * t))));
            return;
        }
        double[] to = view.pick(mouseX, mouseY);
        if (to != null) draw(route().add(at, stop((int) Math.floor(to[0]), (int) Math.floor(to[1]), at)));
    }

    /** The arrow keys go where they point on the page, however it is turned. */
    @Override public void navigateMap(int dx, int dy) {
        if (!relief()) { super.navigateMap(dx, dy); return; }
        double[] by = view.across(dx, dy);
        super.navigateMap((int) Math.round(by[0]), (int) Math.round(by[1]));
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
        if (drawn != null && !holding() && (p == null || p.route().equals(drawn) || System.currentTimeMillis() - drawnAt > 2000)) drawn = null;
        return drawn != null ? drawn : p == null ? Route.NONE : p.route();
    }
    private boolean holding() { return held >= 0 || side.held >= 0; }
    private boolean going() {
        Piece p = piece();
        return p != null && p.doing() != March.State.HALTED && !p.done() && p.doing() != March.State.LOST;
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

    /** Always in kilometres, a block being a metre, with as many figures as the atlas's ruler gives them. */
    static Component km(double blocks) {
        double km = blocks / 1000;
        return Component.translatable("gui.elysium_map.kilometres", (km < 9.995 ? "%.2f" : km < 99.95 ? "%.1f" : "%,.0f").formatted(km));
    }

    // ---- drawing

    private double mapX(double x) { return worldXToScreenX(x + 0.5); }
    private double mapY(double z) { return worldZToScreenY(z + 0.5); }

    void draw(AtlasOverlay.RenderContext c) {
        if (relief()) return;
        GuiGraphicsExtractor g = c.graphics();
        g.pose().pushMatrix();
        g.pose().translate(-getGuiX(), -getGuiY());
        Piece mine = piece();
        // Light needs the dark: behind the glass the map is its own negative, pale lines on slate.
        if (sky) {
            g.fill(RenderPipelines.GUI_INVERT, getGuiX(), getGuiY(), getGuiX() + bookWidth, getGuiY() + bookHeight, -1);
            g.fill(getGuiX(), getGuiY(), getGuiX() + bookWidth, getGuiY() + bookHeight, 0x641C4A44);
        }
        if (!here()) { g.pose().popMatrix(); return; }
        int left = getGuiX() + AtlasRenderer.MAP_BORDER_WIDTH, top = getGuiY() + AtlasRenderer.MAP_BORDER_HEIGHT;
        if (sky) Glow.cut(g, left, top, left + mapWidth, top + mapHeight);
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
        if (sky) Glow.whole(g);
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
        boolean done = p.done();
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
        boolean flat = !relief(), over = isMouseOverMap;
        // The flat map is under it, and nothing on it may answer.
        framed = false;
        seeX = over ? mouseX : -100;
        seeY = over ? mouseY : -100;
        if (!flat && over) isMouseOverMap = false;
        super.extractRenderState(g, flat || !over ? mouseX : -100, flat || !over ? mouseY : -100, partial);
        isMouseOverMap = over;
        if (!framed) frame(g);
        if (markerModal.getParent() == null) signs(g, p, over);
    }

    /** What a line of writing would say: signs by the craft, how far it has to go, and, before there is a route, the stroke that a click would draw. */
    private void signs(GuiGraphicsExtractor g, Piece p, boolean over) {
        int x0 = getGuiX() + AtlasRenderer.MAP_BORDER_WIDTH, y0 = getGuiY() + AtlasRenderer.MAP_BORDER_HEIGHT, x1 = x0 + mapWidth, y1 = y0 + mapHeight, mid = (x0 + x1) / 2, half = (y0 + y1) / 2, mx = (int) getMouseX(), my = (int) getMouseY();
        if (!here()) { ghost(g, new ItemStack(Items.COMPASS), mid, half); return; }
        if (over && !holding()) named(g, mx, my);
        if (p == null) { ghost(g, new ItemStack(sky ? Items.LEVER : ElysiumWalkers.CONNECTOR), mid, half); return; }
        List<Route.Stop> stops = route().stops();
        double[] at = seen(p.x(), p.y(), p.z());
        if (stops.isEmpty()) {
            if (!over || !state.is(NORMAL) || Math.hypot(at[0] - mx, at[1] - my) < NEAR) return;
            Glow.cut(g, x0, y0, x1, y1);
            if (sky) { Glow.dashes(g, at[0], at[1], mx, my, 1.2, Glow.LIGHT, 0.65f); Glow.mark(g, mx, my, 4, true, 0.65f); }
            else {
                Charcoal.stroke(g, at[0], at[1], mx, my, 2.4, Charcoal.RED, 0.65f, 7);
                Charcoal.stroke(g, mx - 4, my - 4, mx + 4, my + 4, 2.6, Charcoal.RED, 0.65f, 1);
                Charcoal.stroke(g, mx + 4, my - 4, mx - 4, my + 4, 2.6, Charcoal.RED, 0.65f, 2);
            }
            Glow.whole(g);
            return;
        }
        if (sky && !relief()) y1 = side.foot() - Side.TALL - 2;
        int next = Math.min(p.next(), stops.size() - 1);
        Route.Stop to = stops.get(next), last = stops.getLast();
        if (sky && route().land() && !route().patrol()) {
            double[] end = seen(last);
            if (end[0] > x0 + 8 && end[0] < x1 && end[1] > y0 + 12 && end[1] < y1) Signs.landing(g, (int) end[0], (int) end[1] - 7);
        }
        // Off the page, they stand at its edge on that side.
        int x = (int) Math.clamp(at[0], x0 + 20, x1 - 20), y = (int) Math.clamp(at[1], y0 + 24, y1 - 22);
        if (p.doing() == March.State.BLOCKED && Math.hypot(at[0] - x, at[1] - y) < 1) {
            // A bar across the way it can't go.
            double[] goal = seen(to);
            double dx = goal[0] - at[0], dy = goal[1] - at[1], l = Math.max(1, Math.hypot(dx, dy)), bx = at[0] + dx / l * 13, by = at[1] + dy / l * 13;
            dx *= 6 / l;
            dy *= 6 / l;
            if (sky) Glow.line(g, bx - dy, by + dx, bx + dy, by - dx, 2, Glow.LIGHT, 1); else Charcoal.stroke(g, bx - dy, by + dx, bx + dy, by - dx, 3.4, Charcoal.RED, 1, 5);
        }
        Signs.of(g, p.doing(), sky, x, y - 11);
        if (p.done()) return;
        double left = Math.hypot(to.x() - p.x(), to.z() - p.z());
        for (int n = next + 1; n < stops.size(); n++) left += Math.hypot(stops.get(n).x() - stops.get(n - 1).x(), stops.get(n).z() - stops.get(n - 1).z());
        Component far = km(left);
        int wide = font.width(far);
        g.pose().pushMatrix();
        g.pose().translate(x, y + 11);
        g.pose().scale(0.75f, 0.75f);
        g.fill(-wide / 2 - 2, -1, wide - wide / 2 + 1, 9, sky ? 0xB0000000 | Glow.DARK : 0xB0EBD4A4);
        g.text(font, far, -wide / 2, 0, 0xFF000000 | (sky ? Glow.LIGHT : Charcoal.RED), false);
        g.pose().popMatrix();
    }
    /** What is missing here. */
    private void ghost(GuiGraphicsExtractor g, ItemStack what, int x, int y) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.item(what, -8, -8);
        g.pose().popMatrix();
        Signs.of(g, March.State.LOST, sky, x, y - 11);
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

    private boolean between(double mouseX, double mouseY, int n) {
        if (n == 0) return false;
        double[] a = seen(route().stops().get(n - 1)), b = seen(route().stops().get(n));
        return near(mouseX, mouseY, a[0], a[1], b[0], b[1]);
    }

    /** Where in the route a click belongs: between two stops if it falls on the line between them, and otherwise at the end. */
    private int place(double mouseX, double mouseY) {
        List<Route.Stop> stops = route().stops();
        for (int n = 1; n < stops.size(); n++) if (between(mouseX, mouseY, n)) return n;
        // Or on the way it is walking now: then it comes before the stop it is making for.
        Piece p = piece();
        if (p != null && !stops.isEmpty() && !p.done()) {
            int next = Math.min(p.next(), stops.size() - 1);
            double[] a = seen(p.x(), p.y(), p.z()), b = seen(stops.get(next));
            if (near(mouseX, mouseY, a[0], a[1], b[0], b[1])) return next;
        }
        return stops.size();
    }

    private Route.Stop stop(int x, int z, int place) {
        if (!sky) return new Route.Stop(x, z);
        List<Route.Stop> stops = route().stops();
        // As high as the stop before it, and clear of the land.
        float land = land(x, z);
        int high = place > 0 && stops.get(place - 1).height() != Route.Stop.GROUND ? stops.get(place - 1).height() : Math.max(piece().y(), Float.isNaN(land) ? piece().y() + 40 : Math.round(land) + 40);
        return new Route.Stop(x, z, Float.isNaN(land) ? high : Math.max(high, Math.round(land) + 12));
    }
    private Route.Stop moved(Route.Stop was, double mouseX, double mouseY) { return new Route.Stop(screenXToWorldX(mouseX), screenYToWorldZ(mouseY), was.height()); }
    private float land(int x, int z) { return WorldAtlasData.getOrCreate(table.getLevel().dimension()).surface().heightAt(x, z); }
    private void lift(int n, int high) { if (under == null) under = route(); Route.Stop s = route().stops().get(n); drawn = route().move(n, new Route.Stop(s.x(), s.z(), Math.clamp(high, -2000, 9000))); drawnAt = System.currentTimeMillis(); }
    private int high(Route.Stop s) { float land = land(s.x(), s.z()); return s.height() != Route.Stop.GROUND ? s.height() : Float.isNaN(land) ? piece().y() : Math.round(land) + 24; }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        updateMouse(event.x(), event.y());
        if (relief() && isMouseOverMap && markerModal.getParent() == null && event.button() <= 2) return pressRelief(event, doubled);
        boolean free = here() && isMouseOverMap && markerModal.getParent() == null && state.is(NORMAL) && piece() != null && !Minecraft.getInstance().hasShiftDown();
        if (sky && free && event.button() == 0 && side.press(event.x(), event.y())) return true;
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
        if (Math.hypot(event.x() - pressX, event.y() - pressY) > 3) pressed = false;
        if (sky && view.grip != ReliefView.Grip.NONE) { dragRelief(event, dx, dy); return true; }
        if (side.held >= 0) { side.drag(event.y()); return true; }
        if (held >= 0) {
            updateMouse(event.x(), event.y());
            if (isMouseOverMap && held < route().stops().size()) { drawn = route().move(held, moved(route().stops().get(held), event.x(), event.y())); drawnAt = System.currentTimeMillis(); }
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override public boolean mouseReleased(MouseButtonEvent event) {
        if (holding()) {
            held = side.held = -1;
            if (sky) view.grip = ReliefView.Grip.NONE;
            if (under != null && drawn != null && !drawn.equals(under)) draw(drawn); else under = null;
            return true;
        }
        if (sky && view.grip != ReliefView.Grip.NONE) {
            view.grip = ReliefView.Grip.NONE;
            if (pressed) clickRelief(event.x(), event.y());
            pressed = false;
            return true;
        }
        boolean add = pressed && event.button() == 0;
        pressed = false;
        boolean done = super.mouseReleased(event);
        if (!add) return done;
        // Somebody's own mech under the cursor is chosen and not walked over.
        for (Piece p : pieces()) if (!p.id().equals(chosen) && Math.hypot(mapX(p.x()) - event.x(), mapY(p.z()) - event.y()) < NEAR) { choose(p); return true; }
        if (route().stops().size() < Route.MOST) { int at = place(event.x(), event.y()); draw(route().add(at, stop(screenXToWorldX(event.x()), screenYToWorldZ(event.y()), at))); }
        return true;
    }

    /** The wheel over a stop lifts and lowers it: five blocks a notch, one with Ctrl held. */
    @Override public boolean mouseScrolled(double mouseX, double mouseY, double dx, double dy) {
        if (relief() && dy != 0 && markerModal.getParent() == null && !holding()) {
            updateMouse(mouseX, mouseY);
            int on = piece() == null || !isMouseOverMap ? -1 : reliefOver(mouseX, mouseY);
            if (on >= 0) { lift(on, high(route().stops().get(on)) + (int) Math.signum(dy) * (Minecraft.getInstance().hasControlDown() ? 1 : 5)); send(drawn, going()); return true; }
            if (isMouseOverMap) return super.mouseScrolled(getGuiX() + bookWidth / 2.0, getGuiY() + bookHeight / 2.0, dx, dy);
            return super.mouseScrolled(mouseX, mouseY, dx, dy);
        }
        if (sky && here() && dy != 0 && piece() != null && !holding()) {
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
        private int foot() { return getGuiY() + bookHeight - AtlasRenderer.MAP_BORDER_HEIGHT - 8; }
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
                if (!Float.isNaN(under)) say += "  +" + Math.max(0, high(stops.get(n)) - Math.round(under));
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

    /** The middle of what the tabs leave free, for the name of the place. */
    public int headX() { return getGuiX() + (24 + tabs.size() * (BookmarkButton.HEIGHT + 2) + bookWidth - 8) / 2; }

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
            boolean on = name.equals("march") && going() || name.equals("patrol") && r.patrol() || name.equals("land") && r.land() || name.equals("view") && relief();
            setSelected(on);
            setClipped(name.equals("next") && pieces().size() < 2);
        }
        @Override public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partial) {
            super.extractRenderState(g, mouseX, mouseY, partial);
            if (!name.equals("pace")) return;
            String pace = new String[]{"I", "II", "III", "IV", "V"}[route().pace() - 1];
            g.text(font, pace, getGuiX() + 9 - font.width(pace) / 2, getGuiY() + 8, sky ? 0xFF000000 | Glow.LIGHT : 0xFF2E2420, false);
        }
    }
}
