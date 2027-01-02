package dev.elysium.guide.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.elysium.guide.Almanac;
import dev.elysium.guide.ElysiumGuide;
import dev.elysium.guide.Articles;
import dev.elysium.guide.Guide;
import dev.elysium.guide.Locals;
import dev.elysium.guide.Progress;
import dev.elysium.guide.Study;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.IntConsumer;
import java.util.stream.Stream;

/**
 * The open book, drawn with the map's own cover, paper and bookmarks (elysium_map) so the two read as a pair. A contents
 * spread, a spread for each ecoregion, one with everything recorded, and the workshop. On an ecoregion's spread the left page
 * is the land; the right page lists what has been recorded there, or shows one species. Nothing undiscovered is named.
 */
final class GuideScreen extends Screen {
    static final int INK = 0xff2e2620, SOFT = 0xff705638, HOVER = 0xff96301c;
    private static final int FAINT = 0x60705638, AWAY = 0x28705638, NEW = 0xffb03a22, ROW = 15;
    private static final int WORKSHOP = -1, RECORDS = -3;

    private static final Identifier COVER_LEFT = map("book_fullscreen"), COVER_MIDDLE = map("middle/book_fullscreen_m"),
            COVER_RIGHT = map("book_fullscreen_r"), BOOKMARK = map("textures/gui/bookmark_right.png"),
            ARROWS = map("textures/gui/arrow.png"), PLAYER = map("textures/gui/player.png");

    private static Identifier map(String path) { return Identifier.fromNamespaceAndPath("antique_atlas", path); }

    private record Link(int x, int y, int w, int h, Runnable go) {
        boolean has(double mx, double my) { return mx >= x && mx < x + w && my >= y - 1 && my < y + h; }
    }

    /** The scroll line beside a list; max is the furthest it goes. */
    private record Bar(int x, int y, int h, int max, IntConsumer set) {
        void to(double my) { set.accept((int) Math.round(Math.max(0, Math.min(1, (my - y - 6) / (h - 12))) * max)); }
    }

    // kept between openings, so the book reopens where it was left
    private static int chapter;           // 0 = contents, WORKSHOP, RECORDS, or an ecoregion
    private static String species;
    private static boolean fromRecords;   // the open species was picked from the spread of all records
    private static int scroll, textScroll, listScroll, plantScroll, animalScroll;
    private static String find = "";
    private static boolean animals;       // which half of a chapter's list is shown

    private final List<Link> links = new ArrayList<>();
    private final List<Bar> bars = new ArrayList<>();
    private Bar held;
    private Runnable before, after, up;   // where the keys and page corners lead from here; null for nowhere

    /** The open book on the screen, and the width of a page's text. Set by the size of the window, as the map's is. */
    private int bx, by, bw, bh;
    int text;
    private WorkshopSpread workshop;

    GuideScreen() { super(Component.translatable("item.elysium_guide.guidebook")); }

    @Override
    protected void init() {
        bw = Math.max(284, Math.min(420, (int) (width * 0.9 - 40))) & ~1;
        bh = Math.max(200, Math.min(300, (int) (height * 0.9 - 10)));
        bx = (width - bw) / 2;
        by = (height - bh) / 2;
        text = bw / 2 - 32;
        workshop = new WorkshopSpread(this, font);
        if (ElysiumGuideClient.progress() != null) Unread.open(ElysiumGuideClient.progress());
    }

    /** The lowest line a page's own matter may reach; the corners and the way back are below it. */
    int bottom() { return by + bh - 28; }

    void contentsPage() { chapter = 0; species = null; }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
        super.extractRenderState(g, mx, my, delta);
        links.clear();
        bars.clear();
        before = after = up = null;
        int side = bw / 2 - 15;
        g.blitSprite(RenderPipelines.GUI_TEXTURED, COVER_LEFT, bx, by, side, bh);
        g.blitSprite(RenderPipelines.GUI_TEXTURED, COVER_MIDDLE, bx + side, by, 29, bh);
        g.blitSprite(RenderPipelines.GUI_TEXTURED, COVER_RIGHT, bx + side + 29, by, side + 1, bh);

        Progress progress = ElysiumGuideClient.progress();
        if (progress == null) return;
        int left = bx + 21, right = bx + bw / 2 + 11, top = by + 16;
        Guide.Chapter c = chapter == Guide.ELSEWHERE || chapter == Guide.EVERYWHERE ? regionless(chapter) : Guide.CHAPTERS.get(chapter);
        if (chapter == WORKSHOP) workshop.draw(g, left, right, top, mx, my);
        else if (chapter == RECORDS) records(g, progress, left, right, top, mx, my);
        else if (c == null) contents(g, progress, left, right, top, mx, my);
        else spread(g, progress, c, left, right, top, mx, my);
        corners(g, mx, my);
        bookmarks(g, mx, my);
    }

    // ---- the book itself

    /** The way to the facing pages, in the lower corners as the map's arrows are drawn. */
    private void corners(GuiGraphicsExtractor g, int mx, int my) {
        if (before != null) corner(g, bx + 19, false, before, mx, my);
        if (after != null) corner(g, bx + bw - 31, true, after, mx, my);
    }

    private void corner(GuiGraphicsExtractor g, int x, boolean on, Runnable go, int mx, int my) {
        int y = by + bh - 27;
        Link l = new Link(x - 3, y - 2, 14, 16, go);
        links.add(l);
        boolean over = l.has(mx, my);
        g.blit(RenderPipelines.GUI_TEXTURED, ARROWS, x, y, on ? 17 : 7, over ? 50 : 18, 8, 12, 32, 64);
        if (over) g.setTooltipForNextFrame(font, Component.translatable(on ? "elysium_guide.next" : "elysium_guide.previous"), mx, my);
    }

    /** What the pages before and after this one are. */
    void turns(Runnable back, Runnable on) { before = back; after = on; }

    /** The line at the foot of a page that leads one step up, also reached by the right button and Backspace. */
    void back(GuiGraphicsExtractor g, Component to, int x, int mx, int my, Runnable go) {
        String label = "‹ " + to.getString();
        link(g, label, x + (text - font.width(label)) / 2, by + bh - 25, mx, my, go);
        up = go;
    }

    /** A quiet word at the foot of a page. */
    void foot(GuiGraphicsExtractor g, Component words, int x) { g.text(font, words, x + (text - font.width(words)) / 2, by + bh - 25, SOFT, false); }

    private void bookmarks(GuiGraphicsExtractor g, int mx, int my) {
        int y = by + 14;
        bookmark(g, y, DyeColor.RED, new ItemStack(Items.BOOK), "elysium_guide.back", chapter == 0, mx, my, this::contentsPage);
        bookmark(g, y + 20, DyeColor.GREEN, new ItemStack(Items.SPYGLASS), "elysium_guide.records", chapter == RECORDS, mx, my,
                () -> { chapter = RECORDS; species = null; });
        if (!WorkshopSpread.pages.isEmpty())
            bookmark(g, y + 40, DyeColor.YELLOW, new ItemStack(Items.ANVIL), "elysium_guide.workshop.title", chapter == WORKSHOP, mx, my,
                    () -> { chapter = WORKSHOP; WorkshopSpread.top(); });
        int here = ElysiumGuideClient.here();
        if (opened(here)) bookmark(g, by + bh - 39, DyeColor.GRAY, null, "elysium_guide.here", chapter == here, mx, my, () -> chapter(here));
    }

    private boolean opened(int eco) { return Guide.CHAPTERS.containsKey(eco) && ElysiumGuideClient.progress().regions().contains(eco); }

    /** A cloth tab on the right edge, pulled out while it is pointed at or its pages are open. Without an item, the map's arrow. */
    private void bookmark(GuiGraphicsExtractor g, int y, DyeColor dye, ItemStack item, String name, boolean open, int mx, int my, Runnable go) {
        int x = bx + bw - 10;
        Link l = new Link(x, y, 24, 18, go);
        links.add(l);
        boolean over = l.has(mx, my), out = over || open;
        g.blit(RenderPipelines.GUI_TEXTURED, BOOKMARK, x, y, 0, out ? 0 : 18, 24, 18, 24, 36, dye.getTextureDiffuseColor() | 0xff000000);
        int ix = x + (out ? 3 : 2);
        if (item != null) g.fakeItem(item, ix, y + 1);
        else g.blit(RenderPipelines.GUI_TEXTURED, PLAYER, ix + 4, y + 5, 0, 0, 7, 8, 7, 8);
        if (over) g.setTooltipForNextFrame(font, Component.translatable(name), mx, my);
    }

    /** Set above the book, as the map sets the name of the place under the pointer. */
    void above(GuiGraphicsExtractor g, Component text) { g.centeredText(font, text, bx + bw / 2, by - 11, 0xfff2e2bc); }

    /** A page's heading, underlined. of > 0 presses the line as far as have has come, and leaves the rest faint. */
    void heading(GuiGraphicsExtractor g, String title, String count, int have, int of, int x, int y) {
        int room = text - (count.isEmpty() ? 0 : font.width(count) + 5);
        fitted(g, title, x, y, room, INK);
        g.text(font, count, x + text - font.width(count), y, SOFT, false);
        int seed = title.hashCode();
        Pencil.rule(g, seed, x, y + 11, text, of > 0 ? FAINT : SOFT);
        if (of > 0 && have > 0) Pencil.rule(g, seed, x, y + 11, Math.max(4, text * have / of), INK);
    }

    /** The scroll line of a list, if there is more of it than fits. */
    void bar(GuiGraphicsExtractor g, int x, int y, int h, int total, int fit, int at, IntConsumer set) {
        if (total <= fit) return;
        Bar b = new Bar(x, y, h, total - fit, set);
        bars.add(b);
        Pencil.down(g, x, x, y, h, FAINT);
        int size = Math.max(12, h * fit / total);
        for (int i = 0; i < 2; i++) Pencil.down(g, x + 2 + i, x, y + (h - size) * at / (total - fit), size, held != null && held.x == x ? HOVER : SOFT);
    }

    // ---- what is recorded

    /** Not a region: the creatures found everywhere, or whatever was recorded where no chapter reaches, such as at sea. */
    private static Guide.Chapter regionless(int which) {
        String key = which == Guide.EVERYWHERE ? "elysium_guide.everywhere" : "elysium_guide.elsewhere";
        return new Guide.Chapter(which, Component.translatable(key).getString(), Component.translatable(key + ".text").getString(), List.of());
    }

    /** The chapter that a record stands in. */
    private static int home(Guide.Species s, int eco) {
        return Locals.everywhere(s, eco) ? Guide.EVERYWHERE : Guide.CHAPTERS.containsKey(eco) ? eco : Guide.ELSEWHERE;
    }

    /** What is recorded in this chapter without being on its own list. */
    private static List<Guide.Species> sightings(Progress p, Guide.Chapter c) {
        List<Guide.Species> out = new ArrayList<>();
        p.species().forEach((id, eco) -> {
            if (c.species().stream().anyMatch(s -> s.id().equals(id))) return;
            Guide.Species s = species(id, eco);
            if (home(s, eco) == c.eco()) out.add(s);
        });
        out.sort(Comparator.comparing(Guide.Species::name));
        return out;
    }

    private static Guide.Species species(String id, int eco) {
        Guide.Species s = Guide.page(id, eco);
        return s != null ? s : Guide.blank(id, ElysiumGuideClient.name(id).getString());
    }

    /** What a chapter's list shows, in its order: plants, then animals, whether or not the region's own list names them. */
    private static List<Guide.Species> listed(Progress p, Guide.Chapter c) {
        List<Guide.Species> out = new ArrayList<>(sightings(p, c));
        for (Guide.Species s : c.species()) if (p.species().containsKey(s.id())) out.add(s);
        out.sort(Comparator.comparing(Guide.Species::animal).thenComparing(Guide.Species::name));
        return out;
    }

    private static int found(Progress p, Guide.Chapter c, boolean animals) {
        return (int) c.species().stream().filter(s -> s.animal() == animals && p.species().containsKey(s.id())).count();
    }

    /** The chapters open to this player, by name. */
    private static List<Guide.Chapter> chapters(Progress p) {
        List<Guide.Chapter> out = new ArrayList<>(Guide.CHAPTERS.values().stream().filter(c -> p.regions().contains(c.eco()))
                .sorted(Comparator.comparing(Guide.Chapter::title)).toList());
        for (int which : new int[]{Guide.EVERYWHERE, Guide.ELSEWHERE}) if (!sightings(p, regionless(which)).isEmpty()) out.add(regionless(which));
        return out;
    }

    private static void chapter(int eco) { chapter = eco; species = null; listScroll = 0; fromRecords = false; }

    // ---- the spreads

    private void contents(GuiGraphicsExtractor g, Progress p, int left, int right, int top, int mx, int my) {
        List<Guide.Chapter> open = chapters(p);
        heading(g, title.getString(), "", 0, 0, left, top);
        long animals = p.species().entrySet().stream().filter(e -> species(e.getKey(), e.getValue()).animal()).count();
        int y = top + 18;
        y = tally(g, "ridge", "regions", p.regions().size(), left, y);
        y = tally(g, "woods", "plants", p.species().size() - animals, left, y);
        y = tally(g, "track", "animals", animals, left, y);
        wrapped(g, Component.translatable("elysium_guide.intro", ElysiumGuideClient.PHOTO.getTranslatedKeyMessage()), left, y + 6, SOFT, (bottom() + 14 - y - 6) / 9);

        heading(g, Component.translatable("elysium_guide.contents").getString(), "", 0, 0, right, top);
        if (open.isEmpty()) wrapped(g, Component.translatable("elysium_guide.none.regions"), right, top + 21, SOFT, 6);
        int row = 22, y0 = top + 17, fit = (bottom() + 12 - y0) / row;
        scroll = Math.max(0, Math.min(scroll, open.size() - fit));
        boolean long_ = open.size() > fit;
        for (int i = 0; i < fit && i + scroll < open.size(); i++) {
            Guide.Chapter c = open.get(i + scroll);
            int ly = y0 + i * row, end = right + text - (long_ ? 7 : 0);
            row(g, right, ly, end - right, row, mx, my, () -> chapter(c.eco()));
            thumb(g, Photos.region(c.eco()), right + 1, ly + 2, 34, 17, Photos.REGION_W, Photos.REGION_H);
            if (listed(p, c).stream().anyMatch(s -> Unread.has(s.id()))) Pencil.dot(g, c.eco(), right + 33, ly, NEW);
            int x = right + 41, n = found(p, c, false) + found(p, c, true);
            boolean there = c.eco() == ElysiumGuideClient.here(), region = Guide.CHAPTERS.containsKey(c.eco());
            if (there) g.blit(RenderPipelines.GUI_TEXTURED, PLAYER, end - 9, ly + 2, 0, 0, 7, 8, 7, 8);
            fitted(g, c.title(), x, ly + 2, end - x - (there ? 11 : 0), over(right, ly, end - right, row, mx, my) ? HOVER : INK);
            // The line under the name is pressed as far as the region is known.
            String count = "" + listed(p, c).size();
            int line = end - x - font.width(count) - 5;
            g.text(font, count, end - font.width(count), ly + 11, SOFT, false);
            if (!region) {
                hint(g, c.eco() == Guide.EVERYWHERE ? "night" : "water", right + 10, ly + 2, 16, SOFT);
                continue;
            }
            Pencil.rule(g, c.eco(), x, ly + 13, line, FAINT);
            if (n > 0) Pencil.rule(g, c.eco(), x, ly + 13, Math.max(4, line * c.percent(p) / 100), INK);
        }
        bar(g, right + text - 1, y0, fit * row - 3, open.size(), fit, scroll, at -> scroll = at);
    }

    private int tally(GuiGraphicsExtractor g, String icon, String what, long n, int x, int y) {
        Component words = Component.translatable("elysium_guide.tally." + what + (n == 1 ? ".one" : ""), n);
        hint(g, icon, x, y, 16, INK);
        fitted(g, words.getString(), x + 21, y + 5, text - 21, INK);
        return y + 17;
    }

    /** Everything recorded anywhere: plants on the left, animals on the right. Typing narrows both. */
    private void records(GuiGraphicsExtractor g, Progress p, int left, int right, int top, int mx, int my) {
        List<Guide.Species> plants = new ArrayList<>(), animals = new ArrayList<>();
        String wanted = find.toLowerCase(Locale.ROOT).strip();
        p.species().forEach((id, eco) -> {
            Guide.Species s = species(id, eco);
            Guide.Chapter in = Guide.CHAPTERS.get(eco);
            if ((s.name() + "\n" + s.latin() + "\n" + (in == null ? "" : in.title())).toLowerCase(Locale.ROOT).contains(wanted)) (s.animal() ? animals : plants).add(s);
        });
        plants.sort(Comparator.comparing(Guide.Species::name));
        animals.sort(Comparator.comparing(Guide.Species::name));
        above(g, find.isEmpty() ? Component.translatable("elysium_guide.records") : Component.translatable("elysium_guide.find", find + "_"));
        heading(g, Component.translatable("elysium_guide.records.plants").getString(), "" + plants.size(), 0, 0, left, top);
        heading(g, Component.translatable("elysium_guide.records.animals").getString(), "" + animals.size(), 0, 0, right, top);
        int y = top + 17, fit = (bottom() - y) / ROW;
        plantScroll = Math.max(0, Math.min(plantScroll, plants.size() - fit));
        animalScroll = Math.max(0, Math.min(animalScroll, animals.size() - fit));
        rows(g, p, plants, plantScroll, fit, left, y, mx, my);
        rows(g, p, animals, animalScroll, fit, right, y, mx, my);
        if (plants.isEmpty()) wrapped(g, Component.translatable(find.isEmpty() ? "elysium_guide.none.plants" : "elysium_guide.workshop.none"), left, y + 4, SOFT, 6);
        if (animals.isEmpty()) wrapped(g, Component.translatable(find.isEmpty() ? "elysium_guide.none.animals" : "elysium_guide.workshop.none"), right, y + 4, SOFT, 6);
        bar(g, left + text - 1, y, fit * ROW - 2, plants.size(), fit, plantScroll, at -> plantScroll = at);
        bar(g, right + text - 1, y, fit * ROW - 2, animals.size(), fit, animalScroll, at -> animalScroll = at);
        if (!find.isEmpty()) back(g, Component.translatable("elysium_guide.find.clear"), left, mx, my, () -> find = "");
        else {
            back(g, Component.translatable("elysium_guide.back"), left, mx, my, this::contentsPage);
            foot(g, Component.translatable("elysium_guide.find.type"), right);
        }
    }

    private void rows(GuiGraphicsExtractor g, Progress p, List<Guide.Species> all, int from, int fit, int x, int y, int mx, int my) {
        for (int i = 0; i < fit && i + from < all.size(); i++) {
            Guide.Species s = all.get(i + from);
            int eco = p.species().get(s.id());
            entry(g, p, s, x, y + i * ROW, text - (all.size() > fit ? 7 : 0), mx, my, () -> {
                chapter(home(s, eco));
                open(s);
                fromRecords = true;
            });
        }
    }

    private static void open(Guide.Species s) {
        if (animals != s.animal()) listScroll = 0;
        animals = s.animal();            // so the way back leads to the list it is in
        species = s.id();
        textScroll = 0;
        Unread.read(s.id());
    }

    private void spread(GuiGraphicsExtractor g, Progress p, Guide.Chapter c, int left, int right, int top, int mx, int my) {
        List<Guide.Species> all = listed(p, c);
        Guide.Species shown = all.stream().filter(s -> s.id().equals(species)).findFirst().orElse(null);
        if (shown != null) {
            page(g, p, shown, left, right, top, mx, my);
            int at = all.indexOf(shown);
            turns(at == 0 ? null : () -> open(all.get(at - 1)), at == all.size() - 1 ? null : () -> open(all.get(at + 1)));
            back(g, Component.translatable(fromRecords ? "elysium_guide.records" : "elysium_guide.list"), left, mx, my, () -> { species = null; if (fromRecords) chapter = RECORDS; });
            return;
        }
        boolean region = c.eco() > 0;
        heading(g, c.title(), "", region ? c.percent(p) : 0, region ? 100 : 0, left, top);
        int y = rewards(g, p, c, left, top + 20, mx, my);
        Component words = Component.literal(c.text());
        if (Photos.region(c.eco()) != null) {
            // The view is as tall as its shape allows, or less where the words need the room.
            int lines = font.split(words, text).size(), h = Math.max(46, Math.min((text - 8) / 2, bottom() - y - 13 - lines * 9));
            photo(g, "region_" + c.eco(), Photos.region(c.eco()), left + 4, y, text - 8, h, Photos.REGION_W, Photos.REGION_H, 0);
            y += h + 9;
        }
        wrapped(g, words, left, y, INK, (bottom() - 2 - y) / 9);

        index(g, p, c, right, top, mx, my);
        List<Guide.Chapter> open = chapters(p);
        int at = open.stream().map(Guide.Chapter::eco).toList().indexOf(c.eco());
        if (at >= 0) turns(at == 0 ? null : () -> chapter(open.get(at - 1).eco()), at == open.size() - 1 ? null : () -> chapter(open.get(at + 1).eco()));
        back(g, Component.translatable("elysium_guide.back"), left, mx, my, this::contentsPage);
    }

    /** What the chapter gives, hung on the heading's line where it is earned. Until the line is dark that far, only an outline. */
    private int rewards(GuiGraphicsExtractor g, Progress p, Guide.Chapter c, int x, int y, int mx, int my) {
        List<Guide.Reward> all = Guide.rewards(c.eco());
        if (all.isEmpty()) return y;
        int have = c.percent(p);
        for (Guide.Reward r : all) {
            boolean earned = have >= r.percent();
            int end = x + text * r.percent() / 100, at = end - 19;
            Pencil.down(g, c.eco() + r.percent(), end - 10, y - 9, 8, earned ? INK : FAINT);
            Pencil.frame(g, c.eco() + r.percent(), at, y, 19, 19, earned ? INK : FAINT);
            if (!earned) {
                for (Identifier part : r.sketch()) g.blit(RenderPipelines.GUI_TEXTURED, part, at + 2, y + 2, 0, 0, 16, 16, 16, 16, SHADE);
                continue;
            }
            ItemStack item = r.item().get();
            g.item(item, at + 2, y + 2);
            if (over(at, y, 19, 20, mx, my)) g.setTooltipForNextFrame(font, item.getHoverName(), mx, my);
        }
        return y + 27;
    }

    /** One line of what a chapter still misses: where to look, then the shapes of up to a line's worth of species found there. */
    private record Gap(String where, List<Mark> marks) {}

    /** The shape of a species still missing, and whether it is away for the season. */
    private record Mark(String shape, boolean away) {}

    private List<Gap> gaps(Progress p, Guide.Chapter c) {
        java.util.Map<String, List<Mark>> by = new java.util.TreeMap<>();
        int term = Almanac.term(minecraft.level);
        for (Guide.Species s : c.species())
            if (s.animal() == animals && !p.species().containsKey(s.id())) by.computeIfAbsent(Locals.where(s), k -> new ArrayList<>()).add(new Mark(Locals.shape(s), Locals.away(s.id(), term)));
        List<Gap> out = new ArrayList<>();
        int wide = Math.max(1, (text - 30) / 16);
        by.forEach((where, marks) -> {
            marks.sort(Comparator.comparing(Mark::away).thenComparingInt(m -> Study.ICONS.indexOf(m.shape())));
            for (int i = 0; i < marks.size(); i += wide) out.add(new Gap(i == 0 ? where : "", marks.subList(i, Math.min(marks.size(), i + wide))));
        });
        return out;
    }
    private static final int SHADE = 0x70503a20;      // pencil, over the drawing of something not seen yet

    /** Drawn without words: working out what a mark stands for is part of the search. */
    private void gap(GuiGraphicsExtractor g, Gap gap, int x, int y) {
        if (!gap.where().isEmpty()) hint(g, gap.where(), x - 1, y - 1, 16, SOFT);
        for (int i = 0; i < gap.marks().size(); i++) hint(g, gap.marks().get(i).shape(), x + 19 + i * 16, y - 1, 16, gap.marks().get(i).away() ? AWAY : FAINT);
    }

    /** What has been recorded in a chapter, its plants or its animals, whether or not the region's own list names them. */
    private void index(GuiGraphicsExtractor g, Progress p, Guide.Chapter c, int x, int y, int mx, int my) {
        if (c.eco() == Guide.EVERYWHERE) animals = true;
        List<Guide.Species> all = listed(p, c), these = all.stream().filter(s -> s.animal() == animals).toList();
        int half = text / 2 - 4;
        int beasts = (int) all.stream().filter(Guide.Species::animal).count();
        if (c.eco() == Guide.EVERYWHERE) tab(g, true, beasts, x, y, text, mx, my);          // never holds a plant
        else {
            tab(g, false, all.size() - beasts, x, y, half, mx, my);
            tab(g, true, beasts, x + text - half, y, half, mx, my);
        }
        y += 17;
        if (these.isEmpty()) {
            wrapped(g, Component.translatable(animals ? "elysium_guide.none.animals" : "elysium_guide.none.plants"), x, y + 4, SOFT, 6);
            y += 4 * ROW;
        }
        List<Gap> gaps = gaps(p, c);
        int fit = (bottom() + 2 - y) / ROW, rows = these.size() + gaps.size();
        listScroll = Math.max(0, Math.min(listScroll, rows - fit));
        int w = text - (rows > fit ? 7 : 0);
        for (int i = 0; i < fit && i + listScroll < rows; i++) {
            int ly = y + i * ROW;
            if (i + listScroll >= these.size()) {
                gap(g, gaps.get(i + listScroll - these.size()), x, ly);
                continue;
            }
            Guide.Species s = these.get(i + listScroll);
            entry(g, p, s, x, ly, w, mx, my, () -> open(s));
        }
        bar(g, x + text - 1, y, fit * ROW - 2, rows, fit, listScroll, at -> listScroll = at);
    }

    /** One of the two headings of a chapter's list; the one not shown is faint. */
    private void tab(GuiGraphicsExtractor g, boolean kind, int count, int x, int y, int w, int mx, int my) {
        boolean shown = animals == kind;
        String number = "" + count;
        int ink = shown ? INK : over(x, y - 2, w, 15, mx, my) ? HOVER : SOFT;
        if (!shown) links.add(new Link(x, y - 1, w, 14, () -> { animals = kind; listScroll = 0; }));
        fitted(g, Component.translatable(kind ? "elysium_guide.records.animals" : "elysium_guide.records.plants"), x, y, w - font.width(number) - 4, ink);
        g.text(font, number, x + w - font.width(number), y, ink, false);
        Pencil.rule(g, kind ? 11 : 7, x, y + 11, w, shown ? INK : FAINT);
    }

    /** One species in a list: its photograph, its name, and for an animal a dot for each thing to be learned of it. */
    private void entry(GuiGraphicsExtractor g, Progress p, Guide.Species s, int x, int y, int w, int mx, int my, Runnable go) {
        row(g, x, y, w, ROW, mx, my, go);
        thumb(g, Photos.get(p.id(), s.id()), x + 1, y + 1, 12, 12, 192, 192);
        if (Unread.has(s.id())) Pencil.dot(g, s.id().hashCode(), x + 11, y - 1, NEW);
        Study study = Study.of(s);
        int end = x + w, missing = 0;
        for (int part : new int[]{Study.DOING, Study.WHEN, Study.WHERE}) {
            if ((study.parts() & part) == 0) continue;
            boolean have = (p.parts(s.id()) & part) != 0;
            if (!have) missing++;
            Pencil.dot(g, s.id().hashCode() + part, end -= 5, y + 6, have ? INK : FAINT);
        }
        boolean over = over(x, y, w, ROW, mx, my);
        if (over && missing > 0 && mx >= end) g.setTooltipForNextFrame(font, Component.translatable("elysium_guide.more"), mx, my);
        fitted(g, s.name(), x + 18, y + 4, end - x - 21, over ? HOVER : INK);
    }

    private static boolean over(int x, int y, int w, int h, int mx, int my) { return mx >= x && mx < x + w && my >= y && my < y + h; }

    /** A line of a list, clickable along its whole length and shaded under the pointer. */
    void row(GuiGraphicsExtractor g, int x, int y, int w, int h, int mx, int my, Runnable go) {
        links.add(new Link(x, y + 1, w, h - 1, go));
        if (over(x, y, w, h, mx, my)) g.fill(x - 2, y - 1, x + w, y + h - 1, 0x24784020);
    }

    /** A small print of a photograph, or the pencilled space for one. */
    private void thumb(GuiGraphicsExtractor g, Identifier photo, int x, int y, int w, int h, int tw, int th) {
        if (photo == null) { Pencil.frame(g, x + y, x, y, w, h, FAINT); return; }
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0xfff8efd8);
        g.blit(RenderPipelines.GUI_TEXTURED, photo, x, y, 0, 0, w, h, tw, th, tw, th, PRINT);
    }

    private static final int PRINT = 0xfffff4e0;      // the warmth of the paper, laid over a photograph

    /** A species over both pages: pictures on the left, and on the right what is known of it, here and everywhere. */
    private void page(GuiGraphicsExtractor g, Progress p, Guide.Species s, int x, int right, int y, int mx, int my) {
        fitted(g, s.name(), x, y, text - 20, INK);
        fitted(g, Component.literal(s.latin()).withStyle(ChatFormatting.ITALIC), x, y + 10, text - 20, SOFT);
        hint(g, Locals.shape(s), x + text - 17, y + 1, 16, SOFT);
        Pencil.rule(g, s.id().hashCode(), x - 1, y + 21, text + 2, SOFT);

        // Under the photograph: the ring of the year, and the items the animal takes an interest in. What they mean is for the player to find out.
        double[] year = Locals.year(s.id());
        List<ItemStack> gifts = gifts(s);
        int row = year == null && gifts.isEmpty() ? 0 : 34, from = y + 29, size = Math.min(160, Math.min(text - 40, bottom() - from - row - 4));
        photo(g, s.id(), Photos.get(p.id(), s.id()), x + (text - size) / 2, from, size, size, 192, 192, s.id().hashCode());
        if (s.animal()) hints(g, p, s, x, from - 2, size + 8, mx, my);
        int wide = (year == null ? 0 : 38) + gifts.size() * 23 - (gifts.isEmpty() ? 6 : 3), at = x + (text - wide) / 2, line = from + size + 20;
        if (year != null) {
            Wheel.draw(g, year, Almanac.term(minecraft.level), at + 15, line, 14);
            at += 38;
        }
        for (ItemStack gift : gifts) {
            Pencil.frame(g, s.id().hashCode() + at, at, line - 10, 20, 20, FAINT);
            g.item(gift, at + 2, line - 8);
            at += 23;
        }

        Study study = Study.of(s);
        var here = Component.literal(study.bio(s.text(), p.parts(s.id())));
        if (gifts.isEmpty() && !study.hint().isEmpty())
            here.append(Component.literal(" " + study.hint()).withStyle(st -> st.withItalic(true).withColor(SOFT & 0xffffff)));
        article(g, Articles.of(s), here, right, y);
    }

    private static List<ItemStack> gifts(Guide.Species s) {
        if (!s.animal()) return List.of();
        return Guide.GIFTS.getOrDefault(s.entity(), List.of()).stream()
                .flatMap(id -> BuiltInRegistries.ITEM.getOptional(Identifier.parse(id)).stream()).map(ItemStack::new).limit(4).toList();
    }

    /** The lines of an article, then what there is to say of this region. */
    private List<FormattedCharSequence> lines(String article, Component here, int width) {
        List<FormattedCharSequence> out = new ArrayList<>();
        if (!article.isEmpty()) {
            out.addAll(font.split(Component.literal(article.replace("\n", "\n\n")), width));
            out.add(FormattedCharSequence.EMPTY);
        }
        out.addAll(font.split(here, width));
        return out;
    }

    /** Words down a whole page: in the smaller size if they need it, with the lines set wider where there is room, and scrolled where there is none. */
    private void article(GuiGraphicsExtractor g, String article, Component here, int x, int y) {
        int room = bottom() - y, step = 9;
        List<FormattedCharSequence> lines = lines(article, here, text);
        float k = 1;
        if (lines.size() * step > room) {
            k = small();
            lines = lines(article, here, (int) (text / k));
            if (lines.size() * step * k > room) lines = lines(article, here, (int) ((text - 7) / k));
            step = Math.max(9, Math.min(12, (int) (room / k / lines.size())));
        }
        int fit = (int) (room / (step * k));
        textScroll = Math.max(0, Math.min(textScroll, lines.size() - fit));
        bar(g, x + text - 1, y, room - 2, lines.size(), fit, textScroll, at -> textScroll = at);
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(k, k);
        for (int i = 0; i < fit && i + textScroll < lines.size(); i++)
            g.text(font, lines.get(i + textScroll), 0, i * step, INK, false);
        g.pose().popMatrix();
    }

    /** Small drawings beside the photograph: faint for a part of the bio still to be found out, dark for one already there. */
    private void hints(GuiGraphicsExtractor g, Progress p, Guide.Species s, int x, int y, int tall, int mx, int my) {
        Study study = Study.of(s);
        List<Integer> parts = Study.order(study).stream().filter(part -> part >= Study.ALSO ? (p.parts(s.id()) & part) != 0 : (study.parts() & part) != 0).toList();
        // The other plants it feeds on stand on the left of the photograph.
        column(g, p, s, parts.stream().filter(part -> part < Study.ALSO).toList(), x + text - 16, y, tall, mx, my);
        column(g, p, s, parts.stream().filter(part -> part >= Study.ALSO).toList(), x - 2, y, tall, mx, my);
    }

    private void column(GuiGraphicsExtractor g, Progress p, Guide.Species s, List<Integer> parts, int x, int y, int tall, int mx, int my) {
        Study study = Study.of(s);
        int step = Math.min(20, tall / Math.max(1, parts.stream().mapToInt(part -> study.icons(part).size()).sum()));
        for (int part : parts) {
            boolean have = (p.parts(s.id()) & part) != 0;
            for (String icon : study.icons(part)) {
                hint(g, icon, x, y, 16, have ? INK : FAINT);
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

    /** A print stuck to the page, a little crooked by its own seed (0: straight). A box flatter than the picture shows its middle. */
    private void photo(GuiGraphicsExtractor g, String key, Identifier id, int x, int y, int w, int h, int tw, int th, int seed) {
        g.pose().pushMatrix();
        g.pose().translate(x + w / 2f, y + h / 2f);
        if (seed != 0 && id != null) g.pose().rotate((float) Math.toRadians(new java.util.Random(seed).nextDouble(-1.6, 1.6)));
        g.pose().translate(-w / 2f, -h / 2f);
        if (id != null) {
            g.fill(-2, -2, w + 5, h + 5, 0x30402810);
            g.fill(-3, -3, w + 3, h + 3, 0xfff8efd8);
            int shown = Math.min(th, tw * h / w);
            g.blit(RenderPipelines.GUI_TEXTURED, id, 0, 0, 0, (th - shown) / 2f, w, h, tw, shown, tw, th, PRINT);
            Pencil.frame(g, key.hashCode(), -3, -3, w + 6, h + 6, SOFT);
        } else {
            g.fill(0, 0, w, h, 0x18402810);
            Pencil.frame(g, key.hashCode(), 0, 0, w, h, FAINT);
            // A plant is photographed by itself; an animal's picture is the player's to take, so it says how.
            Component none = h > 70 && species(key, 0).animal()
                    ? Component.translatable("elysium_guide.nophoto.how", ElysiumGuideClient.PHOTO.getTranslatedKeyMessage()) : Component.translatable("elysium_guide.nophoto");
            List<FormattedCharSequence> lines = font.split(none, w - 10);
            for (int i = 0; i < lines.size(); i++) g.text(font, lines.get(i), (w - font.width(lines.get(i))) / 2, h / 2 - lines.size() * 9 / 2 + i * 9, SOFT, false);
        }
        g.pose().popMatrix();
    }

    // ---- words

    /** The smaller size of text, in whole screen pixels where it can be. */
    float small() {
        int scale = minecraft.getWindow().getGuiScale();
        return Math.max(0.66f, (scale - 1f) / scale);
    }

    /** Wrapped text. A passage too long for its space is set smaller, in whole screen pixels where it can be. */
    void wrapped(GuiGraphicsExtractor g, Component words, int x, int y, int colour, int maxLines) {
        List<FormattedCharSequence> lines = font.split(words, text);
        float k = 1;
        if (lines.size() > maxLines) {
            k = small();
            lines = font.split(words, (int) (text / k));
        }
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(k, k);
        for (int i = 0; i < lines.size() && i * 9 * k < maxLines * 9; i++) g.text(font, lines.get(i), 0, i * 9, colour, false);
        g.pose().popMatrix();
    }

    /** One line, set smaller if it is too long for its room, and cut short only if that is not enough. */
    void fitted(GuiGraphicsExtractor g, Component words, int x, int y, int room, int colour) {
        if (font.width(words) <= room) { g.text(font, words, x, y, colour, false); return; }
        float k = small();
        Component cut = font.width(words) * k <= room ? words : Component.literal(clip(words.getString(), (int) (room / k))).withStyle(words.getStyle());
        g.pose().pushMatrix();
        g.pose().translate(x, y + 4 - 4 * k);
        g.pose().scale(k, k);
        g.text(font, cut, 0, 0, colour, false);
        g.pose().popMatrix();
    }

    void fitted(GuiGraphicsExtractor g, String words, int x, int y, int room, int colour) { fitted(g, Component.literal(words), x, y, room, colour); }

    void link(GuiGraphicsExtractor g, String label, int x, int y, int mx, int my, Runnable go) {
        Link l = new Link(x, y, font.width(label), 10, go);
        links.add(l);
        g.text(font, label, x, y, l.has(mx, my) ? HOVER : INK, false);
    }

    private String clip(String s, int w) {
        return font.width(s) <= w ? s : font.plainSubstrByWidth(s, w - font.width("…")) + "…";
    }

    // ---- hands

    private boolean go(Runnable to) {
        if (to == null) return false;
        to.run();
        minecraft.player.playSound(SoundEvents.BOOK_PAGE_TURN, 1, 1);
        return true;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean twice) {
        if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT || event.button() == 3) return go(up);
        if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) return super.mouseClicked(event, twice);
        for (Bar b : bars) {
            if (Math.abs(event.x() - b.x()) <= 4 && event.y() >= b.y() && event.y() < b.y() + b.h()) {
                (held = b).to(event.y());
                return true;
            }
        }
        for (Link l : links) if (l.has(event.x(), event.y())) return go(l.go());
        return super.mouseClicked(event, twice);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (held == null) return super.mouseDragged(event, dx, dy);
        held.to(event.y());
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        held = null;
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        scrolled(-(int) Math.signum(dy), x < width / 2.0);
        return true;
    }

    private void scrolled(int by, boolean leftPage) {
        if (chapter == WORKSHOP) workshop.scrolled(by);
        else if (chapter == 0) scroll += by;
        else if (species != null) textScroll += by * 3;
        else if (chapter != RECORDS) listScroll += by * 2;
        else if (leftPage) plantScroll += by * 2;
        else animalScroll += by * 2;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        switch (event.key()) {
            case InputConstants.KEY_LEFT, InputConstants.KEY_PAGEUP -> { return go(before); }
            case InputConstants.KEY_RIGHT, InputConstants.KEY_PAGEDOWN -> { return go(after); }
            case InputConstants.KEY_UP, InputConstants.KEY_DOWN -> {
                scrolled(event.key() == InputConstants.KEY_UP ? -1 : 1, minecraft.mouseHandler.xpos() < minecraft.getWindow().getScreenWidth() / 2.0);
                return true;
            }
            case InputConstants.KEY_BACKSPACE -> {
                if (chapter == WORKSHOP && workshop.type("")) return true;
                if (chapter != RECORDS || find.isEmpty()) return go(up);
                find = find.substring(0, find.offsetByCodePoints(find.length(), -1));
                return true;
            }
            default -> { return super.keyPressed(event); }
        }
    }

    /** Typing on the spread of all records, or on the contents, looks a species up by name. */
    @Override
    public boolean charTyped(CharacterEvent event) {
        if (chapter == WORKSHOP && event.isAllowedChatCharacter() && workshop.type(event.codepointAsString())) return true;
        if (chapter != RECORDS && chapter != 0 || !event.isAllowedChatCharacter() || find.length() > 30) return super.charTyped(event);
        if (chapter == 0) { chapter = RECORDS; find = ""; }
        find += event.codepointAsString();
        plantScroll = animalScroll = 0;
        return true;
    }
}
