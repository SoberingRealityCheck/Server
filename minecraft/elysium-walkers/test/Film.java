import dev.elysium.walkers.*;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.*;
import dev.ryanhcode.sable.sublevel.*;
import java.lang.Math;
import java.util.*;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.*;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.synth.SimplexNoise;
import net.minecraft.world.phys.*;
import org.joml.Vector3d;

/** In the real client: a player climbs into a mech, right-clicks it awake and drives it with the keys, while pictures are taken. */
public final class Film implements ClientModInitializer {
    int t = -1, taken; boolean asked; BlockPos core; UUID mech; String reel; Vec3 cam;
    static final int G = -60;

    @Override public void onInitializeClient() { ClientTickEvents.END_CLIENT_TICK.register(mc -> { try { tick(mc); } catch (Throwable e) { e.printStackTrace(); say("RESULT FAIL"); mc.stop(); } }); }
    static void say(String s) { System.out.println("[film] " + s); }
    static void cmd(IntegratedServer s, String c) { s.execute(() -> s.getCommands().performPrefixedCommand(s.createCommandSourceStack().withSuppressedOutput(), c)); }

    void tick(Minecraft mc) {
        if (!asked && mc.gui.screen() instanceof TitleScreen title) {
            asked = true;
            var settings = new LevelSettings("film", GameType.CREATIVE, new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false), true, WorldDataConfiguration.DEFAULT);
            mc.createWorldOpenFlows().createFreshLevel("film", settings, new WorldOptions(7, false, false), l -> l.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), title);
            return;
        }
        IntegratedServer server = mc.getSingleplayerServer();
        if (mc.level == null || mc.player == null || server == null) return;
        t++;
        if (t == 5) {
            cmd(server, "gamerule advance_time false"); cmd(server, "time set 2500"); cmd(server, "gamerule spawn_mobs false");
            if (!mc.gui.hud.isHidden()) mc.gui.hud.toggle();
            if (System.getProperty("film.herd") == null && System.getProperty("film.land") == null) server.execute(() -> { hills(server.overworld()); core = mech(server.overworld(), new BlockPos(0, G, -40)); });
            cmd(server, "tp @a 7 -56 -33 145 5");
        }
        if (System.getProperty("film.herd") != null) { herd(mc, server, System.getProperty("film.herd").split(",")); return; }
        if (System.getProperty("film.land") != null) { land(mc, server, System.getProperty("film.land").split(",")); return; }
        if (System.getProperty("film.bot") != null) { bot(mc, server, System.getProperty("film.bot")); return; }
        if (Boolean.getBoolean("film.remote")) { remote(mc, server); return; }
        if (Boolean.getBoolean("film.stand")) { stand(mc, server); return; }
        if (Boolean.getBoolean("film.outside")) { outside(mc, server); return; }
        if (t == 70) shot(mc, "built");
        if (t == 75) cmd(server, "tp @a 0.5 " + (G + 9) + " -38 180 60");
        if (t == 90) click(mc, core);
        if (t == 110) {
            SubLevelContainer all = SubLevelContainer.getContainer(mc.level);
            for (SubLevel s : all.getAllSubLevels()) if (mc.level.getBlockState(s.getPlot().getCenterBlock()).is(ElysiumWalkers.CONNECTOR)) { mech = s.getUniqueId(); core = s.getPlot().getCenterBlock(); }
            say("parts seen by the client: " + all.getAllSubLevels().size() + ", mech " + (mech != null));
            click(mc, core.offset(0, 0, 2));
        }
        if (t == 125) { say("riding " + mc.player.getVehicle()); shot(mc, "cockpit"); mc.options.setCameraType(CameraType.THIRD_PERSON_BACK); cmd(server, "tick rate 7"); mc.player.setYRot(35); mc.player.setXRot(12); }
        if (t == 128) { mc.options.keyUp.setDown(true); reel = "walk"; }
        if (t > 128 && t % 25 == 0) say(t + " " + where(mc) + " gait feet " + feet(server));
        if (t == 260) { mc.options.keyLeft.setDown(true); }
        if (t == 300) { mc.options.keyLeft.setDown(false); mc.options.keySprint.setDown(true); }
        if (t == 340) { mc.options.keySprint.setDown(false); mc.options.keyUp.setDown(false); mc.options.keyJump.setDown(true); }
        if (t == 362) mc.options.keyJump.setDown(false);
        if (t == 410) { reel = null; mc.options.setCameraType(CameraType.FIRST_PERSON); }
        if (t == 414) shot(mc, "pilot");
        if (t == 416) { say("RESULT PASS"); mc.stop(); }
        if (reel != null) { if (t % 2 == 0) Screenshot.grab(mc.gameDirectory, String.format("%s_%04d.png", reel, taken++), mc.gameRenderer.mainRenderTarget(), 1, m -> {}); }
    }

    boolean good = true; Vector3d mark; Vec3 stood; int slot;
    void check(String what, boolean ok, Object detail) { good &= ok; say((ok ? "ok   " : "FAIL ") + what + " (" + detail + ")"); }
    Vector3d mech(Minecraft mc) { return new Vector3d(SubLevelContainer.getContainer(mc.level).getSubLevel(mech).logicalPose().position()); }

    /** The remote, a leg moved by hand, and leaving the seat with the walk key down, all through the client's own keys. */
    void remote(Minecraft mc, IntegratedServer server) {
        KeyMapping limb = KeyMapping.get("key.elysium_walkers.limb_2");
        if (t == 75) cmd(server, "tp @a 0.5 " + (G + 9) + " -38 180 60");
        if (t == 90) click(mc, core);
        if (t == 105) {
            for (SubLevel s : SubLevelContainer.getContainer(mc.level).getAllSubLevels()) if (mc.level.getBlockState(s.getPlot().getCenterBlock()).is(ElysiumWalkers.CONNECTOR)) { mech = s.getUniqueId(); core = s.getPlot().getCenterBlock(); }
            cmd(server, "item replace entity @a weapon.mainhand with elysium_walkers:remote_controller");
        }
        if (t == 115) click(mc, core.offset(0, 0, 2));
        if (t == 125) { check("the remote is paired", RemoteItem.paired(mc.player.getMainHandItem()) != null, mc.player.getMainHandItem()); cmd(server, "tp @a 12 " + G + " -30 120 0"); }
        if (t == 145) { mc.gameMode.useItem(mc.player, net.minecraft.world.InteractionHand.MAIN_HAND); mark = mech(mc); stood = mc.player.position(); mc.options.keyUp.setDown(true); }
        if (t == 144 || t == 149 || t == 303 || t == 309) mc.gui.hud.toggle(); // the line over the hotbar
        if (t == 148) shot(mc, "greeting");
        if (t == 307) shot(mc, "seat");
        if (t == 200) {
            check("the remote walks the mech", mech(mc).distance(mark) > 5, mech(mc).distance(mark)); check("and not the player", mc.player.position().distanceTo(stood) < 0.2, mc.player.position().distanceTo(stood));
            shot(mc, "remote"); mc.options.keyUp.setDown(false);
        }
        if (t == 220) { slot = mc.player.getInventory().getSelectedSlot(); limb.setDown(true); KeyMapping.click(com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM.getOrCreate(com.mojang.blaze3d.platform.InputConstants.KEY_2)); }
        if (t == 250) { check("a leg lifts by remote", feet(server) == 1, feet(server) + " feet down"); check("the number key left the hand alone", mc.player.getInventory().getSelectedSlot() == slot, mc.player.getInventory().getSelectedSlot()); shot(mc, "limb"); limb.setDown(false); }
        if (t == 270) { mc.gameMode.useItem(mc.player, net.minecraft.world.InteractionHand.MAIN_HAND); stood = mc.player.position(); mark = mech(mc); mc.options.keyUp.setDown(true); }
        if (t == 285) { mc.options.keyUp.setDown(false); check("switched off, the player walks again", mc.player.position().distanceTo(stood) > 1, mc.player.position().distanceTo(stood)); check("and the mech doesn't", mech(mc).distance(mark) < 1.5, mech(mc).distance(mark)); }
        if (t == 290) { cmd(server, "clear @a"); Vector3d p = mech(mc); cmd(server, String.format("tp @a %.1f %.1f %.1f", p.x, p.y + 3, p.z + 3)); }
        if (t == 296) click(mc, core.offset(0, 0, 2));
        if (t == 305) { check("in the seat", mc.player.getVehicle() instanceof PilotSeat, mc.player.getVehicle()); mc.options.keyUp.setDown(true); }
        if (t == 335) mc.options.keyShift.setDown(true);
        if (t == 338) { mc.options.keyShift.setDown(false); mc.options.keyUp.setDown(false); }
        if (t == 345) { check("out of the seat", !mc.player.isPassenger(), mc.player.position()); mark = mech(mc); }
        if (t == 385) { check("it walks on alone", mech(mc).distance(mark) > 5, mech(mc).distance(mark)); shot(mc, "alone"); }
        if (t == 390) { say("RESULT " + (good ? "PASS" : "FAIL")); mc.stop(); }
    }

    /** Several of the Zoo in a row, seen from the front: left alone for a while, then all told to walk. Their tempers are N, N + 1 and so on with -Delysium_walkers.temper=N. */
    private final List<BlockPos> herd = new ArrayList<>();
    void herd(Minecraft mc, IntegratedServer server, String[] kinds) {
        int gap = Integer.getInteger("film.gap", 15), alone = Integer.getInteger("film.alone", 420), walk = Integer.getInteger("film.walk", 160);
        double wide = gap * (kinds.length - 1) / 2.0, far = Double.parseDouble(System.getProperty("film.far", "26"));
        if (t == 20) cmd(server, "gamemode spectator @a");
        if (t == 40) server.execute(() -> { for (int i = 0; i < kinds.length; i++) say(Trial.use(server.overworld(), Zoo.build(server.overworld(), new BlockPos((int) Math.round(i * gap - wide), G, -46), kinds[i], 3))); });
        if (t == 80) { for (SubLevel s : SubLevelContainer.getContainer(mc.level).getAllSubLevels()) { BlockPos b = s.getPlot().getCenterBlock(); if (mc.level.getBlockState(b).is(ElysiumWalkers.CONNECTOR)) { herd.add(b); mech = s.getUniqueId(); } } cmd(server, "tick rate 6"); }
        if (t > 80 + alone) server.execute(() -> { for (BlockPos b : herd) if (server.overworld().getBlockEntity(b) instanceof ConnectorEntity e && e.gait() != null) e.gait().steer(new Gait.Drive(1, 0, false, false, new PilotPayload(2, false, false, false, 0, 0, 0, new org.joml.Vector3f(), 0))); });
        if (t > 80 && t % 100 == 0) server.execute(() -> { for (BlockPos b : herd) if (server.overworld().getBlockEntity(b) instanceof ConnectorEntity e && e.gait() != null) say(t + " " + e.gait().mood()); });
        double z = -46 + Math.max(0, t - 80 - alone) * 0.14;
        mc.options.fov().set(Integer.getInteger("film.fov", 50));
        look(mc, new Vec3(far * 0.45, G + 6, z + far), new Vec3(0, G + Integer.getInteger("film.high", 3), z));
        if (t > 82) Screenshot.grab(mc.gameDirectory, String.format("side_%04d.png", taken++), mc.gameRenderer.mainRenderTarget(), 1, m -> {});
        if (t == 80 + alone + walk) { say("RESULT PASS"); mc.stop(); }
    }

    /** LAND,KIND: one body told to walk straight on over one of the lands of Course, seen from behind and above. */
    void land(Minecraft mc, IntegratedServer server, String[] what) {
        if (t == 10) cmd(server, "gamemode spectator @a");
        if (t < 90) look(mc, new Vec3(0, G + 30, 20), new Vec3(0, G, 60));
        if (t == 50) server.execute(() -> new Course().lay(server.overworld(), what[0], Integer.getInteger("film.seed", 1), 0));
        if (t == 70) server.execute(() -> say(Trial.use(server.overworld(), what[1].equals("quad") ? Course.quad(server.overworld(), new BlockPos(0, G, 2)) : Zoo.build(server.overworld(), new BlockPos(0, G, 2), what[1], 3))));
        if (t == 90) { for (SubLevel s : SubLevelContainer.getContainer(mc.level).getAllSubLevels()) { BlockPos b = s.getPlot().getCenterBlock(); if (mc.level.getBlockState(b).is(ElysiumWalkers.CONNECTOR)) { core = b; mech = s.getUniqueId(); } } cmd(server, "tick rate 7"); }
        if (t <= 92) return;
        server.execute(() -> { if (server.overworld().getBlockEntity(core) instanceof ConnectorEntity e && e.gait() != null) e.gait().steer(new Gait.Drive(1, 0, false, false, new PilotPayload(3, false, false, false, 0, 0, 0, new org.joml.Vector3f(), 0))); });
        Vector3d p = mech(mc); Vec3 at = new Vec3(p.x, G + 5, p.z + 5);
        cam = cam == null ? at : cam.lerp(at, 0.06);
        mc.options.fov().set(50);
        look(mc, cam.add(-9, 24, -24), cam);
        Screenshot.grab(mc.gameDirectory, String.format("side_%04d.png", taken++), mc.gameRenderer.mainRenderTarget(), 1, m -> {});
        if (t % 40 == 0) say(t + " at " + p);
        if (t == 92 + Integer.getInteger("film.until", 400)) { say("RESULT PASS"); mc.stop(); }
    }

    /** One body of the Zoo from the side: starts, walks, stops. A sixth of full speed, so that every tick of the game is a picture. */
    void bot(Minecraft mc, IntegratedServer server, String kind) {
        if (t == 60) {
            cmd(server, "gamemode spectator @a"); cmd(server, "fill -14 " + G + " -56 14 " + (G + 16) + " -34 air");
            server.execute(() -> { BlockPos c = kind.equals("old") ? Trial.build(server.overworld(), new BlockPos(0, G, -46), 2) : Zoo.build(server.overworld(), new BlockPos(0, G, -46), kind, 3); System.out.println("[film] " + Trial.use(server.overworld(), c)); });
        }
        if (t < 75) look(mc, new Vec3(14, G + 7, -40), new Vec3(0, G + 5, -46));
        if (t == 90) {
            for (SubLevel s : SubLevelContainer.getContainer(mc.level).getAllSubLevels()) if (mc.level.getBlockState(s.getPlot().getCenterBlock()).is(ElysiumWalkers.CONNECTOR)) { mech = s.getUniqueId(); core = s.getPlot().getCenterBlock(); }
            cmd(server, "tick rate 6");
        }
        if (t > 90) {
            Vector3d p = SubLevelContainer.getContainer(mc.level).getSubLevel(mech).logicalPose().position();
            if (mark == null) mark = new Vector3d(p); else mark.lerp(p, 0.15);
            int until = Integer.getInteger("film.until", 260);
            if (t == 100 || t == until - 45) { int power = t == 100 ? 1 : 0; server.execute(() -> server.overworld().setBlockAndUpdate(core.north(), (power == 1 ? Blocks.REDSTONE_BLOCK : Blocks.AIR).defaultBlockState())); }
            double far = Double.parseDouble(System.getProperty("film.far", "13")), a = 0.35 + (t - 90) * 0.002;
            look(mc, new Vec3(mark.x + far * Math.cos(a), G + 4.5, mark.z + far * Math.sin(a)), new Vec3(mark.x, G + 4.2, mark.z));
            Screenshot.grab(mc.gameDirectory, String.format("side_%04d.png", taken++), mc.gameRenderer.mainRenderTarget(), 1, m -> {});
            if (t == until) { say("RESULT PASS"); mc.stop(); }
        }
    }

    /** Somebody standing on the back of a walking mech: their own legs must be still until they walk. */
    private double still, walked;
    void stand(Minecraft mc, IntegratedServer server) {
        if (t == 60) { cmd(server, "gamemode creative @a"); cmd(server, "fill -14 " + G + " -56 14 " + (G + 16) + " -34 air"); server.execute(() -> Trial.use(server.overworld(), Trial.build(server.overworld(), new BlockPos(0, G, -46), 4))); }
        if (t == 90) {
            for (SubLevel s : SubLevelContainer.getContainer(mc.level).getAllSubLevels()) if (mc.level.getBlockState(s.getPlot().getCenterBlock()).is(ElysiumWalkers.CONNECTOR)) { mech = s.getUniqueId(); core = s.getPlot().getCenterBlock(); }
            Vector3d p = mech(mc);
            mc.player.getAbilities().flying = false;
            cmd(server, String.format(Locale.ROOT, "tp @a %.2f %.2f %.2f 0 20", p.x, p.y + 3, p.z));
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        }
        if (t == 110) { mark = mech(mc); server.execute(() -> server.overworld().setBlockAndUpdate(core.north(), Blocks.REDSTONE_BLOCK.defaultBlockState())); }
        if (t > 150 && t <= 190) still += mc.player.walkAnimation.speed() / 40;
        if (t == 190) { shot(mc, "stand"); check("aboard a walking mech", mech(mc).distance(mark) > 5 && mech(mc).distance(new Vector3d(mc.player.getX(), mc.player.getY(), mc.player.getZ())) < 6, where(mc)); check("standing legs are still", still < 0.1, still); mc.options.keyUp.setDown(true); }
        if (t > 193 && t <= 197) walked += mc.player.walkAnimation.speed() / 4;
        if (t == 198) { mc.options.keyUp.setDown(false); check("walking legs walk", walked > 0.4, walked); say("RESULT " + (good ? "PASS" : "FAIL")); mc.stop(); }
    }

    /** The same mech from outside, walked by redstone. */
    void outside(Minecraft mc, IntegratedServer server) {
        if (t == 60) { cmd(server, "gamemode spectator @a"); look(mc, new Vec3(9, G + 5, -27), new Vec3(0, G + 5.5, -40)); }
        if (t == 80) shot(mc, "built");
        if (t == 81) cmd(server, "gamemode creative @a");
        if (t == 85) cmd(server, "tp @a 0.5 " + (G + 9) + " -38 180 60");
        if (t == 100) click(mc, core);
        if (t == 114) cmd(server, "gamemode spectator @a");
        if (t == 120) {
            for (SubLevel s : SubLevelContainer.getContainer(mc.level).getAllSubLevels()) if (mc.level.getBlockState(s.getPlot().getCenterBlock()).is(ElysiumWalkers.CONNECTOR)) { mech = s.getUniqueId(); core = s.getPlot().getCenterBlock(); }
            server.execute(() -> server.overworld().setBlockAndUpdate(core.north(), Blocks.REDSTONE_BLOCK.defaultBlockState()));
            cmd(server, "tick rate 6");
            reel = "side";
        }
        if (t > 120) {
            Vector3d p = SubLevelContainer.getContainer(mc.level).getSubLevel(mech).logicalPose().position();
            double a = (t - 120) * 0.012 + 0.5;
            look(mc, new Vec3(p.x + 13 * Math.cos(a), p.y + 1.5, p.z + 13 * Math.sin(a)), new Vec3(p.x, p.y - 1.8, p.z));
            Screenshot.grab(mc.gameDirectory, String.format("side_%04d.png", taken++), mc.gameRenderer.mainRenderTarget(), 1, m -> {});
        }
        if (t == Integer.getInteger("film.until", 270)) { say("RESULT PASS"); mc.stop(); }
    }
    void look(Minecraft mc, Vec3 from, Vec3 to) {
        mc.player.setPos(from.x, from.y - 1.62, from.z);
        Vec3 d = to.subtract(from);
        mc.player.setYRot((float) Math.toDegrees(Math.atan2(d.z, d.x)) - 90); mc.player.setXRot((float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance())));
        mc.player.setDeltaMovement(Vec3.ZERO);
    }

    String where(Minecraft mc) {
        SubLevel s = SubLevelContainer.getContainer(mc.level).getSubLevel(mech);
        if (s == null) return "gone";
        Vector3d p = s.logicalPose().position(), up = s.logicalPose().orientation().transform(new Vector3d(0, 1, 0));
        return String.format("at %.1f %.1f %.1f, tilt %.0f, pilot %s", p.x, p.y - G, p.z, Math.toDegrees(Math.acos(Math.min(1, up.y))), mc.player.isPassenger());
    }
    /** Asked on the server's own thread: from any other, block entities read as missing. */
    int feet(IntegratedServer s) { return s.submit(() -> s.overworld().getBlockEntity(core) instanceof ConnectorEntity e && e.gait() != null ? e.gait().planted() : -1).join(); }
    void shot(Minecraft mc, String n) { Screenshot.grab(mc.gameDirectory, n + ".png", mc.gameRenderer.mainRenderTarget(), 1, m -> {}); }
    void click(Minecraft mc, BlockPos b) {
        var r = mc.gameMode.useItemOn(mc.player, net.minecraft.world.InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(b), Direction.UP, b, false));
        say("click " + mc.level.getBlockState(b) + " " + r);
    }

    static void hills(ServerLevel w) {
        SimplexNoise n = new SimplexNoise(RandomSource.create(11));
        for (int x = -50; x <= 50; x++) for (int z = -56; z <= 70; z++) {
            double edge = Math.clamp((z + 30) / 14.0, 0, 1);
            int top = (int) Math.round(Math.max(0, (n.getValue(x / 30.0, z / 30.0) + 0.4 * n.getValue(x / 11.0, z / 11.0) + 0.6) * 3 * edge));
            for (int y = 0; y < top; y++) w.setBlock(new BlockPos(x, G + y, z), (y == top - 1 ? Blocks.GRASS_BLOCK : Blocks.DIRT).defaultBlockState(), 2);
        }
    }

    /** A two-legged mech about ten blocks tall, facing south. */
    static BlockPos mech(ServerLevel w, BlockPos at) {
        BlockState plank = Blocks.SPRUCE_PLANKS.defaultBlockState(), hull = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getValue(net.minecraft.resources.Identifier.withDefaultNamespace("waxed_exposed_cut_copper")).defaultBlockState(), log = Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState(), iron = Blocks.IRON_BLOCK.defaultBlockState();
        int y = 6;
        for (int x = -1; x <= 1; x++) for (int z = -2; z <= 2; z++) w.setBlock(at.offset(x, y, z), plank, 3);
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
            w.setBlock(at.offset(x, y + 1, z), hull, 3);
            if (Math.abs(x) == 2 || z == -2) w.setBlock(at.offset(x, y + 2, z), hull, 3);
            if (z == -2 || Math.abs(x) == 2 && z < 1) w.setBlock(at.offset(x, y + 3, z), z == -2 ? hull : Blocks.GLASS.defaultBlockState(), 3);
            if (z < 1) w.setBlock(at.offset(x, y + 4, z), hull, 3);
        }
        BlockPos core = at.offset(0, y + 2, -1);
        w.setBlock(core, ElysiumWalkers.CONNECTOR.defaultBlockState().setValue(ConnectorBlock.FACING, Direction.SOUTH), 3);
        w.setBlock(core.offset(0, 0, 2), ElysiumWalkers.CONTROLS.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, Direction.SOUTH), 3);
        for (int s = -2; s <= 2; s += 4) {
            BlockPos hip = at.offset(s, y, 0);
            w.setBlock(hip, ElysiumWalkers.JOINT.defaultBlockState(), 3);
            w.setBlock(hip.below(), iron, 3); w.setBlock(hip.below(2), log, 3);
            w.setBlock(hip.below(3), ElysiumWalkers.JOINT.defaultBlockState(), 3);
            w.setBlock(hip.below(4), iron, 3); w.setBlock(hip.below(5), log, 3);
            w.setBlock(hip.below(6), ElysiumWalkers.FEET[2].defaultBlockState(), 3);
        }
        // Lines from the hull to each foot, for the look of the cords.
        for (int s = -1; s <= 1; s += 2) {
            BlockPos top = at.offset(3 * s, y + 1, 1), shin = at.offset(3 * s, 1, 0);
            Direction out = s > 0 ? Direction.EAST : Direction.WEST;
            BlockState wire = ElysiumWalkers.WIRE_MOUNT.defaultBlockState().setValue(LinkBlock.FACING, out);
            w.setBlock(top, wire, 3); w.setBlock(shin, wire, 3);
            w.setBlock(top.offset(0, 0, -1), ElysiumWalkers.AMETHYST_LINK.defaultBlockState().setValue(LinkBlock.FACING, out), 3);
            LinkEntity end = (LinkEntity) w.getBlockEntity(shin);
            end.join((LinkEntity) w.getBlockEntity(top));
            if (s > 0) end.paint(net.minecraft.world.item.DyeColor.RED);
        }
        return core;
    }
}
