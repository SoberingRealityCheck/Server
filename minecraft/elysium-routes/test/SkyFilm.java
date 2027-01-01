import dev.elysium.routes.*;
import dev.elysium.routes.client.RouteScreen;
import dev.ryanhcode.sable.api.*;
import dev.ryanhcode.sable.companion.math.*;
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

/** In the real client, on hilly land: a sky table is opened, a route drawn with the mouse, its heights changed by wheel and by dragging, and the airship sent off. */
public final class SkyFilm implements ClientModInitializer {
    int t = -1, first = -1, high; boolean asked, good = true; BlockPos home, table; volatile BlockPos made; java.util.Set<BlockPos> hull;
    static void say(String s) { System.out.println("[film] " + s); }
    static void cmd(IntegratedServer s, String c) { s.execute(() -> s.getCommands().performPrefixedCommand(s.createCommandSourceStack().withSuppressedOutput(), c)); }
    static void shot(Minecraft mc, String n) { Screenshot.grab(mc.gameDirectory, n + ".png", mc.gameRenderer.mainRenderTarget(), 1, m -> {}); }
    void check(String what, boolean ok, Object detail) { good &= ok; say((ok ? "ok   " : "FAIL ") + what + " (" + detail + ")"); }
    @Override public void onInitializeClient() { ClientTickEvents.END_CLIENT_TICK.register(mc -> { try { tick(mc); } catch (Throwable e) { e.printStackTrace(); say("RESULT FAIL " + e); mc.stop(); } }); }

    static MouseButtonEvent at(double x, double y, int button) { return new MouseButtonEvent(x, y, new MouseButtonInfo(button, 0)); }
    void mouse(Minecraft mc, double x, double y, int button) { var s = mc.gui.screen(); s.mouseMoved(x, y); s.mouseClicked(at(x, y, button), false); s.mouseReleased(at(x, y, button)); }
    Piece piece(Minecraft mc) { return mc.level.getBlockEntity(table) instanceof WarTableEntity e && !e.pieces().isEmpty() ? e.pieces().getFirst() : null; }
    void look(IntegratedServer s, double x, double y, double z) { cmd(s, String.format("tp @a %.2f %.2f %.2f facing %.2f %.2f %.2f", table.getX() + 0.5 + x, table.getY() + y, table.getZ() + 0.5 + z, table.getX() + 0.5, table.getY() - 0.45, table.getZ() + 0.5)); }
    void still(Minecraft mc) { mc.player.getAbilities().flying = true; mc.player.onUpdateAbilities(); }

    long began; int phase = -1;
    /** What a frame costs the processor: the hologram on the table, and the page as a map and in relief. Frames a second in software rendering say nothing of a real graphics card. */
    void rate(Minecraft mc, IntegratedServer server) throws Exception {
        long now = System.currentTimeMillis();
        if (phase >= 0 && now - began < 6000) return;
        began = now;
        phase++;
        if (phase == 0) {
            long[] cost = new long[3];
            var bytes = new com.mojang.blaze3d.vertex.ByteBufferBuilder(1 << 24);
            var out = (net.minecraft.client.renderer.SubmitNodeCollector) java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(), new Class[]{net.minecraft.client.renderer.SubmitNodeCollector.class}, (q, m, a) -> {
                if (!m.getName().equals("submitCustomGeometry")) return null;
                var to = new com.mojang.blaze3d.vertex.BufferBuilder(bytes, com.mojang.blaze3d.PrimitiveTopology.QUADS, com.mojang.blaze3d.vertex.DefaultVertexFormat.ENTITY);
                long t0 = System.nanoTime();
                ((net.minecraft.client.renderer.SubmitNodeCollector.CustomGeometryRenderer) a[2]).render(((com.mojang.blaze3d.vertex.PoseStack) a[0]).last(), to);
                cost[0] += System.nanoTime() - t0;
                cost[1]++;
                try (var mesh = to.buildOrThrow()) { cost[2] = mesh.drawState().vertexCount(); }
                return null;
            });
            Object show = ((WarTableEntity) mc.level.getBlockEntity(table)).drawn;
            var submit = java.util.Arrays.stream(Class.forName("dev.elysium.routes.client.SkyRenderer").getDeclaredMethods()).filter(m -> m.getName().equals("submit")).findFirst().get();
            submit.setAccessible(true);
            for (int k = 0; k < 1200; k++) { if (k == 600) cost[0] = cost[1] = 0; submit.invoke(null, show, new com.mojang.blaze3d.vertex.PoseStack(), out); }
            bytes.close();
            say(String.format("hologram on the table: %.3f ms a frame, %d corners", cost[0] / 1e6 / cost[1], cost[2]));
            mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(table), Direction.UP, table, false));
        }
        if (phase == 1 || phase == 2) {
            var s = (RouteScreen) mc.gui.screen();
            long t0 = 0;
            for (int k = 0; k < 1200; k++) { if (k == 600) t0 = System.nanoTime(); s.extractRenderState(new net.minecraft.client.gui.GuiGraphicsExtractor(mc, new net.minecraft.client.renderer.state.gui.GuiRenderState(), 0, 0), 0, 0, 0); }
            say(String.format("page as %s: %.3f ms a frame", RouteScreen.relief(s) ? "relief" : "a map", (System.nanoTime() - t0) / 1e6 / 600));
            if (phase == 1) tab(mc, 5);
        }
        if (phase == 3) { say("RESULT " + (good ? "PASS" : "FAIL")); mc.stop(); }
    }
    /** Both tables by day, at dusk and at night, for looking at with a shader on. */
    void looks(Minecraft mc, IntegratedServer server) {
        long now = System.currentTimeMillis();
        String[] when = {"6000", "12600", "18000"};
        if (phase >= 0 && now - began < Integer.getInteger("film.wait", 25000)) return;
        if (phase >= 0) shot(mc, "look-" + when[phase % 3] + (phase < 3 ? "-sky" : "-war"));
        began = now;
        if (++phase == 0) {
            if (mc.gui.screen() != null) mc.gui.screen().onClose();
            server.execute(() -> server.overworld().setBlock(table.offset(-3, 0, 0), ElysiumRoutes.TABLE.defaultBlockState(), 3));
            var p = piece(mc);
            var r = new Route(java.util.List.of(new Route.Stop(home.getX() + 60, home.getZ() + 45, 150), new Route.Stop(home.getX() + 15, home.getZ() - 70, 175), new Route.Stop(home.getX() - 70, home.getZ() + 10, 125)), true, 3);
            net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(new OrderPayload(table, p.id(), p.route().mark(), r, false));
        }
        if (phase == 6) { say("RESULT PASS"); mc.stop(); return; }
        cmd(server, "time set " + when[phase % 3]);
        BlockPos at = phase < 3 ? table : table.offset(-3, 0, 0);
        cmd(server, String.format("tp @a %.2f %.2f %.2f facing %.2f %.2f %.2f", at.getX() - 0.6, at.getY() + 0.75, at.getZ() - 1.5, at.getX() + 0.5, at.getY() - 0.45, at.getZ() + 0.5));
        still(mc);
    }

    Route was;
    Route.Stop stop(Minecraft mc, int n) { return piece(mc).route().stops().get(n); }
    void tab(Minecraft mc, int n) { var s = (RouteScreen) mc.gui.screen(); mouse(mc, s.bookX() + 24 + n * (folk.sisby.antique_atlas.gui.BookmarkButton.HEIGHT + 2) + 9, s.bookY() - 13 + 9, 0); }
    double[] at(Minecraft mc, int x, int y, int z) { return RouteScreen.seen(mc.gui.screen(), x, y, z); }
    double[] top(Minecraft mc, int n) { var q = stop(mc, n); return at(mc, q.x(), q.height(), q.z()); }
    double[] foot(Minecraft mc, int n) { return RouteScreen.foot(mc.gui.screen(), stop(mc, n)); }
    void pull(Minecraft mc, double[] from, double dx, double dy) {
        var s = mc.gui.screen();
        s.mouseMoved(from[0], from[1]);
        s.mouseClicked(at(from[0], from[1], 0), false);
        for (int k = 1; k <= 8; k++) s.mouseDragged(at(from[0] + dx * k / 8, from[1] + dy * k / 8, 0), dx / 8, dy / 8);
        s.mouseReleased(at(from[0] + dx, from[1] + dy, 0));
    }

    void tick(Minecraft mc) throws Exception {
        if (!asked && mc.gui.screen() instanceof TitleScreen title) {
            asked = true;
            var settings = new LevelSettings("film", GameType.CREATIVE, new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false), true, WorldDataConfiguration.DEFAULT);
            mc.createWorldOpenFlows().createFreshLevel("film", settings, new WorldOptions(Long.getLong("film.seed", 7), false, false), l -> l.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL).value().createWorldDimensions(), title);
            return;
        }
        IntegratedServer server = mc.getSingleplayerServer();
        if (t > 531 && Boolean.getBoolean("film.fps")) { rate(mc, server); return; }
        if (t > 200 && Boolean.getBoolean("film.look")) { looks(mc, server); return; }
        if (mc.level == null || mc.player == null || server == null) return;
        if (first < 0) first = server.getTickCount();
        int now = server.getTickCount() - first;
        if (now <= t && t < 5000) return;
        t++;
        if (t == 100 && made == null) { t--; return; }
        if (t == 5) { cmd(server, "gamerule advance_time false"); cmd(server, "time set " + Integer.getInteger("film.time", 12600)); cmd(server, "gamerule spawn_mobs false"); cmd(server, "weather clear"); mc.gui.hud.toggle(); }
        if (t == 6) server.execute(() -> {
            ServerLevel w = server.overworld();
            var g = w.getChunkSource().getGenerator();
            var r = w.getChunkSource().randomState();
            BlockPos p = BlockPos.ZERO;
            int best = 0;
            // Level where it stands and hills about it, by the generator's own word.
            for (int n = 0; n < 120; n++) {
                int x = (n % 11 - 5) * 300, z = (n / 11 - 5) * 300, lo = 999, hi = -999, here = g.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, w, r), step = Math.abs(here - g.getBaseHeight(x + 9, z, Heightmap.Types.OCEAN_FLOOR_WG, w, r)) + Math.abs(here - g.getBaseHeight(x, z + 9, Heightmap.Types.OCEAN_FLOOR_WG, w, r));
                for (int dx = -80; dx <= 80; dx += 40) for (int dz = -80; dz <= 80; dz += 40) { int y = g.getBaseHeight(x + dx, z + dz, Heightmap.Types.OCEAN_FLOOR_WG, w, r); lo = Math.min(lo, y); hi = Math.max(hi, y); }
                if (here > 64 && step < 4 && hi - lo > best && hi - lo < 90) { best = hi - lo; p = new BlockPos(x, 0, z); }
            }
            say("land at " + p + " rises " + best);
            w.getChunk(p);
            server.getPlayerList().getPlayers().getFirst().teleportTo(p.getX() + 0.5, w.getHeight(Heightmap.Types.MOTION_BLOCKING, p.getX(), p.getZ()) + 1, p.getZ() + 0.5);
        });
        if (t == 60) server.execute(() -> {
            ServerLevel w = server.overworld();
            BlockPos spawn = server.getPlayerList().getPlayers().getFirst().blockPosition(), at = new BlockPos(spawn.getX(), w.getHeight(Heightmap.Types.OCEAN_FLOOR, spawn.getX(), spawn.getZ()), spawn.getZ());
            for (BlockPos p : BlockPos.betweenClosed(at.offset(-9, 0, -12), at.offset(9, 16, 12))) w.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
            for (BlockPos p : BlockPos.betweenClosed(at.offset(-9, -4, -12), at.offset(9, -1, 12))) if (w.getBlockState(p).isAir() || p.getY() == at.getY() - 1) w.setBlock(p, p.getY() == at.getY() - 1 ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.DIRT.defaultBlockState(), 2);
            hull = Voyage.build(w, at.offset(0, 0, 4), false, false);
            w.setBlock(at.offset(0, 0, -9), ElysiumRoutes.SKY_TABLE.defaultBlockState(), 3);
            made = at;
        });
        if (t == 85) server.execute(() -> { BlockPos o = made.offset(0, 0, 4); SubLevelAssemblyHelper.assembleBlocks(server.overworld(), o, hull, new BoundingBox3i(o.getX() - 6, o.getY() - 3, o.getZ() - 14, o.getX() + 6, o.getY() + 12, o.getZ() + 8)); });
        if (t == 100) { home = made; table = home.offset(0, 0, -9); look(server, -1.1, 0.75, -2.0); still(mc); }
        if (t == 190) { check("the table sees the airship", piece(mc) != null, mc.level.getBlockState(table)); shot(mc, "1-table"); }
        if (t == 192) {
            // Markers of the player's own, as the atlas's form makes them.
            var summary = folk.sisby.surveyor.client.SurveyorClient.tryGetSummary(mc.level.dimension());
            String[] signs = {"point", "diamond", "skull", "tower", "red_x_small", "pickaxe", "bed", "scroll"};
            var colors = net.minecraft.world.item.DyeColor.values();
            var random = new java.util.Random(4);
            // With film.grid, every sign in several colors, and last without one.
            boolean grid = Boolean.getBoolean("film.grid");
            for (int k = 0; k < (grid ? 56 : Integer.getInteger("film.pins", 8)); k++) {
                BlockPos at = grid ? new BlockPos(home.getX() + (k % 8) * 44 - 154, 0, home.getZ() + k / 8 * 40 - 170) : new BlockPos(home.getX() + random.nextInt(260) - 130, 0, home.getZ() + random.nextInt(260) - 130);
                var color = grid ? new net.minecraft.world.item.DyeColor[]{net.minecraft.world.item.DyeColor.RED, net.minecraft.world.item.DyeColor.ORANGE, net.minecraft.world.item.DyeColor.LIME, net.minecraft.world.item.DyeColor.LIGHT_BLUE, net.minecraft.world.item.DyeColor.MAGENTA, net.minecraft.world.item.DyeColor.BLACK, net.minecraft.world.item.DyeColor.WHITE}[k / 8] : colors[random.nextInt(colors.length)];
                int n = grid ? k / 8 == 6 ? 3 : 0 : k;
                summary.landmarks().put(folk.sisby.surveyor.landmark.Landmark.create(folk.sisby.surveyor.client.SurveyorClient.getClientUuid(), net.minecraft.resources.Identifier.parse("antique_atlas:custom/" + signs[k % signs.length] + "/" + color.getName() + "/" + at.getX() + "/" + at.getZ()),
                    b -> (n % 4 == 3 ? b.add(folk.sisby.surveyor.landmark.component.LandmarkComponentTypes.POS, at) : b.add(folk.sisby.surveyor.landmark.component.LandmarkComponentTypes.POS, at).add(folk.sisby.surveyor.landmark.component.LandmarkComponentTypes.COLOR, color.getTextureDiffuseColor())).add(folk.sisby.surveyor.landmark.component.LandmarkComponentTypes.NAME, net.minecraft.network.chat.Component.literal("Camp " + n))));
            }
        }
        if (t == 195) mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(table), Direction.UP, table, false));
        if (mc.gui.screen() instanceof RouteScreen s) {
            double px = s.getPixelsPerBlock(), cx = s.worldXToScreenX(home.getX()), cy = s.worldZToScreenY(home.getZ());
            if (t == 240) { shot(mc, "2-open"); mouse(mc, cx + 60 * px, cy + 45 * px, 0); }
            if (t == 250) mouse(mc, cx + 15 * px, cy - 70 * px, 0);
            if (t == 260) mouse(mc, cx - 70 * px, cy + 10 * px, 0);
            if (t == 275) { check("three clicks, three stops, each with a height", piece(mc).route().stops().size() == 3 && piece(mc).route().stops().stream().allMatch(q -> q.height() != Route.Stop.GROUND), piece(mc).route()); high = piece(mc).route().stops().get(1).height(); s.mouseMoved(cx + 15 * px, cy - 70 * px); for (int k = 0; k < 4; k++) s.mouseScrolled(cx + 15 * px, cy - 70 * px, 0, 1); }
            if (t == 290) {
                check("the wheel lifts a stop", piece(mc).route().stops().get(1).height() == high + 20, piece(mc).route());
                high = piece(mc).route().stops().get(2).height();
                // The last stop is at the strip's far end.
                double x = s.bookX() + s.mapWidth() + 17 - 6, y = s.bookY() + s.mapHeight() + 11 - 16;
                s.mouseMoved(x, y); s.mouseClicked(at(x, y, 0), false); for (int k = 1; k <= 8; k++) s.mouseDragged(at(x, y + k, 0), 0, 1); s.mouseReleased(at(x, y + 8, 0)); s.mouseMoved(x, y + 8);
            }
            if (t == 305) { int l = piece(mc).route().stops().get(2).height(); check("dragging in the strip lowers one", l < high, high + " to " + l); shot(mc, "3-route"); tab(mc, 6 - 1); s.mouseMoved(0, 0); }
            if (t == 330) { check("the tab turns the page into the hologram", RouteScreen.relief(s), "-"); shot(mc, "4-relief"); mouse(mc, s.bookX() + s.bookWidth() / 2.0 + 55, s.bookY() + s.bookHeight() / 2.0 + 35, 0); }
            if (t == 340) { check("a click on the land adds a stop", piece(mc).route().stops().size() == 4, piece(mc).route()); was = piece(mc).route(); pull(mc, top(mc, 3), 0, -24); }
            if (t == 350) { check("pulling its mark up lifts it", stop(mc, 3).height() > was.stops().get(3).height() + 10 && stop(mc, 3).x() == was.stops().get(3).x(), was + " " + stop(mc, 3)); was = piece(mc).route(); pull(mc, foot(mc, 3), -40, 6); }
            if (t == 360) { check("pulling its foot moves it and keeps its height", stop(mc, 3).height() == was.stops().get(3).height() && stop(mc, 3).x() != was.stops().get(3).x(), was.stops().get(3) + " " + stop(mc, 3)); was = piece(mc).route(); double[] a = top(mc, 0), b = top(mc, 1); mouse(mc, (a[0] + b[0]) / 2, (a[1] + b[1]) / 2, 0); }
            if (t == 370) { check("a click on the line puts one in it", piece(mc).route().stops().size() == 5 && Math.abs(stop(mc, 1).x() * 2 - stop(mc, 0).x() - stop(mc, 2).x()) < 8 && Math.abs(stop(mc, 1).height() * 2 - stop(mc, 0).height() - stop(mc, 2).height()) < 8, piece(mc).route()); was = piece(mc).route(); double[] a = top(mc, 1); mouse(mc, a[0], a[1], 1); }
            if (t == 380) { check("a right click takes it out", piece(mc).route().stops().size() == 4, piece(mc).route()); was = piece(mc).route(); double[] a = top(mc, 1); s.mouseMoved(a[0], a[1]); shot(mc, "5-relief-route"); pull(mc, new double[]{s.bookX() + 40, s.bookY() + 40}, 90, 20); }
            if (t == 390) { check("turning it changes nothing on the route", piece(mc).route().equals(was), "-"); s.mouseMoved(0, 0); shot(mc, "6-relief-turned"); s.mouseScrolled(s.bookX() + 60, s.bookY() + 60, 0, -1); }
            if (t == 410) { shot(mc, "7-relief-wide"); s.mouseScrolled(s.bookX() + 60, s.bookY() + 60, 0, 1); s.mouseScrolled(s.bookX() + 60, s.bookY() + 60, 0, 1); }
            if (t == 430) { shot(mc, "8-relief-near"); tab(mc, 0); s.mouseMoved(0, 0); }
            if (t == 450) { check("it takes the order", piece(mc).doing() != March.State.HALTED, piece(mc).doing()); tab(mc, 5); }
            if (t == 455) { check("and back to the map", !RouteScreen.relief(s), "-"); s.onClose(); }
        }
        if (t == 460) { look(server, -1.1, 0.75, -2.0); still(mc); }
        if (t == 500) shot(mc, "9-table-route");
        if (t == 501) { look(server, 1.3, 1.0, -1.3); still(mc); }
        if (t == 530) { shot(mc, "10-table-side"); if (Boolean.getBoolean("film.short") && !Boolean.getBoolean("film.fps")) { say("RESULT " + (good ? "PASS" : "FAIL")); mc.stop(); } }
        if (t > 530 && t % 200 == 0) say("t=" + t + " " + piece(mc));
        if (t == Integer.getInteger("film.end", 2030) - 40) cmd(server, String.format("tp @a %d %d %d facing %d %d %d", home.getX() - 30, home.getY() + 20, home.getZ() - 30, piece(mc).x(), piece(mc).y() + 5, piece(mc).z()));
        if (t == Integer.getInteger("film.end", 2030)) { shot(mc, "11-under-way"); check("it flies", piece(mc).y() > home.getY() + 15 && piece(mc).doing() != March.State.LEARNING, piece(mc)); look(server, -1.1, 0.75, -2.0); }
        if (t == Integer.getInteger("film.end", 2030) + 30) { shot(mc, "12-table-under-way"); say("RESULT " + (good ? "PASS" : "FAIL")); mc.stop(); }
    }
}
