package dev.elysium.guide.client;

import net.minecraft.core.registries.BuiltInRegistries;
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
import java.util.Locale;
import java.util.stream.Stream;

import static dev.elysium.guide.client.GuideScreen.HOVER;
import static dev.elysium.guide.client.GuideScreen.INK;
import static dev.elysium.guide.client.GuideScreen.SOFT;

/** The workshop chapter: a list of machines and smithing templates, a page of recipes for each, a card for each recipe. */
final class WorkshopSpread {
    private static final int ICON = 17, ROW = 18;

    /** As the server last sent them. */
    static List<WorkshopPage> pages = List.of();

    // kept between openings, as in GuideScreen
    private static String page, card;
    private static int scroll, cardScroll;
    /** Typed to find a recipe by what goes in or comes out: on one page, or from the list on all of them. */
    private static String find = "";

    private final GuideScreen book;
    private final Font font;

    WorkshopSpread(GuideScreen book, Font font) { this.book = book; this.font = font; }

    static void forget() { pages = List.of(); page = card = null; }

    static void top() { page = card = null; scroll = 0; find = ""; }

    /** A letter typed on a list, or with "" the last one taken back. False where there is nothing to look through. */
    boolean type(String letter) {
        if (page != null && card != null || letter.isEmpty() && find.isEmpty() || find.length() > 30) return false;
        find = letter.isEmpty() ? find.substring(0, find.offsetByCodePoints(find.length(), -1)) : find + letter;
        scroll = 0;
        return true;
    }

    private static boolean fits(Card c) {
        String wanted = find.toLowerCase(Locale.ROOT).strip();
        return wanted.isEmpty() || Stream.concat(c.out().stream().map(Out::stack), c.in().stream().flatMap(s -> s.options().stream()))
                .anyMatch(s -> s.getHoverName().getString().toLowerCase(Locale.ROOT).contains(wanted));
    }

    void draw(GuiGraphicsExtractor g, int left, int right, int top, int mx, int my) {
        WorkshopPage shown = pages.stream().filter(p -> p.id().equals(page)).findFirst().orElse(null);
        if (shown == null) list(g, left, right, top, mx, my);
        else machine(g, shown, left, right, top, mx, my);
    }

    void scrolled(int by) {
        if (page != null && card != null) cardScroll += by; else scroll += by;
    }

    private void title(GuiGraphicsExtractor g, Component text, int x, int y) { book.heading(g, text.getString(), "", 0, 0, x, y); }

    /** How many rows a page holds from this line down. */
    private int fit(int y) { return (book.bottom() + 2 - y) / (ROW + 1); }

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
        if (find.isEmpty()) book.back(g, Component.translatable("elysium_guide.back"), left, mx, my, book::contentsPage);
        else book.back(g, tr("title"), left, mx, my, WorkshopSpread::top);
        title(g, tr("title"), left, top);
        book.wrapped(g, tr("intro"), left, top + 18, SOFT, (book.bottom() - top - 18) / 9);
        if (!find.isEmpty()) { rows(g, pages, right, top, mx, my); return; }
        if (!pages.isEmpty()) type(g, right);
        title(g, tr("pages"), right, top);
        top += 16;
        int fit = fit(top), w = book.text - (pages.size() > fit ? 7 : 0);
        scroll = Math.max(0, Math.min(scroll, pages.size() - fit));
        for (int i = 0; i < fit && i + scroll < pages.size(); i++) {
            WorkshopPage p = pages.get(i + scroll);
            int y = top + i * (ROW + 1);
            book.row(g, right, y, w, ROW, mx, my, () -> open(p));
            g.fakeItem(picture(p), right, y);
            String count = Integer.toString(p.cards().size());
            boolean over = mx >= right && mx < right + w && my >= y && my < y + ROW;
            book.fitted(g, name(p).getString(), right + 20, y + 4, w - 24 - font.width(count), over ? HOVER : INK);
            g.text(font, count, right + w - font.width(count), y + 4, SOFT, false);
        }
        bar(g, right, top, fit, pages.size());
    }

    private void bar(GuiGraphicsExtractor g, int x, int y, int fit, int total) {
        book.bar(g, x + book.text - 1, y, fit * (ROW + 1) - 3, total, fit, scroll, at -> scroll = at);
    }

    private static void open(WorkshopPage p) { page = p.id(); card = null; scroll = 0; find = ""; }

    private void type(GuiGraphicsExtractor g, int x) { book.foot(g, Component.translatable("elysium_guide.find.type"), x); }

    private void machine(GuiGraphicsExtractor g, WorkshopPage p, int left, int right, int top, int mx, int my) {
        title(g, name(p), left, top);
        int y = top + 18;
        if (!picture(p).isEmpty()) {
            g.pose().pushMatrix();
            g.pose().translate(left + book.text / 2f - 24, y);
            g.pose().scale(3, 3);
            g.fakeItem(picture(p), 0, 0);
            g.pose().popMatrix();
            y += 54;
        }
        book.wrapped(g, text(p), left, y, INK, (book.bottom() + 2 - y) / 9);
        Card open = p.cards().stream().filter(c -> c.id().equals(card)).findFirst().orElse(null);
        if (open != null) { detail(g, p, open, right, top, mx, my); return; }
        rows(g, List.of(p), right, top, mx, my);
        book.back(g, tr("title"), left, mx, my, WorkshopSpread::top);
        int at = pages.indexOf(p);
        book.turns(at == 0 ? null : () -> open(pages.get(at - 1)), at == pages.size() - 1 ? null : () -> open(pages.get(at + 1)));
    }

    /** A page's lines: a heading for each kind of work it does, then its recipes. */
    private record Row(String heading, WorkshopPage page, Card card) {}

    // The lines last worked out, and what for: a station has hundreds of recipes to look through.
    private List<Row> rows = List.of();
    private Object rowsFor;

    private List<Row> lines(List<WorkshopPage> from) {
        Object now = List.of(find, from.stream().map(System::identityHashCode).toList());
        if (now.equals(rowsFor)) return rows;
        rowsFor = now;
        rows = new ArrayList<>();
        for (WorkshopPage p : from) {
            String type = "";
            for (Card c : p.cards()) {
                if (!fits(c)) continue;
                if (!c.type().equals(type)) rows.add(new Row(type = c.type(), p, null));
                rows.add(new Row(null, p, c));
            }
        }
        return rows;
    }

    private void rows(GuiGraphicsExtractor g, List<WorkshopPage> from, int x, int y, int mx, int my) {
        List<Row> rows = lines(from);
        if (!find.isEmpty()) book.above(g, Component.translatable("elysium_guide.find", find + "_"));
        if (rows.isEmpty()) { book.wrapped(g, tr(find.isEmpty() ? "empty" : "none"), x, y, SOFT, 10); return; }
        int fit = fit(y), w = book.text - (rows.size() > fit ? 7 : 0);
        if (rows.size() > fit) type(g, x);
        scroll = Math.max(0, Math.min(scroll, rows.size() - fit));
        for (int i = 0; i < fit && i + scroll < rows.size(); i++) {
            Row row = rows.get(i + scroll);
            int ly = y + i * (ROW + 1);
            if (row.heading() != null) {
                int hy = i == 0 ? ly : ly + 5;                       // the top one in line with the page beside it
                book.fitted(g, tr("kind." + row.heading().replace(':', '.')), x, hy, w, INK);
                Pencil.rule(g, row.heading().hashCode(), x, hy + 11, w, SOFT);
            } else {
                Card c = row.card();
                book.row(g, x, ly, w, ROW, mx, my, () -> { page = row.page().id(); show(c); });
                line(g, c, x, ly, w, mx, my);
            }
        }
        bar(g, x, y, fit, rows.size());
    }

    /** What goes in, an arrow, what comes out; whatever does not fit is left for the recipe's card. */
    private void line(GuiGraphicsExtractor g, Card c, int x, int y, int w, int mx, int my) {
        int end = x + w, room = w / ICON - 1, outs = Math.min(c.out().size(), Math.max(1, room - Math.min(c.in().size(), 4)));
        int ins = Math.min(c.in().size(), room - outs);
        for (int i = 0; i < ins; i++, x += ICON) slot(g, c.in().get(i), x, y, mx, my);
        if (ins < c.in().size()) g.text(font, "…", x - 3, y + 8, SOFT, false);
        g.text(font, "→", x + 4, y + 4, SOFT, false);
        x += ICON;
        for (int i = 0; i < outs; i++, x += ICON) out(g, c.out().get(i), x, y, mx, my);
        if (outs < c.out().size()) { g.text(font, "…", x - 3, y + 8, SOFT, false); return; }
        // What it is called, where the line has the room to say it.
        Component name = c.out().isEmpty() ? Component.empty() : called(c.out().getFirst().stack());
        int left = end - x - 4;
        if (outs == 1 && font.width(name) * book.small() <= left) book.fitted(g, Component.literal(name.getString()), x + 4, y + 4, left, SOFT);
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

    private static void show(Card c) { card = c.id(); cardScroll = 0; }

    /** One line of a recipe's card: a picture and words, or words alone. */
    private record Line(ItemStack icon, Component text, int colour) {}

    private void detail(GuiGraphicsExtractor g, WorkshopPage p, Card c, int x, int y, int mx, int my) {
        book.back(g, Component.translatable("elysium_guide.list"), x, mx, my, () -> card = null);
        int nth = p.cards().indexOf(c);
        book.turns(nth == 0 ? null : () -> show(p.cards().get(nth - 1)), nth == p.cards().size() - 1 ? null : () -> show(p.cards().get(nth + 1)));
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
                Component by = pages.stream().filter(q -> q.id().equals(s.page())).findFirst().map(WorkshopSpread::name).orElse(Component.empty());
                if (s.slot() < 0) lines.add(new Line(ItemStack.EMPTY, tr("step", by), INK));
                else lines.add(new Line(now(c.in().get(s.slot()).options()), tr("step.adds", by, put(c.in().get(s.slot()))), INK));
            }
            if (c.loops() > 1) lines.add(new Line(ItemStack.EMPTY, tr("loops", c.loops()), SOFT));
        }
        if (!c.heat().equals("none")) lines.add(new Line(ItemStack.EMPTY, tr("heat." + c.heat()), HOVER));
        lines.add(new Line(ItemStack.EMPTY, tr("gives"), SOFT));
        for (Out o : c.out()) lines.add(new Line(o.stack(), got(o), INK));

        int bottom = book.bottom(), first = Math.max(0, Math.min(cardScroll, lines.size() - 1)), at = top;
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
        if (i < lines.size() || first > 0) book.bar(g, x + book.text - 1, top, bottom - top, lines.size(), i - first, first, to -> cardScroll = to);
    }

    private List<net.minecraft.util.FormattedCharSequence> words(Line l) { return font.split(l.text(), l.icon().isEmpty() ? book.text : book.text - 20); }

    private int height(Line l) { return Math.max(l.icon().isEmpty() ? 0 : 16, words(l).size() * 9) + 3; }

    private int height(List<Line> lines) { return lines.stream().mapToInt(this::height).sum(); }

    /** A shaped recipe laid out as it goes into the crafters. Returns its height. */
    private int grid(GuiGraphicsExtractor g, Card c, int x, int y, int mx, int my) {
        int rows = c.grid().size() / c.width(), left = x + (book.text - c.width() * 18) / 2;
        float k = Math.min(1, Math.min(book.text / (c.width() * 18f), 90 / (rows * 18f)));
        g.pose().pushMatrix();
        g.pose().translate(k < 1 ? x + (book.text - c.width() * 18 * k) / 2 : left, y);
        g.pose().scale(k, k);
        for (int i = 0; i < c.grid().size(); i++) {
            int cell = c.grid().get(i), cx = i % c.width() * 18, cy = i / c.width() * 18;
            if (cell < 0) continue;
            g.fill(cx, cy, cx + 17, cy + 17, 0x28604020);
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

    /** A made thing's name; of a seal stamp, which all share one, by the picture it prints. */
    private static Component called(ItemStack stack) {
        for (var part : stack.getComponents()) {
            if (!"envelope:seal_stamp_die".equals(String.valueOf(BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(part.type())))) continue;
            var ops = net.minecraft.client.Minecraft.getInstance().level.registryAccess().createSerializationContext(com.mojang.serialization.JsonOps.INSTANCE);
            var die = part.encodeValue(ops).result();
            if (die.isEmpty() || !die.get().isJsonPrimitive()) break;
            StringBuilder words = new StringBuilder();
            for (String w : net.minecraft.resources.Identifier.parse(die.get().getAsString()).getPath().split("_"))
                words.append(words.isEmpty() ? "" : " ").append(w.length() > 3 || words.isEmpty() ? Character.toUpperCase(w.charAt(0)) + w.substring(1) : w);
            return tr("seal", words.toString());
        }
        return stack.getHoverName();
    }
}
