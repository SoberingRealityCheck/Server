import dev.elysium.routes.*;
import dev.elysium.routes.client.RouteScreen;
import dev.elysium.walkers.*;
import java.util.*;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.*;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.input.*;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.*;

/** In the real client, on ordinary land: a table is built, opened, drawn on with the mouse, and its mech sent off. */
public final class RouteFilm implements ClientModInitializer {
    int t = -1, first = -1; boolean asked, good = true; BlockPos home, table; volatile BlockPos made; Vec3 from;
    static void say(String s) { System.out.println("[film] " + s); }
    static void cmd(IntegratedServer s, String c) { s.execute(() -> s.getCommands().performPrefixedCommand(s.createCommandSourceStack().withSuppressedOutput(), c)); }
    static void shot(Minecraft mc, String n) { Screenshot.grab(mc.gameDirectory, n + ".png", mc.gameRenderer.mainRenderTarget(), 1, m -> {}); }
    void check(String what, boolean ok, Object detail) { good &= ok; say((ok ? "ok   " : "FAIL ") + what + " (" + detail + ")"); }
    @Override public void onInitializeClient() { ClientTickEvents.END_CLIENT_TICK.register(mc -> { try { tick(mc); } catch (Throwable e) { e.printStackTrace(); say("RESULT FAIL " + e); mc.stop(); } }); }

    void build(ServerLevel w) {
        BlockPos spawn = w.getServer().getPlayerList().getPlayers().getFirst().blockPosition();
        int y = w.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, spawn.getX(), spawn.getZ());
        BlockPos at = new BlockPos(spawn.getX(), y, spawn.getZ());
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-7, 0, -9), at.offset(7, 14, 9))) w.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-7, -4, -9), at.offset(7, -1, 9))) if (w.getBlockState(p).isAir() || p.getY() == at.getY() - 1) w.setBlock(p, p.getY() == at.getY() - 1 ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.DIRT.defaultBlockState(), 2);
        BlockPos core = Trial.build(w, at.offset(0, 0, 4), 4);
        w.setBlock(core.offset(0, 1, -2), ElysiumRoutes.TABLE.defaultBlockState(), 3);
        say("" + Trial.use(w, core));
        w.setBlock(at.offset(0, 0, -7), ElysiumRoutes.TABLE.defaultBlockState(), 3);
        made = at;
    }

    void mouse(Minecraft mc, double x, double y, int button) {
        var s = mc.gui.screen();
        MouseButtonEvent e = new MouseButtonEvent(x, y, new MouseButtonInfo(button, 0));
        s.mouseMoved(x, y); s.mouseClicked(e, false); s.mouseReleased(e);
    }
    /** What Ctrl+Z does. */
    /** Where the game itself believes the mouse to be. */
    static void point(Minecraft mc, double x, double y) {
        try { for (String n : new String[]{"xpos", "ypos"}) { var f = net.minecraft.client.MouseHandler.class.getDeclaredField(n); f.setAccessible(true); f.setDouble(mc.mouseHandler, (n.equals("xpos") ? x : y) * mc.getWindow().getGuiScale()); } } catch (ReflectiveOperationException e) { throw new RuntimeException(e); }
        mc.gui.screen().mouseMoved(x, y);
    }
    void back(Minecraft mc) { RouteScreen.undoes(mc.gui.screen()); }
    Piece piece(Minecraft mc) { return mc.level.getBlockEntity(table) instanceof WarTableEntity e && !e.pieces().isEmpty() ? e.pieces().getFirst() : null; }

    void tick(Minecraft mc) {
        if (!asked && mc.gui.screen() instanceof TitleScreen title) {
            asked = true;
            var settings = new LevelSettings("film", GameType.CREATIVE, new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false), true, WorldDataConfiguration.DEFAULT);
            mc.createWorldOpenFlows().createFreshLevel("film", settings, new WorldOptions(Long.getLong("film.seed", 7), false, false), l -> l.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL).value().createWorldDimensions(), title);
            return;
        }
        IntegratedServer server = mc.getSingleplayerServer();
        if (mc.level == null || mc.player == null || server == null) return;
        // The server's own time: making land holds it up, and not the client.
        if (first < 0) first = server.getTickCount();
        int now = server.getTickCount() - first;
        if (now <= t && t < 5000) return;
        t++;
        if (t == 5) { cmd(server, "gamerule advance_time false"); cmd(server, "time set 2500"); cmd(server, "gamerule spawn_mobs false"); mc.gui.hud.toggle(); }
        if (t == 6) server.execute(() -> {
            ServerLevel w = server.overworld();
            var g = w.getChunkSource().getGenerator();
            var r = w.getChunkSource().randomState();
            BlockPos p = BlockPos.ZERO;
            int best = 999;
            // Gently rolling, dry and all one piece, by the generator's own word.
            for (int n = 0; n < 120; n++) {
                int x = (n % 11 - 5) * 300, z = (n / 11 - 5) * 300, lo = 999, hi = -999;
                for (int dx = -60; dx <= 60; dx += 30) for (int dz = -20; dz <= 120; dz += 28) { int y = g.getBaseHeight(x + dx, z + dz, Heightmap.Types.OCEAN_FLOOR_WG, w, r); lo = Math.min(lo, y); hi = Math.max(hi, y); }
                if (lo > 63 && hi - lo < best && hi - lo > 4) { best = hi - lo; p = new BlockPos(x, 0, z); }
            }
            say("land at " + p + " rises " + best);
            w.getChunk(p);
            server.getPlayerList().getPlayers().getFirst().teleportTo(p.getX() + 0.5, w.getHeight(Heightmap.Types.MOTION_BLOCKING, p.getX(), p.getZ()) + 1, p.getZ() + 0.5);
        });
        if (t == 60) server.execute(() -> build(server.overworld()));
        if (t == 100) { home = made; table = home.offset(0, 0, -7); cmd(server, String.format("tp @a %.1f %.1f %.1f 0 72", home.getX() + 0.5, home.getY() + 1.4, home.getZ() - 6.9)); mc.player.getAbilities().flying = true; mc.player.onUpdateAbilities(); }
        if (t == 230) { say("at " + home + " sees " + piece(mc)); check("the table sees the mech", piece(mc) != null, mc.level.getBlockState(table)); shot(mc, "1-table"); }
        if (t == 235) mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(table), Direction.UP, table, false));
        if (t == 280) { check("it opens", mc.gui.screen() instanceof RouteScreen, mc.gui.screen()); shot(mc, "2-open"); }
        if (t == 270 && mc.gui.screen() instanceof RouteScreen s) point(mc, s.worldXToScreenX(home.getX() + 90), s.worldZToScreenY(home.getZ() + 60));
        if (t == 281 && mc.gui.screen() instanceof RouteScreen s) point(mc, 0, 0);
        if (mc.gui.screen() instanceof RouteScreen s) {
            double px = s.getPixelsPerBlock(), cx = s.worldXToScreenX(home.getX()), cy = s.worldZToScreenY(home.getZ());
            if (t == 282) mouse(mc, cx + 45 * px, cy + 40 * px, 0);
            if (t == 290) mouse(mc, cx + 20 * px, cy + 95 * px, 0);
            if (t == 298) mouse(mc, cx + 190 * px, cy + 90 * px, 0);
            if (t == 306) mouse(mc, cx - 30 * px, cy + 95 * px, 0);
            if (t == 322) { check("four clicks, four stops", piece(mc).route().stops().size() == 4, piece(mc).route()); mouse(mc, cx + 190 * px, cy + 90 * px, 1); }
            if (t == 350) { check("a right click takes one out", piece(mc).route().stops().size() == 3, piece(mc).route()); from = new Vec3(piece(mc).x(), 0, piece(mc).z()); mouse(mc, s.bookX() + 24 + 9, s.bookY() - 13 + 9, 0); }
            if (t == 324) back(mc);
            if (t == 336) { check("Ctrl+Z brings it back", piece(mc).route().stops().size() == 4, piece(mc).route()); mouse(mc, cx + 190 * px, cy + 90 * px, 1); }
            if (t == 354) s.mouseMoved(0, 0);
            if (t == 480) { check("it set off", piece(mc).doing() == March.State.WALKING, piece(mc)); shot(mc, "3-route"); s.onClose(); }
        }
        if (t == 481) { mc.player.getAbilities().flying = true; mc.player.onUpdateAbilities(); }
        if (t == 120) cmd(server, String.format("tp @a %.1f %.1f %.1f 0 60", home.getX() + 0.5, home.getY() + 9.2, home.getZ() + 0.2));
        if (t == 119) cmd(server, "gamemode spectator @a");
        if (t == 170) shot(mc, "0-aboard");
        if (t == 172 && Boolean.getBoolean("film.aboard")) { say("RESULT " + (good ? "PASS" : "FAIL")); mc.stop(); }
        if (t == 190) { mc.player.getAbilities().flying = true; mc.player.onUpdateAbilities(); }
        if (t == 172) cmd(server, "gamemode creative @a");
        if (t == 172 || t == 192) cmd(server, String.format("tp @a %.1f %.1f %.1f 0 72", home.getX() + 0.5, home.getY() + 1.4, home.getZ() - 6.9));
        if (t == 520) shot(mc, "4-table-marching");
        if (t == 522) { Piece p = piece(mc); cmd(server, String.format("tp @a %d %d %d facing %d %d %d", home.getX() - 12, home.getY() + 16, home.getZ() - 16, p.x(), home.getY(), p.z())); }
        if (t == 540) shot(mc, "5-on-its-way");
        if (t > 540 && t < 5000 && t % 60 == 0) say("t=" + t + " " + piece(mc).doing() + " " + (piece(mc).x() - home.getX()) + ", " + (piece(mc).z() - home.getZ()) + " next " + piece(mc).next());
        if (t > 540 && t < 5000 && piece(mc).doing() == March.State.ARRIVED || t == Integer.getInteger("film.end", 1160)) { Piece p = piece(mc); Route.Stop l = p.route().stops().getLast(); check("it passes its first stop, or arrives", p.next() > 0, p); cmd(server, String.format("tp @a %.1f %.1f %.1f 0 72", home.getX() + 0.5, home.getY() + 1.4, home.getZ() - 6.9)); t = 5000; }
        if (t == 5001) { mc.player.getAbilities().flying = true; mc.player.onUpdateAbilities(); }
        if (t == 5050) shot(mc, "6-table-arrived");
        if (t == 5052) mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(table), Direction.UP, table, false));
        if (t == 5060) { check("it opens again", mc.gui.screen() instanceof RouteScreen, mc.gui.screen()); cmd(server, String.format("setblock %d %d %d air", table.getX(), table.getY(), table.getZ())); }
        if (t == 5075) check("it is put away with its table", mc.gui.screen() == null, mc.gui.screen());
        if (t == 5076) mc.gui.setScreen(new SignSheet());
        if (t == 5080) { shot(mc, "7-signs"); mc.gui.setScreen(null); }
        // A table with nothing to send anywhere.
        if (t == 5085) server.execute(() -> { server.overworld().setBlock(table, ElysiumRoutes.TABLE.defaultBlockState(), 3); for (var s : dev.ryanhcode.sable.api.sublevel.SubLevelContainer.getContainer(server.overworld()).getAllSubLevels()) { BlockPos core = s.getPlot().getCenterBlock(); server.overworld().setBlock(core, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3); } });
        if (t == 5150) mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(table), Direction.UP, table, false));
        if (t == 5190) { check("an empty table opens", mc.gui.screen() instanceof RouteScreen, mc.gui.screen()); shot(mc, "8-nobody"); }
        if (t == 5194) { say("RESULT " + (good ? "PASS" : "FAIL")); mc.stop(); }
    }
}

/** Every sign there is, in both hands. */
final class SignSheet extends net.minecraft.client.gui.screens.Screen {
    SignSheet() { super(net.minecraft.network.chat.Component.empty()); }
    @Override public void extractRenderState(net.minecraft.client.gui.GuiGraphicsExtractor g, int mouseX, int mouseY, float partial) {
        g.fill(0, 0, width, height / 2, 0xFFD9BE8C);
        g.fill(0, height / 2, width, height, 0xFF20506A);
        int n = 0;
        for (March.State s : March.State.values()) {
            int x = 30 + n % 9 * 42, y = 30 + n / 9 * 40;
            for (int k = 0; k < 2; k++) { dev.elysium.routes.client.Signs.of(g, s, k == 1, x, y + k * height / 2); g.text(font, s.name().toLowerCase().substring(0, Math.min(7, s.name().length())), x - 16, y + 4 + k * height / 2, 0xFF000000, false); }
            n++;
        }
    }
}
