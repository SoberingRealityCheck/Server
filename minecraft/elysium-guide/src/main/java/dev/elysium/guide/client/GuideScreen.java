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
        Guide.Chapter c = chapter == Guide.ELSEWHERE ? elsewhere() : Guide.CHAPTERS.get(chapter);
        int left = x + 15, right = x + W / 2 + 11, top = y + 14;
        if (chapter == WORKSHOP) workshop.draw(g, left, right, top, mx, my);
        else if (c == null) contents(g, progress, left, right, top, mx, my);
        else spread(g, progress, c, left, right, top, mx, my);
    }

    /** Not a region: whatever was recorded where no chapter reaches, such as at sea or in another dimension. */
    private static Guide.Chapter elsewhere() {
        return new Guide.Chapter(Guide.ELSEWHERE, Component.translatable("elysium_guide.elsewhere").getString(),
                Component.translatable("elysium_guide.elsewhere.text").getString(), List.of());
    }

    /** Animals and plants recorded in this region that are not on its own list. */
    private static List<Guide.Species> sightings(Progress p, Guide.Chapter c) {
        List<Guide.Species> out = new ArrayList<>();
        p.species().forEach((id, eco) -> {
            boolean here = c.eco() == Guide.ELSEWHERE ? !Guide.CHAPTERS.containsKey(eco) : eco == c.eco();
            if (!here || c.species().stream().anyMatch(s -> s.id().equals(id))) return;
            Guide.Species s = Guide.page(id, eco);
            out.add(s != null ? s : Guide.blank(id, ElysiumGuideClient.name(id).getString()));
        });
        out.sort(java.util.Comparator.comparing(Guide.Species::name));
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
        wrapped(g, Component.translatable("elysium_guide.intro", ElysiumGuideClient.PHOTO.getTranslatedKeyMessage()), left, top + 18, SOFT, 14);
        if (!WorkshopSpread.pages.isEmpty()) {
            link(g, Component.translatable("elysium_guide.workshop.link", WorkshopSpread.pages.size()).getString(), left, top + 168, mx, my,
                    () -> { chapter = WORKSHOP; WorkshopSpread.top(); });
        }

        List<Guide.Chapter> open = new ArrayList<>(Guide.CHAPTERS.values().stream().filter(c -> p.regions().contains(c.eco())).toList());
        Guide.Chapter elsewhere = elsewhere();
        if (!sightings(p, elsewhere).isEmpty()) open.add(elsewhere);
        g.text(font, Component.translatable("elysium_guide.contents", open.size()), right, top, INK, false);
        g.fill(right, top + 11, right + TEXT, top + 12, SOFT);
        int rows = 17;
        scroll = Math.max(0, Math.min(scroll, open.size() - rows));
        for (int i = 0; i < rows && i + scroll < open.size(); i++) {
            Guide.Chapter c = open.get(i + scroll);
            int n = found(p, c, false) + found(p, c, true), of = c.species().size(), ly = top + 17 + i * 11;
            String count = c == elsewhere ? "" + sightings(p, c).size() : n + "/" + of;
            link(g, clip(c.title(), TEXT - font.width(count) - 4), right, ly, mx, my, () -> { chapter = c.eco(); species = null; listScroll = 0; });
            g.text(font, count, right + TEXT - font.width(count), ly, SOFT, false);
        }
    }

    private void spread(GuiGraphicsExtractor g, Progress p, Guide.Chapter c, int left, int right, int top, int mx, int my) {
        link(g, "‹ " + Component.translatable("elysium_guide.back").getString(), left, top + 192, mx, my,
                () -> { chapter = 0; species = null; });
        g.text(font, clip(c.title(), TEXT), left, top, INK, false);
        g.fill(left, top + 11, left + TEXT, top + 12, SOFT);
        if (c.eco() != Guide.ELSEWHERE) photo(g, p, "region_" + c.eco(), left + 3, top + 17, 128, 64);
        wrapped(g, Component.literal(c.text()), left, top + (c.eco() == Guide.ELSEWHERE ? 18 : 88), INK, 11);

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
                link(g, clip(row.species().name(), TEXT - 6), x + 6, ly, mx, my, () -> { species = id; });
            }
        }
        if (listScroll + fit < rows.size()) g.text(font, "▼", x + TEXT - 6, y + 192, SOFT, false);
    }

    private void page(GuiGraphicsExtractor g, Progress p, Guide.Species s, int x, int y, int mx, int my) {
        link(g, "‹ " + Component.translatable("elysium_guide.list").getString(), x, y + 192, mx, my, () -> species = null);
        g.text(font, clip(s.name(), TEXT), x, y, INK, false);
        wrapped(g, Component.literal(s.latin()).withStyle(net.minecraft.ChatFormatting.ITALIC), x, y + 10, SOFT, 1);
        Study study = Study.of(s);
        var bio = Component.literal(study.bio(s.text(), p.parts(s.id())));
        if (!study.hint().isEmpty())
            bio.append(Component.literal(" " + study.hint()).withStyle(st -> st.withItalic(true).withColor(SOFT & 0xffffff)));
        // A page with much learned gives up some of the photograph for its words.
        int over = Math.min(32, Math.max(0, (int) Math.ceil(font.split(bio, (int) (TEXT / small())).size() * 9 * small()) - 72));
        int size = (s.animal() ? 84 : 80) - over;
        photo(g, p, s.id(), x + (s.animal() ? 17 : 27) + over / 2, y + 24, size, size);
        if (s.animal()) hints(g, p, s, x, y + 22, size + 8, mx, my);
        wrapped(g, bio, x, y + 114 - over, INK, 8 + (over + 8) / 9);
    }

    /** Small drawings beside the photograph: faint for a part of the bio still to be found out, dark for one already there. */
    private void hints(GuiGraphicsExtractor g, Progress p, Guide.Species s, int x, int y, int tall, int mx, int my) {
        Study study = Study.of(s);
        List<Integer> parts = Study.order(study).stream().filter(part -> part >= Study.ALSO ? (p.parts(s.id()) & part) != 0 : (study.parts() & part) != 0).toList();
        // The other plants it feeds on stand on the left of the photograph.
        column(g, p, s, parts.stream().filter(part -> part < Study.ALSO).toList(), x + TEXT - 17, y, tall, mx, my);
        column(g, p, s, parts.stream().filter(part -> part >= Study.ALSO).toList(), x - 2, y, tall, mx, my);
    }

    private void column(GuiGraphicsExtractor g, Progress p, Guide.Species s, List<Integer> parts, int x, int y, int tall, int mx, int my) {
        Study study = Study.of(s);
        int step = Math.min(20, tall / Math.max(1, parts.stream().mapToInt(part -> study.icons(part).size()).sum()));
        for (int part : parts) {
            boolean have = (p.parts(s.id()) & part) != 0;
            for (String icon : study.icons(part)) {
                hint(g, icon, x, y, 16, have ? INK : 0x5580684a);
                // An earned one says what it stands for; a faint one keeps that to itself.
                if (have && mx >= x && mx < x + 18 && my >= y && my < y + Math.min(16, step))
                    g.setTooltipForNextFrame(font, Component.translatable("elysium_guide.hint." + icon), mx, my);
                y += step;
            }
        }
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

    /** The smaller size of text, in whole screen pixels where it can be. */
    private float small() {
        int scale = minecraft.getWindow().getGuiScale();
        return Math.max(0.66f, (scale - 1f) / scale);
    }

    /** Wrapped text. A passage too long for its space is set smaller, in whole screen pixels where it can be. */
    void wrapped(GuiGraphicsExtractor g, Component text, int x, int y, int colour, int maxLines) {
        List<FormattedCharSequence> lines = font.split(text, TEXT);
        float k = 1;
        if (lines.size() > maxLines) {
            k = small();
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
