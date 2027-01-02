import dev.elysium.striders.Giant;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.monster.Strider;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/**
 * Plays directions, one a line, in a new single-player world:
 *   do COMMAND          as the server                    wait TICKS
 *   shot NAME           a picture                        film NAME FRAMES [EVERY]
 *   view first|back|front                                face YAW PITCH
 *   key forward|sneak on|off                             use   right-click the nearest strider, as the server sees it
 *   tell WORDS          where the nearest strider is     check ridden|afoot|low|tall|unburnt|over X|height Y|state N|saddled B|hung N|near D
 *   seek N                in our Nether: goes to the Nth best place for causeways within 1500 blocks, by the map the land is made from
 *   causeway N            finds the Nth narrow strip of land in the lava nearby, rides a strider along it, then over it
 *   give ITEM|nothing    into the hand
 */
public class Trial implements ClientModInitializer {
    private List<String> lines;
    private int at, pause, frames, every, frame, failed;
    private String reel;
    private boolean asked;

    @Override
    public void onInitializeClient() {
        try { lines = Files.readAllLines(Path.of(System.getProperty("trial.script"))); } catch (Exception e) { throw new IllegalStateException(e); }
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    private static void log(String s) { System.out.println("[trial] " + s); }

    // ------------------------------------------------------------------ causeways
    private volatile List<net.minecraft.core.BlockPos> trail;
    private volatile int trailAt;
    private int steering, still, onLand, steps, nearLand;
    private float lowest;
    private Vec3 last;
    private String which;

    /** 1 land, 2 lava, 0 neither; and the height of its top. */
    private static int[] column(net.minecraft.server.level.ServerLevel l, int x, int z, int sea) {
        var p = new net.minecraft.core.BlockPos.MutableBlockPos();
        for (int y = sea + 7; y >= sea - 2; y--) {
            var b = l.getBlockState(p.set(x, y, z));
            if (b.getFluidState().is(net.minecraft.tags.FluidTags.LAVA)) return new int[]{2, y + 1};
            if (!b.getCollisionShape(l, p).isEmpty()) return new int[]{y == sea + 7 ? 0 : 1, y + 1};
        }
        return new int[]{0, sea};
    }

    private static void seek(IntegratedServer server, int n) {
        try {
            var type = Class.forName("dev.elysium.atlas.nether.NetherMap");
            Object map = type.getMethod("get").invoke(null);
            var ground = type.getMethod("ground", int.class, int.class);
            var p = server.getPlayerList().getPlayers().getFirst();
            int cx = p.getBlockX(), cz = p.getBlockZ(), S = 2, R = 1500 / S, W = 2 * R + 1;
            boolean[][] g = new boolean[W][W];
            for (int i = 0; i < W; i++) for (int j = 0; j < W; j++) g[i][j] = ((Number) ground.invoke(map, cx + (i - R) * S, cz + (j - R) * S)).doubleValue() > 0.5;
            java.util.Map<Long, Integer> cells = new java.util.HashMap<>();
            for (int i = 4; i < W - 4; i++) for (int j = 4; j < W - 4; j++)
                if (g[i][j] && (!g[i - 3][j] && !g[i + 3][j] || !g[i][j - 3] && !g[i][j + 3])) cells.merge((long) (i / 40) * 1000 + j / 40, 1, Integer::sum);
            var best = cells.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).toList();
            log("seek: " + cells.size() + " squares of 80 with narrow land, best " + best.stream().limit(6).map(java.util.Map.Entry::getValue).toList());
            long k = best.get(n).getKey();
            int x = cx + (int) ((k / 1000 * 40 + 20 - R) * S), z = cz + (int) ((k % 1000 * 40 + 20 - R) * S);
            p.stopRiding(); p.teleportTo(x, 50, z);
            log("seek: gone to " + x + " " + z);
        } catch (ReflectiveOperationException | RuntimeException e) { log("FAIL seek " + e); }
    }

    private void findTrail(IntegratedServer server, int n) {
        var p = server.getPlayerList().getPlayers().getFirst();
        var l = p.level();
        int R = 72, W = 2 * R + 1, cx = p.getBlockX(), cz = p.getBlockZ(), sea = Integer.getInteger("trial.sea", 31);
        int[][][] c = new int[W][W][];
        int land = 0, lava = 0;
        for (int i = 0; i < W; i++) for (int j = 0; j < W; j++) { c[i][j] = column(l, cx + i - R, cz + j - R, sea); if (c[i][j][0] == 1) land++; else if (c[i][j][0] == 2) lava++; }
        // Narrow: lava within 4 on both sides, one way or the other.
        java.util.ArrayList<int[]> narrow = new java.util.ArrayList<>();
        for (int i = 6; i < W - 6; i++) for (int j = 6; j < W - 6; j++) {
            if (c[i][j][0] != 1) continue;
            for (int way = 0; way < 2; way++) {
                boolean a = false, b = false;
                for (int k = 1; k <= 4; k++) { a |= c[way == 0 ? i + k : i][way == 0 ? j : j + k][0] == 2; b |= c[way == 0 ? i - k : i][way == 0 ? j : j - k][0] == 2; }
                if (a && b) { narrow.add(new int[]{i, j}); break; }
            }
        }
        // The furthest walk over narrow land that starts there.
        java.util.Set<Long> isNarrow = new java.util.HashSet<>();
        for (int[] q : narrow) isNarrow.add((long) q[0] * W + q[1]);
        java.util.Set<Long> seen = new java.util.HashSet<>();
        java.util.ArrayList<List<net.minecraft.core.BlockPos>> found = new java.util.ArrayList<>();
        for (int[] q : narrow) {
            if (seen.contains((long) q[0] * W + q[1])) continue;
            List<long[]> far = walk(q, isNarrow, c, W);
            far = walk(new int[]{(int) (far.getLast()[0] / W), (int) (far.getLast()[0] % W)}, isNarrow, c, W);
            java.util.Map<Long, Long> from = new java.util.HashMap<>();
            for (long[] f : far) { from.put(f[0], f[1]); seen.add(f[0]); }
            java.util.ArrayList<net.minecraft.core.BlockPos> way = new java.util.ArrayList<>();
            for (Long k = far.getLast()[0]; k != null && k >= 0; k = from.get(k)) { int i = (int) (k / W), j = (int) (k % W); way.add(new net.minecraft.core.BlockPos(cx + i - R, c[i][j][1], cz + j - R)); }
            if (way.size() >= 14) found.add(way);
        }
        found.sort((a, b) -> b.size() - a.size());
        log("causeways: land " + land + " lava " + lava + " narrow " + narrow.size() + ", strips of " + found.stream().map(List::size).toList());
        if (n >= found.size()) { failed++; log("none left"); trail = List.of(); return; }
        var way = found.get(n);
        for (Entity e : l.getEntities(EntityTypes.STRIDER, p.getBoundingBox().inflate(200), e -> true)) e.discard();
        var s = EntityTypes.STRIDER.create(l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        ((Giant) s).getClass();
        s.setItemSlot(net.minecraft.world.entity.EquipmentSlot.SADDLE, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.SADDLE));
        s.snapTo(way.getFirst().getX() + 0.5, way.getFirst().getY(), way.getFirst().getZ() + 0.5, 0, 0);
        l.addFreshEntity(s);
        p.stopRiding();
        p.teleportTo(way.getFirst().getX() + 0.5, way.getFirst().getY(), way.getFirst().getZ() + 0.5);
        p.setItemInHand(InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.WARPED_FUNGUS_ON_A_STICK));
        p.startRiding(s, true, true);
        // Along it, then out to the side, and back over it at its middle.
        var out = new java.util.ArrayList<>(way);
        var mid = way.get(way.size() / 2); var next = way.get(Math.min(way.size() - 1, way.size() / 2 + 4));
        int dx = -Integer.signum(next.getZ() - mid.getZ()), dz = Integer.signum(next.getX() - mid.getX());
        out.add(mid.offset(dx * 12, 0, dz * 12)); out.add(mid); out.add(mid.offset(-dx * 12, 0, -dz * 12));
        which = n + " (" + way.size() + " long from " + way.getFirst().toShortString() + ")";
        trail = out;
    }

    private static List<long[]> walk(int[] start, java.util.Set<Long> ok, int[][][] c, int W) {
        java.util.ArrayList<long[]> order = new java.util.ArrayList<>();
        java.util.Set<Long> had = new java.util.HashSet<>();
        order.add(new long[]{(long) start[0] * W + start[1], -1}); had.add(order.getFirst()[0]);
        for (int at = 0; at < order.size(); at++) {
            long k = order.get(at)[0]; int i = (int) (k / W), j = (int) (k % W);
            for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) {
                long m = (long) (i + a) * W + j + b;
                if (ok.contains(m) && Math.abs(c[i + a][j + b][1] - c[i][j][1]) <= 1 && had.add(m)) order.add(new long[]{m, k});
            }
        }
        return order;
    }

    /** Steers like a player would: at the strip a few blocks ahead. True when done. */
    private boolean steer(Minecraft mc, IntegratedServer server) {
        var way = trail;
        if (way == null) return --steering <= 0;
        if (way.isEmpty()) return true;
        if (!(mc.player.getVehicle() instanceof Strider s)) { if (--steering > 1300) return false; log("FAIL causeway " + which + ": not riding"); failed++; return true; }
        if (trailAt == 0) { still = onLand = steps = nearLand = 0; lowest = 99; last = s.position(); }
        while (trailAt < way.size() - 1 && Math.hypot(way.get(trailAt).getX() + 0.5 - s.getX(), way.get(trailAt).getZ() + 0.5 - s.getZ()) < 2.5) trailAt++;
        var goal = way.get(trailAt);
        mc.player.setYRot((float) Math.toDegrees(Math.atan2(-(goal.getX() + 0.5 - s.getX()), goal.getZ() + 0.5 - s.getZ())));
        mc.player.setXRot(20);
        steps++;
        if (steps % 300 == 160) Screenshot.grab(mc.gameDirectory, String.format("causeway-%d-%d.png", at, steps), mc.gameRenderer.mainRenderTarget(), 1, m -> {});
        if (s.onGround() && !s.isInLava() && !s.level().getFluidState(s.blockPosition().below()).is(net.minecraft.tags.FluidTags.LAVA)) onLand++;
        lowest = Math.min(lowest, s.getBbHeight());
        if (steps % 20 == 0) { if (s.position().distanceTo(last) < 0.4) still++; last = s.position(); }
        boolean end = trailAt == way.size() - 1 && Math.hypot(goal.getX() + 0.5 - s.getX(), goal.getZ() + 0.5 - s.getZ()) < 3;
        if (!end && --steering > 0 && still < 8) return false;
        if (!end) {
            failed++;
            Vec3 to = Vec3.directionFromRotation(0, s.getYRot());
            var rooms = new StringBuilder("  room");
            for (int i = 0; i <= 4; i++) rooms.append(String.format(" %.1f", Giant.room(s, s.getBbWidth(), 0, 9, to, i)));
            log(rooms + String.format(" at y %.2f tall %.2f", s.getY(), s.getBbHeight()));
            server.execute(() -> {
                var l = server.getPlayerList().getPlayers().getFirst().level();
                for (int z = -3; z <= 3; z++) { var b = new StringBuilder("  ground from x " + (s.getBlockX() - 3) + ", z " + (s.getBlockZ() + z) + ":"); for (int x = -3; x <= 3; x++) { int[] k = column(l, s.getBlockX() + x, s.getBlockZ() + z, 31); b.append(k[0] == 2 ? "  ~ " : k[0] == 0 ? " ## " : " " + k[1] + " "); } log(b.toString()); }
            });
        }
        log((end ? "ok   " : "FAIL ") + "causeway " + which + ": reached point " + trailAt + " of " + (way.size() - 1) + " in " + steps / 20 + " s, on land " + 100 * onLand / steps + "% of it, stood still " + still + " s, lowest "
                + String.format("%.1f", lowest) + ", at " + String.format("%.1f %.1f %.1f", s.getX(), s.getY(), s.getZ()) + " going for " + goal.toShortString() + ", health " + mc.player.getHealth());
        return true;
    }

    private static Strider nearest(IntegratedServer server) {
        var p = server.getPlayerList().getPlayers().getFirst();
        Strider best = null;
        if (p.getVehicle() instanceof Strider s) return s;
        for (Entity e : p.level().getEntities(EntityTypes.STRIDER, p.getBoundingBox().inflate(40), Entity::isAlive))
            if (best == null || e.distanceTo(p) < best.distanceTo(p)) best = (Strider) e;
        return best;
    }

    private void tick(Minecraft mc) {
        if (!asked && mc.gui.screen() instanceof TitleScreen title) {
            asked = true;
            var settings = new LevelSettings("trial", GameType.CREATIVE, new LevelSettings.DifficultySettings(Difficulty.NORMAL, false, false), true, WorldDataConfiguration.DEFAULT);
            mc.createWorldOpenFlows().createFreshLevel("trial", settings, new WorldOptions(Long.getLong("trial.seed", 7), true, false), WorldPresets::createNormalWorldDimensions, title);
            return;
        }
        IntegratedServer server = mc.getSingleplayerServer();
        if (mc.level == null || mc.player == null || server == null) return;
        if (reel != null && ++frame % every == 0) {
            Screenshot.grab(mc.gameDirectory, String.format("%s-%03d.png", reel, frame / every), mc.gameRenderer.mainRenderTarget(), 1, m -> {});
            if (frame / every >= frames) reel = null;
        }
        if (reel != null || pause-- > 0) return;
        pause = 0;
        if (steering > 0 && !steer(mc, server)) return;
        steering = 0;
        while (at < lines.size()) {
            String line = lines.get(at++).strip();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] w = line.split("\\s+", 2);
            String rest = w.length > 1 ? w[1] : "";
            String[] a = rest.split("\\s+");
            switch (w[0]) {
                case "do" -> server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), rest));
                case "wait" -> pause = Integer.parseInt(rest);
                case "shot" -> Screenshot.grab(mc.gameDirectory, rest + ".png", mc.gameRenderer.mainRenderTarget(), 1, m -> {});
                case "film" -> { reel = a[0]; frames = Integer.parseInt(a[1]); every = a.length > 2 ? Integer.parseInt(a[2]) : 1; frame = 0; }
                case "view" -> mc.options.setCameraType(rest.equals("back") ? CameraType.THIRD_PERSON_BACK : rest.equals("front") ? CameraType.THIRD_PERSON_FRONT : CameraType.FIRST_PERSON);
                case "face" -> { mc.player.setYRot(Float.parseFloat(a[0])); mc.player.setXRot(Float.parseFloat(a[1])); }
                case "key" -> (a[0].equals("sneak") ? mc.options.keyShift : mc.options.keyUp).setDown(a[1].equals("on"));
                case "causeway" -> { trail = null; trailAt = 0; int n = Integer.parseInt(rest); server.execute(() -> findTrail(server, n)); steering = 1400; return; }
                case "seek" -> { int n = Integer.parseInt(rest); server.execute(() -> seek(server, n)); }
                case "give" -> server.execute(() -> server.getPlayerList().getPlayers().getFirst().setItemInHand(InteractionHand.MAIN_HAND,
                        rest.equals("nothing") ? net.minecraft.world.item.ItemStack.EMPTY : new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(net.minecraft.resources.Identifier.parse(rest)))));
                case "use" -> server.execute(() -> log("use: " + nearest(server).mobInteract(server.getPlayerList().getPlayers().getFirst(), InteractionHand.MAIN_HAND)));
                case "tell", "check" -> server.execute(() -> look(server, w[0].equals("check") ? a : null, rest));
                default -> throw new IllegalStateException(line);
            }
            if (pause > 0 || reel != null) return;
        }
        if (at == lines.size()) {
            at++;
            server.execute(() -> { log(failed == 0 ? "RESULT PASS" : "RESULT FAIL " + failed); mc.execute(mc::stop); });
        }
    }

    private void look(IntegratedServer server, String[] want, String rest) {
        var p = server.getPlayerList().getPlayers().getFirst();
        Strider s = nearest(server);
        if (s == null) { log(rest + ": no strider"); if (want != null) failed++; return; }
        Vec3 at = s.position();
        String is = String.format(Locale.ROOT, "strider %.1f %.2f %.1f size %.2f x %.2f, lava %s, cold %s; player %.1f %.2f %.1f health %.0f on %s", at.x, at.y, at.z, s.getBbWidth(), s.getBbHeight(),
                s.isInLava(), s.isSuffocating(), p.getX(), p.getY(), p.getZ(), p.getHealth(), p.getVehicle());
        if (want == null) { log(rest + ": " + is); return; }
        float h = ((Giant) s).elysium$height(1);
        boolean ok = switch (want[0]) {
            case "ridden" -> p.getVehicle() == s;
            case "afoot" -> p.getVehicle() == null && p.onGround() && !p.isInLava();
            case "low" -> h < Giant.STAND - 1;
            case "tall" -> h > Giant.STAND - 0.1;
            case "over" -> at.x > Double.parseDouble(want[1]);
            case "state" -> ((Giant) s).elysium$state() == Integer.parseInt(want[1]);
            case "saddled" -> s.isSaddled() == Boolean.parseBoolean(want[1]);
            case "hung" -> ((Giant) s).elysium$finery().items().size() == Integer.parseInt(want[1]);
            case "near" -> s.distanceTo(p) < Double.parseDouble(want[1]);
            case "unburnt" -> p.getRemainingFireTicks() <= 0 && p.getHealth() >= 20;
            case "height" -> Math.abs(at.y - Double.parseDouble(want[1])) < 0.3;
            default -> throw new IllegalStateException(rest);
        };
        if (!ok) failed++;
        log((ok ? "ok   " : "FAIL ") + rest + ": " + is);
    }
}
