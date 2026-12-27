package dev.elysium.guide.client;

import dev.elysium.guide.WorkshopPage;
import dev.elysium.guide.WorkshopPage.Card;
import dev.elysium.guide.WorkshopPage.Out;
import dev.elysium.guide.WorkshopPage.Slot;
import dev.elysium.guide.WorkshopPage.Step;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

import static dev.elysium.guide.client.GuideScreen.HOVER;
import static dev.elysium.guide.client.GuideScreen.INK;
import static dev.elysium.guide.client.GuideScreen.SOFT;
import static dev.elysium.guide.client.GuideScreen.TEXT;

/** The workshop chapter: a list of machines and smithing templates, a page of recipes for each, a card for each recipe. */
final class WorkshopSpread {
    private static final int ICON = 17, ROWS = 10, ROW = 18;

    /** As the server last sent them. */
    static List<WorkshopPage> pages = List.of();

    // kept between openings, as in GuideScreen
    private static String page, card;
    private static int scroll, cardScroll;

    private final GuideScreen book;
    private final Font font;

    WorkshopSpread(GuideScreen book, Font font) { this.book = book; this.font = font; }

    static void forget() { pages = List.of(); page = card = null; }

    static void top() { page = card = null; scroll = 0; }

    void draw(GuiGraphicsExtractor g, int left, int right, int top, int mx, int my) {
        WorkshopPage shown = pages.stream().filter(p -> p.id().equals(page)).findFirst().orElse(null);
        if (shown == null) list(g, left, right, top, mx, my);
        else machine(g, shown, left, right, top, mx, my);
    }

    void scrolled(int by) {
        if (page != null && card != null) cardScroll += by; else scroll += by;
    }

    private void title(GuiGraphicsExtractor g, Component text, int x, int y) {
        g.text(font, book.clip(text.getString(), TEXT), x, y, INK, false);
        g.fill(x, y + 11, x + TEXT, y + 12, SOFT);
    }

    private static Component name(WorkshopPage p) {
        return p.icon().isEmpty() ? tr("page." + p.id()) : p.icon().getHoverName();
    }

    /** The machine or template; for work without either, something it makes. */
    private static ItemStack picture(WorkshopPage p) {
        return p.icon().isEmpty() && !p.cards().isEmpty() ? p.cards().getFirst().out().getFirst().stack() : p.icon();
    }

    private static Component tr(String key, Object... with) { return Component.translatable("elysium_guide.workshop." + key, with); }

    /** The words for a page: its own, or for a smithing template the ones shared by all. */
    private static Component text(WorkshopPage p) {
        String own = "text." + p.id();
        return tr(Language.getInstance().has("elysium_guide.workshop." + own) ? own : "text.template");
    }

    private void list(GuiGraphicsExtractor g, int left, int right, int top, int mx, int my) {
        book.link(g, "‹ " + Component.translatable("elysium_guide.back").getString(), left, top + 192, mx, my, book::contentsPage);
        title(g, tr("title"), left, top);
        book.wrapped(g, tr("intro"), left, top + 18, SOFT, 18);
        scroll = Math.max(0, Math.min(scroll, pages.size() - ROWS));
        for (int i = 0; i < ROWS && i + scroll < pages.size(); i++) {
            WorkshopPage p = pages.get(i + scroll);
            int y = top + i * (ROW + 1);
            g.fakeItem(picture(p), right, y);
            String count = Integer.toString(p.cards().size());
            book.link(g, book.clip(name(p).getString(), TEXT - 24 - font.width(count)), right + 20, y + 4, mx, my, () -> { page = p.id(); card = null; scroll = 0; });
            g.text(font, count, right + TEXT - font.width(count), y + 4, SOFT, false);
        }
        more(g, scroll + ROWS < pages.size(), right, top);
    }

    private void more(GuiGraphicsExtractor g, boolean more, int right, int top) {
        if (more) g.text(font, "▼", right + TEXT - 6, top + 192, SOFT, false);
    }

    private void machine(GuiGraphicsExtractor g, WorkshopPage p, int left, int right, int top, int mx, int my) {
        book.link(g, "‹ " + tr("title").getString(), left, top + 192, mx, my, () -> { page = card = null; scroll = 0; });
        title(g, name(p), left, top);
        int y = top + 18;
        if (!picture(p).isEmpty()) {
            g.pose().pushMatrix();
            g.pose().translate(left + TEXT / 2f - 24, y);
            g.pose().scale(3, 3);
            g.fakeItem(picture(p), 0, 0);
            g.pose().popMatrix();
            y += 54;
        }
        book.wrapped(g, text(p), left, y, INK, (top + 186 - y) / 9);
        Card open = p.cards().stream().filter(c -> c.id().equals(card)).findFirst().orElse(null);
        if (open == null) rows(g, p, right, top, mx, my);
        else detail(g, open, right, top, mx, my);
    }

    /** A page's lines: a heading for each kind of work it does, then its recipes. */
    private record Row(String heading, Card card) {}

    private void rows(GuiGraphicsExtractor g, WorkshopPage p, int x, int y, int mx, int my) {
        if (p.cards().isEmpty()) { book.wrapped(g, tr("empty"), x, y, SOFT, 10); return; }
        List<Row> rows = new ArrayList<>();
        String type = "";
        for (Card c : p.cards()) {
            if (!c.type().equals(type)) rows.add(new Row(type = c.type(), null));
            rows.add(new Row(null, c));
        }
        scroll = Math.max(0, Math.min(scroll, rows.size() - ROWS));
        for (int i = 0; i < ROWS && i + scroll < rows.size(); i++) {
            Row row = rows.get(i + scroll);
            int ly = y + i * (ROW + 1);
            if (row.heading() != null) {
                g.text(font, book.clip(tr("kind." + row.heading().replace(':', '.')).getString(), TEXT), x, ly + 6, INK, false);
                g.fill(x, ly + 16, x + TEXT, ly + 17, SOFT);
            } else {
                Card c = row.card();
                boolean over = mx >= x - 2 && mx < x + TEXT && my >= ly - 1 && my < ly + ROW;
                if (over) g.fill(x - 2, ly - 1, x + TEXT, ly + ROW - 1, 0x30784020);
                book.area(x - 2, ly, TEXT + 2, ROW - 1, () -> { card = c.id(); cardScroll = 0; });
                line(g, c, x, ly, mx, my);
            }
        }
        more(g, scroll + ROWS < rows.size(), x, y);
    }

    /** What goes in, an arrow, what comes out; whatever does not fit is left for the recipe's card. */
    private void line(GuiGraphicsExtractor g, Card c, int x, int y, int mx, int my) {
        int room = TEXT / ICON - 1, outs = Math.min(c.out().size(), Math.max(1, room - Math.min(c.in().size(), 4)));
        int ins = Math.min(c.in().size(), room - outs);
        for (int i = 0; i < ins; i++, x += ICON) slot(g, c.in().get(i), x, y, mx, my);
        if (ins < c.in().size()) g.text(font, "…", x - 3, y + 8, SOFT, false);
        g.text(font, "→", x + 4, y + 4, SOFT, false);
        x += ICON;
        for (int i = 0; i < outs; i++, x += ICON) out(g, c.out().get(i), x, y, mx, my);
        if (outs < c.out().size()) g.text(font, "…", x - 3, y + 8, SOFT, false);
    }

    private static ItemStack now(List<ItemStack> options) {
        return options.isEmpty() ? ItemStack.EMPTY : options.get((int) (Util.getMillis() / 1200 % options.size()));
    }

    private void slot(GuiGraphicsExtractor g, Slot s, int x, int y, int mx, int my) {
        icon(g, now(s.options()), s.count(), x, y, mx, my);
    }

    private void out(GuiGraphicsExtractor g, Out o, int x, int y, int mx, int my) {
        icon(g, o.stack(), o.fluid() > 0 ? 1 : o.stack().getCount(), x, y, mx, my);
    }

    private void icon(GuiGraphicsExtractor g, ItemStack s, int count, int x, int y, int mx, int my) {
        g.fakeItem(s, x, y);
        if (count > 1) g.itemDecorations(font, s.copyWithCount(1), x, y, Integer.toString(count));
        if (!s.isEmpty() && mx >= x && mx < x + 16 && my >= y && my < y + 16) g.setTooltipForNextFrame(font, s, mx, my);
    }

    /** One line of a recipe's card: a picture and words, or words alone. */
    private record Line(ItemStack icon, Component text, int colour) {}

    private void detail(GuiGraphicsExtractor g, Card c, int x, int y, int mx, int my) {
        book.link(g, "‹ " + Component.translatable("elysium_guide.list").getString(), x, y + 192, mx, my, () -> card = null);
        Component made = c.out().isEmpty() ? Component.empty() : c.out().getFirst().stack().getHoverName();
        title(g, made, x, y);
        int top = y + 17;
        if (c.width() > 0) top += grid(g, c, x, top, mx, my) + 4;

        List<Line> lines = new ArrayList<>();
        if (c.steps().isEmpty()) {
            for (Slot s : c.in()) lines.add(new Line(now(s.options()), put(s), INK));
        } else {
            Slot first = c.in().getFirst();
            lines.add(new Line(now(first.options()), put(first), INK));
            for (Step s : c.steps()) {
                Component by = pages.stream().filter(p -> p.id().equals(s.page())).findFirst().map(WorkshopSpread::name).orElse(Component.empty());
                if (s.slot() < 0) lines.add(new Line(ItemStack.EMPTY, tr("step", by), INK));
                else lines.add(new Line(now(c.in().get(s.slot()).options()), tr("step.adds", by, put(c.in().get(s.slot()))), INK));
            }
            if (c.loops() > 1) lines.add(new Line(ItemStack.EMPTY, tr("loops", c.loops()), SOFT));
        }
        if (!c.heat().equals("none")) lines.add(new Line(ItemStack.EMPTY, tr("heat." + c.heat()), HOVER));
        lines.add(new Line(ItemStack.EMPTY, tr("gives"), SOFT));
        for (Out o : c.out()) lines.add(new Line(o.stack(), got(o), INK));

        int bottom = y + 188, first = Math.max(0, Math.min(cardScroll, lines.size() - 1)), at = top;
        // Stop scrolling once the last line is on the page.
        while (first > 0 && height(lines.subList(first - 1, lines.size())) <= bottom - top) first--;
        cardScroll = first;
        int i = first;
        for (; i < lines.size(); i++) {
            Line l = lines.get(i);
            int h = height(l);
            if (at + h > bottom) break;
            int indent = l.icon().isEmpty() ? 0 : 20, ty = at + (l.icon().isEmpty() ? 1 : Math.max(0, (16 - words(l).size() * 9) / 2));
            if (indent > 0) icon(g, l.icon(), 1, x, at, mx, my);
            for (var part : words(l)) { g.text(font, part, x + indent, ty, l.colour(), false); ty += 9; }
            at += h;
        }
        more(g, i < lines.size(), x, y);
    }

    private List<net.minecraft.util.FormattedCharSequence> words(Line l) { return font.split(l.text(), l.icon().isEmpty() ? TEXT : TEXT - 20); }

    private int height(Line l) { return Math.max(l.icon().isEmpty() ? 0 : 16, words(l).size() * 9) + 3; }

    private int height(List<Line> lines) { return lines.stream().mapToInt(this::height).sum(); }

    /** A shaped recipe laid out as it goes into the crafters. Returns its height. */
    private int grid(GuiGraphicsExtractor g, Card c, int x, int y, int mx, int my) {
        int rows = c.grid().size() / c.width(), left = x + (TEXT - c.width() * 18) / 2;
        float k = Math.min(1, Math.min(TEXT / (c.width() * 18f), 90 / (rows * 18f)));
        g.pose().pushMatrix();
        g.pose().translate(k < 1 ? x + (TEXT - c.width() * 18 * k) / 2 : left, y);
        g.pose().scale(k, k);
        for (int i = 0; i < c.grid().size(); i++) {
            int cell = c.grid().get(i), cx = i % c.width() * 18, cy = i / c.width() * 18;
            if (cell < 0) continue;
            g.fill(cx, cy, cx + 17, cy + 17, 0x40786042);
            g.fakeItem(now(c.in().get(cell).options()), cx, cy);
        }
        g.pose().popMatrix();
        return (int) (rows * 18 * k);
    }

    private static Component put(Slot s) {
        Component name = now(s.options()).getHoverName();
        if (s.fluid() > 0) return tr("fluid", amount(s.fluid()), name);
        if (s.kept()) return tr("kept", name);
        return s.count() > 1 ? tr("count", s.count(), name) : name;
    }

    private static Component got(Out o) {
        Component name = o.stack().getHoverName();
        if (o.fluid() > 0) return tr("fluid", amount(o.fluid()), name);
        if (o.stack().getCount() > 1) name = tr("count", o.stack().getCount(), name);
        return o.chance() < 1 ? tr("chance", name, Math.round(o.chance() * 100)) : name;
    }

    /** Droplets as a plain fraction of a bucket: 27000 is 1/3. */
    private static String amount(int droplets) {
        int a = droplets, b = WorkshopPage.BUCKET;
        while (b != 0) { int r = a % b; a = b; b = r; }
        return a == WorkshopPage.BUCKET ? Integer.toString(droplets / a) : droplets / a + "/" + WorkshopPage.BUCKET / a;
    }
}
