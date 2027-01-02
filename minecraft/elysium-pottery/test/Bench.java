import dev.elysium.pottery.ElysiumPottery;
import dev.elysium.pottery.PotEntity;
import dev.elysium.pottery.clay.Pot;
import dev.elysium.pottery.client.ThrowScreen;
import java.util.*;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import dev.elysium.pottery.clay.Strap;
import dev.elysium.pottery.clay.Throwing;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.*;

/** Sets each scene, looks at it, photographs it. */
public class Bench implements ClientModInitializer {
    static final BlockPos O = new BlockPos(0, 64, 0);
    final Deque<Runnable> steps = new ArrayDeque<>();
    final Minecraft mc = Minecraft.getInstance();
    boolean asked; int wait;
    long frames0, nanos0, until;

    public void onInitializeClient() { ClientTickEvents.END_CLIENT_TICK.register(m -> { try { tick(); } catch (Throwable t) { say("FAIL " + t); t.printStackTrace(); Minecraft.getInstance().stop(); } }); }
    static void say(String s) { System.out.println("[bench] " + s); }

    void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (!asked) {
            if (!(mc.gui.screen() instanceof TitleScreen title)) return;
            asked = true;
            mc.createWorldOpenFlows().createFreshLevel("bench", new LevelSettings("bench", GameType.CREATIVE, new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false), true, WorldDataConfiguration.DEFAULT),
                new WorldOptions(1, false, false), l -> l.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), title);
            plan();
            wait = 60;
            return;
        }
        if (mc.player == null || mc.getSingleplayerServer() == null || wait-- > 0 || Counter.n < until) return;
        if (steps.isEmpty()) { say("DONE"); mc.stop(); asked = true; wait = 1000; return; }
        wait = 0;
        if (even <= 0) { steps.poll().run(); return; }
        if (steps.peek() instanceof Film && Counter.n == last) return;              // not drawn yet
        do steps.poll().run(); while (wait == 0 && !steps.isEmpty() && !(steps.peek() instanceof Film));
    }

    void then(int after, Runnable r) { steps.add(() -> { r.run(); wait = after; }); }
    ServerPlayer me() { return Minecraft.getInstance().getSingleplayerServer().getPlayerList().getPlayers().getFirst(); }
    void server(int after, java.util.function.Consumer<ServerLevel> r) { then(after, () -> { var s = Minecraft.getInstance().getSingleplayerServer(); s.executeBlocking(() -> r.accept(me().level())); }); }
    void command(String c) { var s = Minecraft.getInstance().getSingleplayerServer(); s.executeBlocking(() -> s.getCommands().performPrefixedCommand(s.createCommandSourceStack().withSuppressedOutput(), c)); }
    /** Stand with the eyes here, looking at that. */
    void eye(double x, double y, double z, double tx, double ty, double tz) {
        then(14, () -> {
            double dx = tx - x, dy = ty - y, dz = tz - z;
            command(String.format(Locale.ROOT, "tp @a %.3f %.3f %.3f %.2f %.2f", x, y - 1.62, z, Math.toDegrees(Math.atan2(-dx, dz)), -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)))));
            Minecraft.getInstance().options.fov().set(45);
            until = Counter.n + 24;                       // a shader gathers light over many frames
        });
    }
    void shot(String name) { then(3, () -> Screenshot.grab(Minecraft.getInstance().gameDirectory, name + ".png", Minecraft.getInstance().gameRenderer.mainRenderTarget(), 1, m -> {})); }
    void hud(boolean on) { then(1, () -> { try { var f = net.minecraft.client.gui.Hud.class.getDeclaredField("isHidden"); f.setAccessible(true); f.setBoolean(Minecraft.getInstance().gui.hud, !on); } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); } }); }

    static ItemStack item(Pot p, ItemStack in) {
        ItemStack s = new ItemStack(ElysiumPottery.POT_ITEM);
        s.set(ElysiumPottery.POT, p);
        if (!in.isEmpty()) s.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(in)));
        return s;
    }
    static void put(ServerLevel l, BlockPos at, Pot p, float x, float z, float turn, ItemStack in) {
        l.setBlockAndUpdate(at, ElysiumPottery.POT_BLOCK.defaultBlockState());
        PotEntity e = (PotEntity) l.getBlockEntity(at);
        e.applyComponentsFromItemStack(item(p, in));
        e.stand(x, z, turn);
    }
    private static List<Pot> shown;
    static List<Pot> show() { return shown != null ? shown : (shown = Sheet.show(2).stream().map(c -> (Pot) c[1]).toList()); }

    void room(ServerLevel l) {
        for (int x = -6; x <= 6; x++) for (int z = -3; z <= 7; z++) for (int y = -1; y <= 5; y++)
            l.setBlockAndUpdate(O.offset(x, y, z), (y < 0 ? Blocks.SPRUCE_PLANKS : z == -3 ? Blocks.PACKED_MUD : Blocks.AIR).defaultBlockState());
    }

    void plan() {
        hud(false);
        then(1, () -> { command("gamerule advance_time false"); command("gamerule advance_weather false"); command("time set 5000"); command("gamemode creative @a"); command("attribute @p minecraft:gravity base set 0"); });
        then(1, () -> me().getAbilities().flying = true);
        then(5, () -> { Minecraft.getInstance().player.getAbilities().flying = true; Minecraft.getInstance().player.onUpdateAbilities(); });
        for (String s : System.getProperty("bench").split(",")) { server(20, this::room); switch (s) {
            case "look" -> {
                server(20, l -> { List<Pot> all = show(); for (int i = 0; i < 12; i++) {
                    BlockPos at = O.offset(i % 6 - 2, i < 6 ? 0 : 1, i < 6 ? 0 : -1);
                    if (i >= 6) l.setBlockAndUpdate(at.below(), Blocks.STRIPPED_SPRUCE_WOOD.defaultBlockState());
                    Pot p = all.get(i); put(l, at, p, 0, 0, !p.form().handles().isEmpty() ? -60 : 20 + (p.coats().size() > 1 ? 360 * p.coats().get(1).angle() - 90 : 0), ItemStack.EMPTY); } });
                eye(.5, 67, 5.6, .5, 64.9, -.4); shot("look");
                eye(-1, 65.5, 1.9, -.9, 64.25, .5); shot("look-close");
                eye(2.4, 66.2, 1, 2.6, 65.45, -.5); shot("look-close2");
            }
            case "seeds" -> {
                // the same three recipes, six times each: only the seed and the throwing differ
                server(20, l -> { var F = dev.elysium.pottery.clay.Forms.values(); String[][] g = {{"hare", "jun"}, {"white", "copper"}, {"honey", "cobalt"}};
                    for (int row = 0; row < 3; row++) for (int i = 0; i < 7; i++) {
                        BlockPos at = O.offset(i - 3, row, -row);
                        for (int y = 0; y < row; y++) l.setBlockAndUpdate(at.below(y + 1), Blocks.STRIPPED_SPRUCE_WOOD.defaultBlockState());
                        Random r = new Random(40 + row * 10 + i);
                        var form = new dev.elysium.pottery.clay.Forms[]{dev.elysium.pottery.clay.Forms.TEA_BOWL, dev.elysium.pottery.clay.Forms.JAR, dev.elysium.pottery.clay.Forms.VASE}[row];
                        put(l, at, Sheet.pot(form, 0, dev.elysium.pottery.clay.Clay.BUFF, r.nextLong(), List.of(Sheet.dip(g[row][0], .84, .04, .2, true), Sheet.dip(g[row][1], .42, .07, .25, false)), .85, .2, .1), 0, 0, 20, ItemStack.EMPTY);
                    } });
                eye(.5, 68.1, 6.1, .5, 65.3, -.9); shot("seeds");
            }
            case "table" -> {
                server(20, l -> { List<Pot> all = show();
                    for (int x = -1; x <= 1; x++) for (int z = 0; z <= 1; z++) l.setBlockAndUpdate(O.offset(x, 0, z), Blocks.SPRUCE_SLAB.defaultBlockState().setValue(net.minecraft.world.level.block.SlabBlock.TYPE, net.minecraft.world.level.block.state.properties.SlabType.TOP));
                    ItemStack[] food = {new ItemStack(Items.RABBIT_STEW), new ItemStack(Items.BEETROOT_SOUP), new ItemStack(Items.MUSHROOM_STEW), new ItemStack(Items.HONEY_BOTTLE, 16),
                        net.minecraft.world.item.alchemy.PotionContents.createItemStack(Items.POTION, net.minecraft.world.item.alchemy.Potions.HEALING), new ItemStack(Items.MILK_BUCKET)};
                    int[] which = {3, 1, 2, 4, 0, 5};
                    for (int i = 0; i < 6; i++) put(l, O.offset(i % 3 - 1, 1, i / 3), all.get(which[i]), 0, 0, which[i] == 1 ? 120 : 200 + 30 * i, food[i]); });
                eye(.5, 67.2, 3.1, .5, 65.1, .9); shot("table");
                eye(.5, 66.7, 2.2, .5, 65.1, .9); shot("table-close");
            }
            case "hand" -> {
                hud(true);
                for (int k : new int[]{1, 4, 6}) { server(25, l -> me().setItemInHand(InteractionHand.MAIN_HAND, item(show().get(k), k == 4 ? new ItemStack(Items.HONEY_BOTTLE, 16) : ItemStack.EMPTY))); eye(.5, 65.62, 6, .5, 65, -3); shot("hand-" + k); }
                then(8, () -> Minecraft.getInstance().options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT)); shot("hand-third");
                then(2, () -> Minecraft.getInstance().options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON));
                hud(false);
            }
            case "slots" -> {
                server(10, l -> { List<Pot> all = show(); for (int i = 0; i < 12; i++) me().getInventory().setItem(i < 9 ? i : i + 9, item(all.get(i), ItemStack.EMPTY)); me().getInventory().setItem(22, new ItemStack(ElysiumPottery.WHEEL)); me().getInventory().setItem(23, new ItemStack(ElysiumPottery.POT_ITEM)); });
                hud(true); shot("hotbar");
                then(10, () -> Minecraft.getInstance().setScreenAndShow(new InventoryScreen(Minecraft.getInstance().player))); shot("slots");
                then(5, () -> Minecraft.getInstance().gui.setScreen(null)); hud(false);
                server(1, l -> me().getInventory().clearContent());
            }
            case "throw" -> throwing();
            case "fill" -> new Uses(this).fill();
            case "menu" -> new Uses(this).menu();
            case "glaze" -> new Uses(this).glaze();
            case "firing" -> new Uses(this).film();
            case "kiln" -> new Uses(this).kiln();
            case "canyon" -> new Uses(this).canyon();
            case "mix" -> new Uses(this).mix();
            case "paint" -> new Uses(this).paint();
            case "shelf" -> {
                eye(.5, 66.5, 5.5, .5, 66, -2);
                measure("empty");
                server(20, l -> { Random r = new Random(7); var forms = dev.elysium.pottery.clay.Forms.values(); var glazes = new ArrayList<>(Sheet.G.keySet());
                    for (int y = 0; y < 5; y++) for (int x = -6; x <= 6; x++) for (int z = -2; z <= 0; z++) {
                        var clay = dev.elysium.pottery.clay.Clay.values();
                        Pot p = Sheet.pot(forms[r.nextInt(forms.length)], r.nextInt(3), clay[r.nextInt(clay.length)], r.nextLong(), List.of(Sheet.dip(glazes.get(r.nextInt(glazes.size())), .8, .1, r.nextDouble(), true)), .5 + r.nextDouble() * .5, r.nextDouble(), 0);
                        put(l, O.offset(x, y, z), p, 0, 0, r.nextInt(360), ItemStack.EMPTY); } });
                then(60, () -> {}); shot("shelf"); measure("195 pots");
                server(20, l -> { for (int y = 0; y < 5; y++) for (int x = -6; x <= 6; x++) for (int z = -2; z <= 0; z++) l.setBlockAndUpdate(O.offset(x, y, z), Blocks.DECORATED_POT.defaultBlockState()); });
                then(40, () -> {}); measure("195 vanilla decorated pots");
            }
            default -> say("no scene " + s);
        } }
    }

    void measure(String what) {
        then(120, () -> { frames0 = frames(); nanos0 = System.nanoTime(); cpu0 = cpu(); });
        then(1, () -> say(String.format("%s: %.1f ms a frame, %.1f of it work of the game's own thread", what, (System.nanoTime() - nanos0) / 1e6 / (frames() - frames0), (cpu() - cpu0) / 1e6 / (frames() - frames0))));
    }
    long cpu0;
    static long cpu() { return java.lang.management.ManagementFactory.getThreadMXBean().getCurrentThreadCpuTime(); }
    long frames() { return Counter.n; }

    /** Clicks on the bench beside the wheel, this far from the left end and the top of one of its boards. */
    static void tool(double x, double y, boolean right) { var s = Minecraft.getInstance().gui.screen(); var e = new MouseButtonEvent((right ? Math.max(s.width - 174, s.width / 2 + 40) : 0) + x, s.height - 43 + y, new MouseButtonInfo(0, 0)); s.mouseClicked(e, false); s.mouseReleased(e); }

    /** Hands as a potter would: [frames, x from, y from, x to, y to], in pixels out from the middle and up from the wheel. */
    interface Path { double[] at(double part, double[] start); }
    static ThrowScreen wheel() { return Minecraft.getInstance().gui.screen() instanceof ThrowScreen s ? s : null; }
    static Throwing clay() { return wheel().clay(); }
    static Strap strap() { return wheel().strap(); }
    static double[] to(double[] a, double x, double y, double f) { double e = Math.min(1, f * 1.25); e = e * e * (3 - 2 * e); return new double[]{a[0] + (x - a[0]) * e, a[1] + (y - a[1]) * e}; }
    int frame;
    double even;
    /** When it is filmed slower than it is played, each picture is still the same time after the last. */
    void pace() { if (even > 0 && wheel() != null) try { var f = ThrowScreen.class.getDeclaredField("drawn"); f.setAccessible(true); f.setLong(wheel(), net.minecraft.util.Util.getNanos() - (long) (even * 1e9)); } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); } }
    final class Film implements Runnable { public void run() { Screenshot.grab(Minecraft.getInstance().gameDirectory, String.format("clip-%03d.png", frame++), Minecraft.getInstance().gameRenderer.mainRenderTarget(), 1, q -> {}); pace(); last = Counter.n; } }
    long last;
    void film() { steps.add(new Film()); }
    void rest(int n) { if (Boolean.getBoolean("bench.brief")) n = Math.max(1, n / 6); for (int i = 0; i < n; i++) film(); }
    void click(int tool) { then(0, () -> { double[] q = wheel().tool(tool); wheel().mouseMoved(q[0], q[1]); }); rest(4); then(0, () -> { double[] q = wheel().tool(tool); var e = new MouseButtonEvent(q[0], q[1], new MouseButtonInfo(0, 0)); var s = wheel(); s.mouseClicked(e, false); if (wheel() != null) s.mouseReleased(e); }); }
    void move(int n, int button, java.util.function.Supplier<double[]> start, Path path) {
        double[][] a = new double[1][];
        for (int i = 0; i <= n; i++) { int at = i;
            then(0, () -> { var s = wheel(); if (s == null) return; if (at == 0) a[0] = start.get(); double[] p = path.at(at / (double) n, a[0].clone()); double t = frame * (even > 0 ? .2 : .37); p[0] += .22 * Math.sin(t) + .16 * Math.sin(t * 2.3 + 1); p[1] += .18 * Math.sin(t * 1.4 + 2); double[] q = s.onScreen((float) p[0], (float) p[1]);
                var e = new MouseButtonEvent(q[0], q[1], new MouseButtonInfo(button, 0));
                if (at == 0) { s.mouseMoved(q[0], q[1]); s.mouseClicked(e, false); } else s.mouseDragged(e, 0, 0);
                if (at == n) s.mouseReleased(e); });
            film(); }
    }
    void throwing() {
        server(30, l -> { l.setBlockAndUpdate(O, ElysiumPottery.WHEEL.defaultBlockState()); me().setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.CLAY_BALL, 64)); });
        eye(1.6, 65.9, 2.6, .5, 64.6, .5); shot("wheel-bare");
        for (int i = 0; i < 3; i++) then(8, () -> { var m = Minecraft.getInstance(); m.gameMode.useItemOn(m.player, InteractionHand.MAIN_HAND, new BlockHitResult(new Vec3(.5, 64.7, .5), Direction.UP, O, false)); });
        shot("wheel-clay");
        server(5, l -> me().setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY));
        then(10, () -> { var m = Minecraft.getInstance(); m.gameMode.useItemOn(m.player, InteractionHand.MAIN_HAND, new BlockHitResult(new Vec3(.5, 64.7, .5), Direction.UP, O, false)); say("screen " + m.gui.screen()); });
        // a potter: each move is where the hand starts and where it is at each part of the way
        then(4, () -> {});
        move(38, 0, () -> new double[]{clay().radius(.5f), clay().height() / 2}, (f, a) -> a);                                                     // centers
        shot("centered");
        double[] h0 = {0};
        move(30, 0, () -> { h0[0] = clay().height(); return new double[]{0, h0[0] - .2}; }, (f, a) -> new double[]{Math.max(0, f - .55) * 3.4, a[1] - (h0[0] - 1) * Math.min(1, f * 1.6) / 1.15});      // opens
        for (int p = 0; p < 5; p++) { double in = p == 4 ? .96 : 1; move(24, 0, () -> new double[]{clay().radius(.06f), .6}, (f, a) -> new double[]{a[0] * (1 - (1 - in) * f), .6 + f * (clay().height() - .5)}); }   // pulls
        shot("pulled");
        move(26, 0, () -> new double[]{clay().radius(.42f), clay().height() * .42}, (f, a) -> new double[]{a[0] + 1.15 * Math.min(1, f * 1.5), a[1]});     // belly
        move(20, 0, () -> new double[]{clay().radius(.86f), clay().height() * .84}, (f, a) -> new double[]{a[0] - .75 * Math.min(1, f * 1.5), a[1]});      // neck
        move(16, 0, () -> new double[]{clay().radius(1), clay().height() - .3}, (f, a) -> new double[]{a[0] + .55 * Math.min(1, f * 1.5), a[1]});          // lip
        click(7); rest(16);
        then(0, () -> even = 1 / 30.);
        click(4); rest(4);
        for (int k = 0; k < 6; k++) { move(24, 0, () -> new double[]{strap().x[0], strap().y[0] - 1.1}, (f, a) -> new double[]{a[0], a[1] - f * (strap().length() + .6)}); rest(3); }
        rest(8); shot("strap");
        move(40, 0, () -> new double[]{strap().x[0], strap().y[0] + .2}, (f, a) -> to(a, clay().radius(.84f), clay().height() * .84, f));
        rest(22);
        move(44, 0, () -> new double[]{strap().x[Strap.N - 1], strap().y[Strap.N - 1]}, (f, a) -> to(a, clay().radius(.24f), clay().height() * .24, f));
        rest(8);
        move(36, 0, () -> new double[]{strap().x[5], strap().y[5]}, (f, a) -> to(a, clay().radius(.5f) + 3.9, clay().height() * .66, f));
        rest(5);
        move(30, 0, () -> new double[]{strap().x[9], strap().y[9]}, (f, a) -> to(a, a[0] - .6, a[1] - .9, f));
        rest(5);
        rest(6); click(0); rest(12);
        shot("thrown");
        then(4, () -> { var c = clay(); say(String.format(Locale.ROOT, "high %.1f wall %.2f uneven %.2f", c.height(), c.wall(), c.uneven())); });
        click(6);
        shot("lifted");
        server(1, l -> say("in hand: " + me().getInventory().getItem(0) + " " + me().getInventory().getItem(0).get(ElysiumPottery.POT).height()));
    }

    static final class Counter { static long n; static { net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents.END_MAIN.register(c -> n++); } }
}
