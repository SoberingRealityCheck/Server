package dev.elysium.earthtest;

import dev.elysium.atlas.gate.Gates;
import dev.elysium.atlas.orbit.Station;
import dev.elysium.earth.EarthSpawn;
import dev.elysium.earth.Land;
import dev.elysium.earth.gen.EarthGenerator;
import dev.elysium.earth.gen.TourPlaces;
import dev.elysium.earthtest.TourShots.Shot;
import io.github.pirut.chunks3.CubicLevel;
import io.github.pirut.chunks3.client.ClientCubeWorld;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * -Dearthtest.tour=NAME: opens the world NAME, or makes it, and leads the camera by itself through three things worth
 * seeing: a kindled fire beside a sleeping gate at dusk, a buried computer (-Delysium.earth.deep=x,z says where) and
 * the station under the ring. Goes round -Dearthtest.tour.rounds (3) times, then hands over the controls; so does any
 * movement key. /demo [fire|computer|station] starts it again.
 *
 * <p>For checks: -Dearthtest.tour.pictures=SECONDS takes a picture that often, and -Dearthtest.tour.quit=true closes the
 * game after the last round. -Dearthtest.tour.fullscreen=true fills the screen.
 */
final class Tour {
    private enum Spot {
        FIRE("The Estus fire", "Its dust drifts toward the nearest sleeping gate"),
        COMPUTER("The buried computer", "Its projectors still turn toward whoever steps into the light"),
        STATION("The station under the ring", "From the tip up to the open deck");
        final String title, line;
        Spot(String title, String line) { this.title = title; this.line = line; }
    }

    private final String name = System.getProperty("earthtest.tour");
    private final int rounds = Integer.getInteger("earthtest.tour.rounds", 3), pictures = Integer.getInteger("earthtest.tour.pictures", 0);

    private boolean asked, begun;
    private volatile boolean running;
    private volatile Spot spot = Spot.FIRE;
    /** The moves of this spot once the place is ready; null while the card shows. */
    private volatile List<Shot> shots;
    private volatile String broken;
    /** Told each move's name as it begins. */
    private volatile Consumer<String> cue = name -> {};
    private int shot, round;
    private double clock, pictured;
    private String picture;
    private Shot cued;
    private long before, cardSince;
    private float yaw, pitch;
    private final List<Long> frames = new ArrayList<>();
    /** Ticks since anything still had to be loaded or drawn. */
    private volatile int settled;
    private String last = "";

    void start() {
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        LevelRenderEvents.END_MAIN.register(context -> frame(Minecraft.getInstance()));
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, access) -> {
            var demo = ClientCommands.literal("demo").executes(c -> command(Spot.FIRE));
            for (Spot s : Spot.values()) demo.then(ClientCommands.literal(s.name().toLowerCase()).executes(c -> command(s)));
            dispatcher.register(demo);
        });
    }

    private int command(Spot from) {
        round = 0;
        // Not before the chat has closed itself.
        Minecraft.getInstance().schedule(() -> begin(Minecraft.getInstance(), from));
        return 1;
    }

    // The world -------------------------------------------------------------------------------------------------

    private void tick(Minecraft game) {
        if (!asked && game.gui.screen() instanceof TitleScreen title) {
            asked = true;
            game.options.pauseOnLostFocus = false;
            if (Boolean.getBoolean("earthtest.tour.fullscreen") && !game.getWindow().isFullscreen()) game.getWindow().toggleFullScreen();
            if (game.getLevelSource().levelExists(name)) game.createWorldOpenFlows().openWorld(name, () -> game.gui.setScreen(title));
            else PlayCamera.make(game, title, name);
            return;
        }
        LocalPlayer player = game.player;
        if (game.level == null || player == null || game.getSingleplayerServer() == null) return;
        if (!begun) {
            begun = true;
            begin(game, Spot.FIRE);
        }
        if (picture != null) {
            // Between frames, when a shader has finished with the last one.
            Screenshot.grab(game.gameDirectory, picture, game.gameRenderer.mainRenderTarget(), 1, saved -> {});
            picture = null;
        }
        if (!running) return;
        settle(game);
        if (!player.getAbilities().flying) {
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
        }
        player.setDeltaMovement(Vec3.ZERO);
        if (broken != null) {
            SurvivalTest.log("FAIL " + spot + ": " + broken);
            broken = null;
            next(game);
        } else if (shots == null) {
            if (game.gui.screen() == null) game.gui.setScreen(new Card());
        } else if (game.gui.screen() == null) {
            var o = game.options;
            if (o.keyUp.isDown() || o.keyDown.isDown() || o.keyLeft.isDown() || o.keyRight.isDown() || o.keyJump.isDown()) stop(game);
        }
    }

    private void settle(Minecraft game) {
        boolean busy;
        String far = "";
        if (CubicLevel.of(game.level) instanceof ClientCubeWorld cubes) {
            busy = cubes.renderer().pendingCount() > 8;
            // Under the ground the far land doesn't matter.
            if (spot == Spot.FIRE) far = cubes.far().drawnCount() + " of " + cubes.far().columnCount();
        } else {
            busy = !game.levelRenderer.hasRenderedAllSections();
            for (int i = -6; i <= 6 && !busy; i++) for (int j = -6; j <= 6; j++) busy |= !game.level.hasChunkAt(game.player.blockPosition().offset(i * 16, 0, j * 16));
        }
        settled = busy || !far.equals(last) ? 0 : settled + 1;
        last = far;
    }

    private void begin(Minecraft game, Spot at) {
        spot = at;
        shots = null;
        running = true;
        cardSince = System.nanoTime();
        if (!game.gui.hud.isHidden()) game.gui.hud.toggle();
        game.gui.setScreen(new Card());
        IntegratedServer server = game.getSingleplayerServer();
        Thread maker = new Thread(() -> {
            try {
                List<Shot> made = new Stage(game, server).ready(at);
                game.execute(() -> { if (running && spot == at) roll(game, made); });
            } catch (Throwable t) {
                t.printStackTrace();
                broken = String.valueOf(t);
            }
        }, "tour");
        maker.setDaemon(true);
        maker.start();
    }

    private void roll(Minecraft game, List<Shot> made) {
        SurvivalTest.log("ready " + spot + " after " + (System.nanoTime() - cardSince) / 1_000_000 + " ms");
        shot = 0;
        clock = pictured = 0;
        before = 0;
        frames.clear();
        shots = made;
        game.gui.setScreen(null);
    }

    private void next(Minecraft game) {
        report();
        Spot[] all = Spot.values();
        if (spot.ordinal() + 1 < all.length) { begin(game, all[spot.ordinal() + 1]); return; }
        if (++round < rounds) { begin(game, all[0]); return; }
        SurvivalTest.log("RESULT PASS the tour is over");
        stop(game);
        if (Boolean.getBoolean("earthtest.tour.quit")) game.stop();
    }

    private void stop(Minecraft game) {
        running = false;
        shots = null;
        game.gui.setScreen(null);
        if (game.gui.hud.isHidden()) game.gui.hud.toggle();
        game.player.sendSystemMessage(Component.literal("The controls are yours, in creative mode. /demo starts the tour again; /demo fire, /demo computer or /demo station starts it there."));
    }

    // The camera ------------------------------------------------------------------------------------------------

    private void frame(Minecraft game) {
        List<Shot> all = shots;
        LocalPlayer player = game.player;
        if (!running || all == null || player == null) return;
        long now = System.nanoTime();
        double step = before == 0 ? 0 : (now - before) / 1e9;
        before = now;
        frames.add(now);
        clock += step;
        while (clock > all.get(shot).seconds()) {
            clock -= all.get(shot).seconds();
            if (++shot >= all.size()) { shots = null; game.execute(() -> next(game)); return; }
        }
        Shot s = all.get(shot);
        if (s != cued) cue.accept((cued = s).name());
        Vec3 feet = s.feet().apply(clock), to = s.look().apply(clock).subtract(feet.add(0, player.getEyeHeight(), 0));
        float wantYaw = (float) Math.toDegrees(Math.atan2(-to.x, to.z)), wantPitch = (float) -Math.toDegrees(Math.atan2(to.y, Math.hypot(to.x, to.z)));
        // The head follows with a little delay; a cut has none.
        float follow = step == 0 || s.cut() && clock <= step ? 1 : (float) (1 - Math.exp(-step / 0.45));
        yaw += Mth.wrapDegrees(wantYaw - yaw) * follow;
        pitch += (wantPitch - pitch) * follow;
        // A torch in the first slot, nothing in the second.
        player.getInventory().setSelectedSlot(s.torch() ? 0 : 1);
        player.setPos(feet);
        player.xo = player.xOld = feet.x;
        player.yo = player.yOld = feet.y;
        player.zo = player.zOld = feet.z;
        player.setYRot(yaw);
        player.setXRot(pitch);
        player.yRotO = yaw;
        player.xRotO = pitch;
        player.setYHeadRot(yaw);
        double shown = clock;
        for (int i = 0; i < shot; i++) shown += all.get(i).seconds();
        if (pictures > 0 && shown - pictured >= pictures) {
            pictured = shown;
            picture = String.format("tour_%s_%03d_%s.png", spot.name().toLowerCase(), (int) shown, s.name());
        }
    }

    private void report() {
        if (frames.size() < 3) return;
        long[] times = new long[frames.size() - 1];
        for (int i = 0; i < times.length; i++) times[i] = frames.get(i + 1) - frames.get(i);
        Arrays.sort(times);
        SurvivalTest.log(String.format("%s: %.1f fps, slowest 1%% %.1f ms, worst %.1f ms", spot, times.length * 1e9 / (frames.getLast() - frames.getFirst()),
                times[(int) (times.length * 0.99)] / 1e6, times[times.length - 1] / 1e6));
        frames.clear();
    }

    /** What is shown while a place loads. */
    private final class Card extends Screen {
        Card() { super(Component.literal("Demo")); }
        @Override public boolean isPauseScreen() { return false; }
        @Override public boolean shouldCloseOnEsc() { return false; }
        @Override public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float delta) { g.fill(0, 0, width, height, 0xFF000000); }
        @Override public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
            super.extractRenderState(g, mx, my, delta);
            g.pose().pushMatrix();
            g.pose().translate(width / 2f, height / 2f - 24);
            g.pose().scale(2, 2);
            g.centeredText(font, spot.title, 0, 0, 0xFFE8E2D4);
            g.pose().popMatrix();
            g.centeredText(font, spot.line, width / 2, height / 2 + 4, 0xFF9A958A);
            g.centeredText(font, "Press a movement key at any time to take over", width / 2, height - 24, 0xFF5E5A52);
        }
    }

    // The places ------------------------------------------------------------------------------------------------

    /** Makes a place ready, on a thread of its own that may wait. */
    private final class Stage {
        private final Minecraft game;
        private final IntegratedServer server;
        private final Path kept;

        Stage(Minecraft game, IntegratedServer server) {
            this.game = game;
            this.server = server;
            kept = game.getLevelSource().getBaseDir().resolve(name).resolve("tour_fire.txt");
        }

        private <T> T on(Supplier<T> what) { return server.submit(what).join(); }
        private void run(String command) { on(() -> { server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), command); return null; }); }
        private EarthGenerator generator() { return (EarthGenerator) EarthSpawn.cubes(server.overworld()).generator(); }
        private int ground(int x, int z) { EarthGenerator g = generator(); return Land.await(g, () -> g.surfaceY(x, z)); }
        private ServerPlayer player() { return server.getPlayerList().getPlayers().getFirst(); }

        private void go(String dimension, Vec3 at) throws InterruptedException {
            run(String.format(java.util.Locale.ROOT, "execute in %s run tp @a %.2f %.2f %.2f", dimension, at.x, at.y, at.z));
            settled = 0;
            Thread.sleep(3000);
            long until = System.nanoTime() + Long.getLong("earthtest.tour.wait", 90) * 1_000_000_000L;
            // The far land goes on improving for long; it is good enough once it holds still for two seconds.
            while (settled < 40 && System.nanoTime() < until) Thread.sleep(100);
            if (settled < 40) SurvivalTest.log("not everything had loaded at " + dimension + " " + at);
        }

        List<Shot> ready(Spot at) throws Exception {
            run("gamemode creative @a");
            run("gamerule minecraft:advance_time false");
            run("gamerule minecraft:advance_weather false");
            run("gamerule minecraft:spawn_phantoms false");
            run("weather clear 1000000");
            // A day has 72000 ticks here and its light changes with the season, so dusk is counted back from the night's own mark.
            run("time set night");
            long night = on(() -> server.overworld().getOverworldClockTime());
            run("time set " + (night - 2000));
            run("clear @a");
            run("item replace entity @a hotbar.0 with minecraft:torch");
            List<Shot> made = switch (at) { case FIRE -> fire(); case COMPUTER -> computer(); case STATION -> station(); };
            String to = at == Spot.STATION ? "minecraft:the_end" : "minecraft:overworld";
            go(to, made.getFirst().feet().apply(0));
            return made;
        }

        private List<Shot> fire() throws Exception {
            BlockPos fire;
            Vec3 gate;
            if (Files.exists(kept)) {
                double[] n = Arrays.stream(Files.readString(kept).trim().split(" ")).mapToDouble(Double::parseDouble).toArray();
                fire = new BlockPos((int) n[0], (int) n[1], (int) n[2]);
                gate = new Vec3(n[3], n[4], n[5]);
            } else {
                BlockPos from = on(() -> server.overworld().getRespawnData().pos());
                Gates.Gate g = on(() -> Gates.nearestAsleep(server, from.getX(), from.getZ())).join();
                SurvivalTest.log("the tour's gate: " + g);
                go("minecraft:overworld", new Vec3(g.x() + 0.5, ground(g.x(), g.z()) + 12, g.z() + 0.5));
                BlockPos tear = on(() -> Gates.world().tear(g));
                if (tear == null) throw new IOException("no tear at " + g);
                gate = Vec3.atCenterOf(tear);
                fire = open(tear);
                SurvivalTest.log("the tour's fire: " + fire + ", tear " + tear);
                build(fire, gate);
                Files.writeString(kept, fire.getX() + " " + fire.getY() + " " + fire.getZ() + " " + gate.x + " " + gate.y + " " + gate.z);
            }
            // The ground under the camera's way, block by block, and between the blocks an even slope.
            int[][] height = new int[33][33];
            BlockPos middle = fire;
            for (int i = 0; i < 33; i++) for (int j = 0; j < 33; j++) height[i][j] = ground(middle.getX() + i - 16, middle.getZ() + j - 16) + 1;
            return TourShots.fire(Vec3.atBottomCenterOf(fire), gate, x -> z -> {
                double sum = 0;
                int n = 0;
                for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) {
                    double u = Math.clamp(x - 0.5 - middle.getX() + 16 + i, 0, 31.99), v = Math.clamp(z - 0.5 - middle.getZ() + 16 + j, 0, 31.99);
                    int a = (int) u, b = (int) v;
                    double s = u - a, t = v - b;
                    sum += (height[a][b] * (1 - s) + height[a + 1][b] * s) * (1 - t) + (height[a][b + 1] * (1 - s) + height[a + 1][b + 1] * s) * t;
                    n++;
                }
                return sum / n;
            });
        }

        /** Even, open ground 34 to 62 blocks from a tear, from which it can be seen. */
        private BlockPos open(BlockPos tear) {
            record Try(BlockPos at, double bad) {}
            List<Try> all = new ArrayList<>();
            for (int far = 34; far <= 62; far += 4) for (int k = 0; k < 32; k++) {
                double turn = Math.PI * 2 * k / 32, dx = Math.cos(turn), dz = Math.sin(turn);
                int x = tear.getX() + (int) (dx * far), z = tear.getZ() + (int) (dz * far), y = ground(x, z) + 1;
                double bad = Math.abs(far - 44) * 0.05;
                for (int i = -4; i <= 4; i += 2) for (int j = -4; j <= 4; j += 2) bad += Math.pow(Math.abs(ground(x + i, z + j) + 1 - y), 1.5) * 0.4;
                for (int r = 6; r <= 14; r += 2) bad += Math.max(0, Math.abs(ground(x + (int) (dx * r), z + (int) (dz * r)) + 1 - y) - 1) * 0.5;
                BlockPos at = new BlockPos(x, y, z);
                bad += on(() -> {
                    ServerLevel level = server.overworld();
                    double worse = 0;
                    if (!level.getBlockState(at.below()).isSolidRender() || !level.getFluidState(at).isEmpty()) worse += 100;
                    for (BlockPos p : BlockPos.betweenClosed(at.offset(-3, 1, -3), at.offset(3, 7, 3))) if (!level.getBlockState(p).isAir()) worse += 1;
                    Vec3 eye = Vec3.atBottomCenterOf(at).add(dx * 2.8, 1.62, dz * 2.8), start = Vec3.atBottomCenterOf(at).add(dx * 13, 2.2, dz * 13);
                    if (blocked(level, eye, Vec3.atCenterOf(tear).add(0, 2, 0), 3)) worse += 12;
                    if (blocked(level, start, eye, 0)) worse += 30;
                    return worse;
                });
                all.add(new Try(at, bad));
            }
            Try best = all.stream().min(Comparator.comparingDouble(Try::bad)).orElseThrow();
            SurvivalTest.log("the fire's place scores " + best.bad);
            return best.at;
        }

        private boolean blocked(ServerLevel level, Vec3 a, Vec3 b, double spare) {
            BlockHitResult hit = level.clip(new ClipContext(a, b, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, net.minecraft.world.phys.shapes.CollisionContext.empty()));
            return hit.getType() != HitResult.Type.MISS && hit.getLocation().distanceTo(b) > spare;
        }

        /** A worn patch with the kindled fire in the middle, and a plain one beside it. */
        private void build(BlockPos fire, Vec3 gate) {
            Vec3 side = new Vec3(-(gate.z - fire.getZ()), 0, gate.x - fire.getX()).normalize().scale(5.5);
            BlockPos beside = new BlockPos(fire.getX() + (int) Math.round(side.x), 0, fire.getZ() + (int) Math.round(side.z));
            BlockPos plain = beside.atY(ground(beside.getX(), beside.getZ()) + 1);
            on(() -> {
                ServerLevel level = server.overworld();
                for (BlockPos middle : new BlockPos[]{fire, plain}) for (int i = -3; i <= 3; i++) for (int j = -3; j <= 3; j++) {
                    int far = i * i + j * j;
                    if (far > 10) continue;
                    BlockPos p = middle.offset(i, 0, j);
                    for (int up = 0; up < 3; up++) {
                        BlockState s = level.getBlockState(p.above(up));
                        if (!s.isAir() && s.getCollisionShape(level, p.above(up)).isEmpty()) level.setBlock(p.above(up), Blocks.AIR.defaultBlockState(), 2);
                    }
                    if (far <= 4 + level.getRandom().nextInt(4) && level.getBlockState(p.below()).isSolidRender()) level.setBlockAndUpdate(p.below(), Blocks.COARSE_DIRT.defaultBlockState());
                }
                for (BlockPos p : new BlockPos[]{fire, plain}) level.setBlockAndUpdate(p, Blocks.CAMPFIRE.defaultBlockState());
                ItemStack ash = new ItemStack(Items.GLOWSTONE_DUST, 1);
                ServerPlayer hand = player();
                ItemStack held = hand.getMainHandItem();
                hand.setItemInHand(InteractionHand.MAIN_HAND, ash);
                hand.gameMode.useItemOn(hand, level, ash, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(fire), Direction.UP, fire, false));
                hand.setItemInHand(InteractionHand.MAIN_HAND, held);
                SurvivalTest.log("the fire is " + level.getBlockState(fire));
                return null;
            });
        }

        private List<Shot> computer() throws Exception {
            EarthGenerator g = generator();
            TourPlaces.Computer c = Land.await(g, () -> TourPlaces.computer(g, server.overworld().getSeed()));
            SurvivalTest.log("the tour's computer: " + c.x() + " " + c.floor() + " " + c.z() + ", radius " + c.radius() + ", rooms " + c.rooms());
            EntityType<?> legs = BuiltInRegistries.ENTITY_TYPE.getValue(net.minecraft.resources.Identifier.fromNamespaceAndPath("elysium_longlegs", "longlegs"));
            List<Shot> made = TourShots.computer(c, t -> beast(legs));
            Vec3[] lair = TourShots.lair(c);
            cue = name -> { if (name.equals("computer-beast")) new Thread(() -> stir(legs, lair), "tour longlegs").start(); };
            return made;
        }

        /** One longlegs, and something that falls near it now and then, so that it comes to feel for it. */
        private void stir(EntityType<?> legs, Vec3[] lair) {
            ServerLevel level = server.overworld();
            on(() -> {
                level.getEntities(legs, new AABB(lair[0], lair[1]).inflate(60), e -> true).forEach(Entity::discard);
                Entity made = legs.spawn(level, BlockPos.containing(lair[0]), EntitySpawnReason.COMMAND);
                SurvivalTest.log("a longlegs at " + lair[0] + ": " + made);
                return null;
            });
            try {
                for (int i = 0; i < 4; i++) {
                    Thread.sleep(i == 0 ? 2500 : 3500);
                    on(() -> {
                        level.gameEvent(null, GameEvent.PROJECTILE_LAND, lair[1]);
                        level.playSound(null, BlockPos.containing(lair[1]), SoundEvents.DEEPSLATE_FALL, SoundSource.BLOCKS, 1.2f, 0.8f);
                        return null;
                    });
                }
            } catch (InterruptedException over) {
                Thread.currentThread().interrupt();
            }
        }

        /** Where the nearest longlegs in sight is, for the camera. */
        private Vec3 beast(EntityType<?> legs) {
            LocalPlayer me = game.player;
            return game.level.getEntitiesOfClass(Entity.class, me.getBoundingBox().inflate(48), e -> e.getType() == legs && me.hasLineOfSight(e)).stream()
                    .min(Comparator.comparingDouble(e -> e.distanceToSqr(me))).map(e -> e.position().add(0, e.getBbHeight() / 2, 0)).orElse(null);
        }

        private List<Shot> station() {
            if (!on(() -> Station.fits(server.getLevel(net.minecraft.world.level.Level.END)))) throw new IllegalStateException("this End is too low for the station");
            return TourShots.station(server.overworld().getSeed());
        }
    }
}
