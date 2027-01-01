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
        steps.poll().run();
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
    static List<Pot> show() { return Sheet.show(2).stream().map(c -> (Pot) c[1]).toList(); }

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
                    Pot p = all.get(i); put(l, at, p, 0, 0, p.handle() > 0 ? -60 : 20 + (p.coats().size() > 1 ? 360 * p.coats().get(1).angle() - 90 : 0), ItemStack.EMPTY); } });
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
        then(120, () -> { frames0 = frames(); nanos0 = System.nanoTime(); });
        then(1, () -> say(String.format("%s: %.1f ms a frame", what, (System.nanoTime() - nanos0) / 1e6 / (frames() - frames0))));
    }
    long frames() { return Counter.n; }

    /** Clicks on the bench beside the wheel, this far from the left end and the top of one of its boards. */
    static void tool(double x, double y, boolean right) { var s = Minecraft.getInstance().gui.screen(); var e = new MouseButtonEvent((right ? Math.max(s.width - 174, s.width / 2 + 40) : 0) + x, s.height - 43 + y, new MouseButtonInfo(0, 0)); s.mouseClicked(e, false); s.mouseReleased(e); }

    /** Hands as a potter would: [frames, x from, y from, x to, y to], in pixels out from the middle and up from the wheel. */
    void throwing() {
        server(30, l -> { l.setBlockAndUpdate(O, ElysiumPottery.WHEEL.defaultBlockState()); me().setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.CLAY_BALL, 64)); });
        eye(1.6, 65.9, 2.6, .5, 64.6, .5); shot("wheel-bare");
        for (int i = 0; i < 3; i++) then(8, () -> { var m = Minecraft.getInstance(); m.gameMode.useItemOn(m.player, InteractionHand.MAIN_HAND, new BlockHitResult(new Vec3(.5, 64.7, .5), Direction.UP, O, false)); });
        shot("wheel-clay");
        server(5, l -> me().setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY));
        then(10, () -> { var m = Minecraft.getInstance(); m.gameMode.useItemOn(m.player, InteractionHand.MAIN_HAND, new BlockHitResult(new Vec3(.5, 64.7, .5), Direction.UP, O, false)); say("screen " + m.gui.screen()); });
        // {ticks, rim?, out to, up to}: open the dome, draw it up, belly, neck, lip
        float[][] moves = {{24, 1, 5.5f, 9}, {26, 1, 3.6f, 15}, {20, .35f, 6, 0}, {18, .82f, 2.4f, 0}, {14, 1, 3.6f, 15}};
        int[] n = {0}; double[] from = new double[2];
        for (float[] m : moves) for (int i = 0; i <= m[0]; i++) {
            float f = i / m[0], e = f * f * (3 - 2 * f); int at = i;
            then(0, () -> { if (!(Minecraft.getInstance().gui.screen() instanceof ThrowScreen s)) return;
                Pot p = ((dev.elysium.pottery.WheelEntity) Minecraft.getInstance().level.getBlockEntity(O)).hands; int h = p.height();
                if (at == 0) { from[0] = p.radius(Math.round(m[1] * h)) * .97; from[1] = m[1] == 1 ? h - .4 : m[1] * h; }
                double[] q = s.onScreen((float) (from[0] + (m[2] - from[0]) * e), (float) (m[3] == 0 ? from[1] : from[1] + (m[3] - from[1]) * e));
                say(String.format(Locale.ROOT, "mouse %d %.0f %.0f", n[0], 2 * q[0], 2 * q[1]));
                var ev = new MouseButtonEvent(q[0], q[1], new MouseButtonInfo(0, 0));
                if (at == 0) s.mouseClicked(ev, false); else s.mouseDragged(ev, 0, 0);
                if (at == m[0]) s.mouseReleased(ev); });
            then(0, () -> Screenshot.grab(Minecraft.getInstance().gameDirectory, String.format("clip-%03d.png", n[0]++), Minecraft.getInstance().gameRenderer.mainRenderTarget(), 1, q -> {}));
        }
        then(2, () -> tool(18 + 8, 8, true));
        for (int i = 0; i < 14; i++) then(1, () -> Screenshot.grab(Minecraft.getInstance().gameDirectory, String.format("clip-%03d.png", n[0]++), Minecraft.getInstance().gameRenderer.mainRenderTarget(), 1, q -> {}));
        then(4, () -> tool(10 + 4 + 21 * 2 + 10, -4, false)); then(10, () -> Minecraft.getInstance().gui.screen().mouseMoved(10 + 46, Minecraft.getInstance().gui.screen().height - 43 - 2));
        shot("thrown");
        then(20, () -> tool(82 + 30, 12, true));
        shot("lifted");
        server(1, l -> say("in hand: " + me().getInventory().getItem(0) + " " + me().getInventory().getItem(0).get(ElysiumPottery.POT).height()));
    }

    static final class Counter { static long n; static { net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents.END_MAIN.register(c -> n++); } }
}
