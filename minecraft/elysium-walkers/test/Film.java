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
            server.execute(() -> { hills(server.overworld()); core = mech(server.overworld(), new BlockPos(0, G, -40)); });
            cmd(server, "tp @a 7 -56 -33 145 5");
        }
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
    int feet(IntegratedServer s) { return s.overworld().getBlockEntity(core) instanceof ConnectorEntity e && e.gait() != null ? e.gait().planted() : -1; }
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
