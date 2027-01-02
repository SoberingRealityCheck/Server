import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;

/** Leaving the game in a seat aboard a moving raft and coming back, in the real client: first in a minecart that belongs to the raft, then on a pig standing on its deck. Needs only Sable. */
public class Rejoin implements ClientModInitializer {
    enum Step { NEW, GO, SIT, LEAVE, OPEN, CHECK }
    private Step step = Step.NEW;
    private int wait, settled, ride = Integer.getInteger("rejoin.ride", 0);
    private boolean ok = true, done;

    @Override public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> { try { tick(mc); } catch (Throwable e) { e.printStackTrace(); say("RESULT FAIL"); mc.stop(); } });
    }

    static void say(String s) { System.out.println("[rejoin] " + s); }
    private String what() { return ride == 1 ? "pig" : SEAT ? "Create seat" : "minecart"; }

    private void tick(Minecraft mc) {
        if (done) return;
        if (mc.gui.screen() instanceof DisconnectedScreen) { say(what() + ": KICKED while joining"); say("RESULT FAIL"); done = true; mc.stop(); return; }
        if (wait > 0) { wait--; return; }
        switch (step) {
            case NEW -> {
                if (!(mc.gui.screen() instanceof TitleScreen title)) return;
                var settings = new LevelSettings("Rejoin", GameType.CREATIVE, new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false), true, WorldDataConfiguration.DEFAULT);
                mc.createWorldOpenFlows().createFreshLevel("rejoin", settings, new WorldOptions(7, false, false), x -> x.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), title);
                next(Step.GO, 40);
            }
            case GO -> { // with -Drejoin.in=DIMENSION,Y somewhere else than the flat overworld, for the cube engine: a stone floor in the air there
                if (mc.player == null || mc.getSingleplayerServer() == null) return;
                if (IN != null) command(mc, "execute in " + IN[0] + " run tp @a 4.5 " + (y() + 3) + " 4.5");
                next(Step.SIT, IN == null ? 0 : 60);
            }
            case SIT -> {
                if (mc.player == null || mc.getSingleplayerServer() == null) return;
                mc.getSingleplayerServer().executeBlocking(() -> {
                    ServerPlayer p = player(mc);
                    ServerLevel l = p.level();
                    if (raft(l) == null) {
                        String in = "execute in " + l.dimension().identifier() + " run ", box = " 2 " + y() + " 2 6 " + (y() + 1) + " 6";
                        command(mc, "gamerule spawn_mobs false");
                        if (IN != null) command(mc, in + "fill -4 " + (y() - 1) + " -4 12 " + (y() - 1) + " 12 stone");
                        command(mc, in + "fill" + box + " oak_planks");
                        command(mc, in + "sable assemble area" + box);
                    }
                    ServerSubLevel raft = raft(l);
                    BlockPos top = null; // the highest plank in the middle of the raft, at the raft's own coordinates
                    BlockPos c = raft.getPlot().getCenterBlock();
                    for (BlockPos b : BlockPos.betweenClosed(c.offset(-1, -4, -1), c.offset(1, 4, 1))) if (!l.getBlockState(b).isAir() && (top == null || b.getY() > top.getY())) top = b.immutable();
                    Vec3 seat = Vec3.atBottomCenterOf(top.above());
                    if (ride == 0 && SEAT) l.setBlock(top.above(), net.minecraft.core.registries.BuiltInRegistries.BLOCK.getValue(net.minecraft.resources.Identifier.parse("create:white_seat")).defaultBlockState(), 3);
                    if (ride == 1) seat = raft.logicalPose().transformPosition(seat);
                    Entity e = vehicle().create(l, EntitySpawnReason.COMMAND);
                    e.setPos(seat);
                    l.addFreshEntity(e);
                    p.startRiding(e, true, true);
                    say(what() + ": riding " + p.isPassenger() + ", vehicle at " + e.position() + ", player at " + p.position());
                });
                next(Step.LEAVE, 60);
            }
            case LEAVE -> { say(what() + ": leaving, riding " + mc.player.isPassenger()); mc.disconnectWithSavingScreen(); next(Step.OPEN, 20); }
            case OPEN -> { mc.createWorldOpenFlows().openWorld("rejoin", () -> say("could not open the world")); next(Step.CHECK, 0); }
            case CHECK -> {
                if (mc.player == null || mc.getSingleplayerServer() == null || mc.level == null) return;
                if (++settled < 100) return;
                settled = 0;
                mc.getSingleplayerServer().executeBlocking(() -> {
                    ServerPlayer p = player(mc);
                    ServerSubLevel raft = raft(p.level());
                    double off = p.position().distanceTo(raft.logicalPose().transformPosition(Vec3.atCenterOf(raft.getPlot().getCenterBlock())));
                    int left = 0;
                    Entity it = null;
                    for (Entity e : p.level().getAllEntities()) if (e.getType() == vehicle()) { left++; it = e; }
                    say(what() + ": back, " + String.format("%.1f", off) + " blocks from the raft's middle, riding " + p.isPassenger() + ", vehicles " + left + (it == null ? "" : " at " + it.position()));
                    check(off < 6, "beside the raft");
                    check(left == (ride == 0 && SEAT ? 0 : 1), "the vehicle is there, once (an empty Create seat goes by itself)");
                    check(ride == 0 || p.isPassenger(), "still on the pig");
                    if (ride == 0 && it != null) { check(p.startRiding(it, true, true) && p.position().distanceTo(raft.logicalPose().transformPosition(it.position())) < 3, "can sit down again"); p.stopRiding(); it.discard(); }
                });
                if (!ok || ride == 1) { say("RESULT " + (ok ? "PASS" : "FAIL")); done = true; mc.stop(); return; }
                ride = 1;
                next(Step.SIT, 20);
            }
        }
    }

    private static final String[] IN = System.getProperty("rejoin.in") == null ? null : System.getProperty("rejoin.in").split(",");
    private static final boolean SEAT = Boolean.getBoolean("rejoin.seat"); // Create's seat, as on an airship, in place of the minecart
    private EntityType<?> vehicle() { return ride == 1 ? EntityTypes.PIG : SEAT ? net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getValue(net.minecraft.resources.Identifier.parse("create:seat")) : EntityTypes.MINECART; }
    private static int y() { return IN == null ? -60 : Integer.parseInt(IN[1]); }
    private static void command(Minecraft mc, String c) { var server = mc.getSingleplayerServer(); server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), c); }
    private void next(Step s, int ticks) { step = s; wait = ticks; }
    private void check(boolean good, String what) { if (!good) { ok = false; say("  NOT: " + what); } }
    private static ServerPlayer player(Minecraft mc) { return mc.getSingleplayerServer().getPlayerList().getPlayers().getFirst(); }
    private static ServerSubLevel raft(ServerLevel l) { var all = SubLevelContainer.getContainer(l).getAllSubLevels().iterator(); return all.hasNext() ? (ServerSubLevel) all.next() : null; }
}
