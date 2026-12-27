package dev.elysium.guide.client;

import dev.elysium.guide.Guide;
import dev.elysium.guide.ElysiumGuide;
import dev.elysium.guide.Progress;
import dev.elysium.guide.Study;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * The open book: a contents spread, then one spread per ecoregion. The left page is the land; the right page lists
 * what has been recorded there, or shows one species. Nothing undiscovered is named.
 */
final class GuideScreen extends Screen {
    private static final int W = 320, H = 224, PAGE = 150;
    static final int TEXT = 134;
    static final int INK = 0xff3a2a1c, SOFT = 0xff80684a, HOVER = 0xff9a4a1c;
    private static final int PAPER = 0xffe8dbb8;
    private static final int WORKSHOP = -1;

    private record Link(int x, int y, int w, int h, Runnable go) {
        boolean has(double mx, double my) { return mx >= x && mx < x + w && my >= y - 1 && my < y + h; }
    }

    // kept between openings, so the book reopens where it was left
    private static int chapter;           // 0 = contents, WORKSHOP = the workshop
    private static String species;
    private static int scroll, listScroll;
    private static boolean photo;         // the page shows the photograph large instead of the drawing

    private final List<Link> links = new ArrayList<>();

    GuideScreen() { super(Component.translatable("item.elysium_guide.guidebook")); }

    private WorkshopSpread workshop;

    @Override
    protected void init() { workshop = new WorkshopSpread(this, font); }

    void contentsPage() { chapter = 0; species = null; }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
        super.extractRenderState(g, mx, my, delta);
        links.clear();
        int x = (width - W) / 2, y = (height - H) / 2;
        g.fill(x, y, x + W, y + H, 0xff34200f);
        g.fill(x + 2, y + 2, x + W - 2, y + H - 2, 0xff5c3a24);
        for (int px : new int[]{x + 7, x + W / 2 + 3}) {
            g.outline(px - 1, y + 6, PAGE + 2, H - 12, 0xffa08a64);
            g.fill(px, y + 7, px + PAGE, y + H - 7, PAPER);
        }
        g.fill(x + W / 2 - 1, y + 7, x + W / 2 + 1, y + H - 7, 0xff786042);

        Progress progress = ElysiumGuideClient.progress();
        if (progress == null) return;
        Guide.Chapter c = Guide.CHAPTERS.get(chapter);
        int left = x + 15, right = x + W / 2 + 11, top = y + 14;
        if (chapter == WORKSHOP) workshop.draw(g, left, right, top, mx, my);
        else if (c == null) contents(g, progress, left, right, top, mx, my);
        else spread(g, progress, c, left, right, top, mx, my);
    }

    /** Animals observed in this region that it has no page for. */
    private static List<Guide.Species> sightings(Progress p, Guide.Chapter c) {
        List<Guide.Species> out = new ArrayList<>();
        p.species().forEach((id, eco) -> {
            if (eco == c.eco() && id.contains(":") && !Guide.listed(id))
                out.add(new Guide.Species(id, ElysiumGuideClient.name(id).getString(), "", "", id, Set.of(), Set.of(), Set.of(), 0));
        });
        return out;
    }

    private static int found(Progress p, Guide.Chapter c, boolean animals) {
        return (int) c.species().stream().filter(s -> s.animal() == animals && p.species().containsKey(s.id())).count();
    }

    private static int total(Guide.Chapter c, boolean animals) {
        return (int) c.species().stream().filter(s -> s.animal() == animals).count();
    }

    private void contents(GuiGraphicsExtractor g, Progress p, int left, int right, int top, int mx, int my) {
        g.text(font, Component.translatable("item.elysium_guide.guidebook"), left, top, INK, false);
        g.fill(left, top + 11, left + TEXT, top + 12, SOFT);
        wrapped(g, Component.translatable("elysium_guide.intro"), left, top + 18, SOFT, 14);
        if (!WorkshopSpread.pages.isEmpty()) {
            link(g, Component.translatable("elysium_guide.workshop.link", WorkshopSpread.pages.size()).getString(), left, top + 168, mx, my,
                    () -> { chapter = WORKSHOP; WorkshopSpread.top(); });
        }

        List<Guide.Chapter> open = Guide.CHAPTERS.values().stream().filter(c -> p.regions().contains(c.eco())).toList();
        g.text(font, Component.translatable("elysium_guide.contents", open.size()), right, top, INK, false);
        g.fill(right, top + 11, right + TEXT, top + 12, SOFT);
        int rows = 17;
        scroll = Math.max(0, Math.min(scroll, open.size() - rows));
        for (int i = 0; i < rows && i + scroll < open.size(); i++) {
            Guide.Chapter c = open.get(i + scroll);
            int n = found(p, c, false) + found(p, c, true), of = c.species().size(), ly = top + 17 + i * 11;
            String count = n + "/" + of;
            link(g, clip(c.title(), TEXT - font.width(count) - 4), right, ly, mx, my, () -> { chapter = c.eco(); species = null; listScroll = 0; });
            g.text(font, count, right + TEXT - font.width(count), ly, SOFT, false);
        }
    }

    private void spread(GuiGraphicsExtractor g, Progress p, Guide.Chapter c, int left, int right, int top, int mx, int my) {
        link(g, "‹ " + Component.translatable("elysium_guide.back").getString(), left, top + 192, mx, my,
                () -> { chapter = 0; species = null; });
        g.text(font, clip(c.title(), TEXT), left, top, INK, false);
        g.fill(left, top + 11, left + TEXT, top + 12, SOFT);
        photo(g, p, "region_" + c.eco(), left + 3, top + 17, 128, 64);
        wrapped(g, Component.literal(c.text()), left, top + 88, INK, 11);

        Guide.Species shown = java.util.stream.Stream.concat(c.species().stream(), sightings(p, c).stream())
                .filter(s -> s.id().equals(species) && p.species().containsKey(s.id())).findFirst().orElse(null);
        if (shown != null) page(g, p, shown, right, top, mx, my);
        else index(g, p, c, right, top, mx, my);
    }

    /** A line of a chapter's list: a heading, a recorded species, or (both null) a gap. */
    private record Row(Component heading, Guide.Species species) {}

    private void index(GuiGraphicsExtractor g, Progress p, Guide.Chapter c, int x, int y, int mx, int my) {
        List<Row> rows = new ArrayList<>();
        for (boolean animals : new boolean[]{false, true}) {
            if (total(c, animals) == 0) continue;
            String key = animals ? "elysium_guide.fauna" : "elysium_guide.flora";
            rows.add(new Row(Component.translatable(key, found(p, c, animals), total(c, animals)), null));
            for (Guide.Species s : c.species())
                if (s.animal() == animals && p.species().containsKey(s.id())) rows.add(new Row(null, s));
            rows.add(new Row(null, null));
        }
        List<Guide.Species> extra = sightings(p, c);
        if (!extra.isEmpty()) {
            rows.add(new Row(Component.translatable("elysium_guide.also", extra.size()), null));
            for (Guide.Species s : extra) rows.add(new Row(null, s));
        }
        int fit = 17;                                   // the wheel moves a longer list
        listScroll = Math.max(0, Math.min(listScroll, rows.size() - fit));
        for (int i = 0; i < fit && i + listScroll < rows.size(); i++) {
            Row row = rows.get(i + listScroll);
            int ly = y + i * 11;
            if (row.heading() != null) {
                g.text(font, row.heading(), x, ly, INK, false);
                g.fill(x, ly + 9, x + TEXT, ly + 10, SOFT);
            } else if (row.species() != null) {
                String id = row.species().id();
                link(g, clip(row.species().name(), TEXT - 6), x + 6, ly, mx, my, () -> { species = id; photo = false; });
            }
        }
        if (listScroll + fit < rows.size()) g.text(font, "▼", x + TEXT - 6, y + 192, SOFT, false);
    }

    private void page(GuiGraphicsExtractor g, Progress p, Guide.Species s, int x, int y, int mx, int my) {
        link(g, "‹ " + Component.translatable("elysium_guide.list").getString(), x, y + 192, mx, my, () -> species = null);
        g.text(font, clip(s.name(), TEXT), x, y, INK, false);
        wrapped(g, Component.literal(s.latin()).withStyle(net.minecraft.ChatFormatting.ITALIC), x, y + 10, SOFT, 1);
        if (s.animal()) study(g, p, s, x, y + 21, mx, my);
        else photo(g, p, s.id(), x + 27, y + 24, 80, 80);
        wrapped(g, Component.literal(s.text()), x, y + 111, INK, 9);
    }

    /**
     * The drawing of an animal, as finished as what the player has learned of it, with the small margin drawings beside it:
     * faint where something is still to be found out. The player's photograph is kept as a small print; a click swaps them.
     */
    private void study(GuiGraphicsExtractor g, Progress p, Guide.Species s, int x, int y, int mx, int my) {
        Study study = Study.of(s);
        int have = p.parts(s.id());
        Identifier plate = Plates.get(p.id(), s, study.stage(have));
        if (photo) photo(g, p, s.id(), x + 17, y + 3, 80, 80);
        else if (plate != null) g.blit(RenderPipelines.GUI_TEXTURED, plate, x, y, 0, 0, Plates.W, Plates.H, Plates.W, Plates.H);
        int margin = x + TEXT - 18, row = y - 2;
        for (int part : new int[]{Study.WHERE, Study.WHEN, Study.DOING}) {
            if ((study.parts() & part) == 0) continue;
            for (String icon : study.icons(part)) {
                hint(g, icon, margin + 1, row, 16, (have & part) != 0 ? INK : 0x5580684a);
                // An earned one says what it stands for; a faint one keeps that to itself.
                if ((have & part) != 0 && mx >= margin && mx < margin + 18 && my >= row && my < row + 16)
                    g.setTooltipForNextFrame(font, Component.translatable("elysium_guide.hint." + icon), mx, my);
                row += 17;
            }
        }
        if (Photos.get(p.id(), s.id()) == null) { photo = false; return; }
        int py = y + Plates.H - 19;
        boolean over = mx >= margin - 1 && mx < margin + 19 && my >= py - 1 && my < py + 19;
        g.fill(margin - 1, py - 1, margin + 19, py + 19, over ? 0xffffffff : 0xfffaf4e2);
        g.outline(margin - 1, py - 1, 20, 20, 0xff96805c);
        if (!photo) g.blit(RenderPipelines.GUI_TEXTURED, Photos.get(p.id(), s.id()), margin + 1, py + 1, 0, 0, 16, 16, 16, 16);
        else if (plate != null) g.blit(RenderPipelines.GUI_TEXTURED, plate, margin + 1, py + 3, 0, 0, 16, 12, 16, 12);
        area(margin - 1, py - 1, 20, 20, () -> photo = !photo);
    }

    private static final Identifier HINTS = ElysiumGuide.id("textures/gui/hints.png");

    /** One of the small margin drawings, in any colour. */
    static void hint(GuiGraphicsExtractor g, String icon, int x, int y, int size, int colour) {
        int i = Study.ICONS.indexOf(icon);
        if (i >= 0) g.blit(RenderPipelines.GUI_TEXTURED, HINTS, x, y, i * size, 0, size, size, size * Study.ICONS.size(), size, colour);
    }

    private void photo(GuiGraphicsExtractor g, Progress p, String key, int x, int y, int w, int h) {
        g.fill(x - 3, y - 3, x + w + 3, y + h + 3, 0xfffaf4e2);
        g.outline(x - 3, y - 3, w + 6, h + 6, 0xff96805c);
        Identifier id = Photos.get(p.id(), key);
        if (id != null) {
            g.blit(RenderPipelines.GUI_TEXTURED, id, x, y, 0, 0, w, h, w, h);
        } else {
            g.fill(x, y, x + w, y + h, 0xffcfc0a0);
            g.centeredText(font, Component.translatable("elysium_guide.nophoto"), x + w / 2, y + h / 2 - 4, SOFT);
        }
    }

    /** Wrapped text. A passage too long for its space is set smaller, in whole screen pixels where it can be. */
    void wrapped(GuiGraphicsExtractor g, Component text, int x, int y, int colour, int maxLines) {
        List<FormattedCharSequence> lines = font.split(text, TEXT);
        float k = 1;
        if (lines.size() > maxLines) {
            int scale = minecraft.getWindow().getGuiScale();
            k = Math.max(0.66f, (scale - 1f) / scale);
            lines = font.split(text, (int) (TEXT / k));
        }
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(k, k);
        for (int i = 0; i < lines.size() && i * 9 * k < maxLines * 9; i++) g.text(font, lines.get(i), 0, i * 9, colour, false);
        g.pose().popMatrix();
    }

    void link(GuiGraphicsExtractor g, String label, int x, int y, int mx, int my, Runnable go) {
        Link l = new Link(x, y, font.width(label), 10, go);
        links.add(l);
        g.text(font, label, x, y, l.has(mx, my) ? HOVER : INK, false);
    }

    /** A clickable patch of the page with nothing drawn on it. */
    void area(int x, int y, int w, int h, Runnable go) { links.add(new Link(x, y, w, h, go)); }

    String clip(String s, int w) {
        return font.width(s) <= w ? s : font.plainSubstrByWidth(s, w - font.width("…")) + "…";
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean twice) {
        for (Link l : links) {
            if (l.has(event.x(), event.y())) {
                l.go().run();
                minecraft.player.playSound(SoundEvents.BOOK_PAGE_TURN, 1, 1);
                return true;
            }
        }
        return super.mouseClicked(event, twice);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (chapter == WORKSHOP) workshop.scrolled(-(int) Math.signum(dy));
        else if (chapter == 0) scroll -= (int) Math.signum(dy);
        else listScroll -= (int) Math.signum(dy) * 3;
        return true;
    }
}
