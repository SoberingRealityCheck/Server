import com.mojang.authlib.GameProfile;
import dev.elysium.walkers.*;
import dev.ryanhcode.sable.api.sublevel.*;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.*;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.*;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.*;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.*;
import org.joml.Vector3f;

/** Two players and one walker: who steers, and what happens when they leave. The players are stand-ins on the server, without clients. */
public final class Crew implements ModInitializer {
    int tick; double z; boolean good = true; ServerPlayer a, b; ConnectorEntity core; ServerSubLevel body; BlockPos seat;
    @Override public void onInitialize() {
        ServerTickEvents.END_SERVER_TICK.register(s -> { try { run(s.overworld()); } catch (Throwable t) { t.printStackTrace(); System.out.println("[trial] RESULT FAIL " + t); s.halt(false); } });
    }
    static ServerPlayer join(ServerLevel w, String name) {
        GameProfile who = new GameProfile(UUID.nameUUIDFromBytes(name.getBytes()), name);
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(who, false);
        ServerPlayer p = new ServerPlayer(w.getServer(), w, who, cookie.clientInformation());
        Connection line = new Connection(PacketFlow.SERVERBOUND); new EmbeddedChannel(line);
        w.getServer().getPlayerList().placeNewPlayer(line, p, cookie);
        p.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
        return p;
    }
    void say(String what, boolean ok) { good &= ok; System.out.printf("[trial] %s %s (z %.1f, moved %.1f)%n", ok ? "ok  " : "FAIL", what, at(), at() - z); z = at(); }
    double at() { return body.logicalPose().position().z(); }
    static Input keys(boolean ahead) { return new Input(ahead, false, false, false, false, false, false); }
    @SuppressWarnings("unchecked") static void press(ServerPlayer p, int moves) throws Exception {
        var f = RemoteItem.class.getDeclaredField("PRESSED"); f.setAccessible(true); var all = (Map<Object, PilotPayload>) f.get(null);
        if (moves < 0) all.remove(p); else all.put(p, new PilotPayload(3, false, false, false, 0, 0, 0, new Vector3f(), moves | PilotPayload.REMOTE));
    }
    void sit(ServerLevel w, ServerPlayer p) { w.getBlockState(seat).useWithoutItem(w, p, new BlockHitResult(Vec3.atCenterOf(seat), Direction.UP, seat, false)); }
    boolean sits(ServerPlayer p) { return p.getVehicle() instanceof PilotSeat; }

    void run(ServerLevel w) throws Exception {
        tick++;
        if (tick == 1) for (int x = -1; x <= 1; x++) for (int c = -4; c <= 6; c++) w.setChunkForced(x, c, true);
        if (tick == 20) {
            Trial.use(w, Zoo.build(w, new BlockPos(0, -60, 4), "biped", 1));
            for (ServerSubLevel s : SubLevelContainer.getContainer(w).getAllSubLevels()) if (w.getBlockEntity(s.getPlot().getCenterBlock()) instanceof ConnectorEntity e) { body = s; core = e; }
            BlockPos c = body.getPlot().getCenterBlock();
            for (BlockPos p : BlockPos.betweenClosed(c.offset(-3, -3, -3), c.offset(3, 3, 3))) if (w.getBlockState(p).getBlock() instanceof PilotControlsBlock) seat = p.immutable();
            a = join(w, "Ada"); b = join(w, "Ben");
            for (ServerPlayer p : List.of(a, b)) p.snapTo(6, -60, 10);
            ItemStack remote = new ItemStack(ElysiumWalkers.REMOTE); remote.set(ElysiumWalkers.PAIRED, core.name()); b.setItemInHand(InteractionHand.MAIN_HAND, remote);
        }
        if (tick == 60) { z = at(); sit(w, a); say("the first sits down", sits(a)); sit(w, b); say("the second can't sit in the same seat", !sits(b)); a.setLastClientInput(keys(true)); }
        if (tick == 64) press(b, PilotPayload.BACK);
        if (tick == 160) { say("who sits steers, not the one with the remote", at() - z > 8); a.stopRiding(); }
        if (tick == 200) z = at();
        if (tick == 260) { say("who has the remote takes over when the seat is free", at() - z < -3); press(b, -1); }
        if (tick == 300) z = at();
        if (tick == 360) { say("switched off, it stands", Math.abs(at() - z) < 2); a.setLastClientInput(keys(false)); sit(w, a); a.setLastClientInput(keys(true)); }
        if (tick == 420) { say("the first sits down again and drives", sits(a) && at() - z > 4); a.stopRiding(); }
        if (tick == 480) { say("left with the key held, it walks on", at() - z > 6); sit(w, b); b.setLastClientInput(keys(false)); }
        if (tick == 520) z = at();
        if (tick == 560) { say("the second sits down, and it stops", sits(b) && Math.abs(at() - z) < 2); b.setLastClientInput(keys(true)); }
        if (tick == 620) { say("the second drives", at() - z > 4); w.getServer().getPlayerList().remove(b); }
        if (tick == 660) z = at();
        if (tick == 720) { say("a pilot who loses their connection leaves it standing", Math.abs(at() - z) < 2); sit(w, a); }
        if (tick == 730) { say("and the seat free", sits(a)); System.out.println("[trial] RESULT " + (good ? "PASS" : "FAIL")); w.getServer().halt(false); }
    }
}
