import dev.elysium.pottery.*;
import dev.elysium.pottery.client.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.*;
import net.minecraft.core.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.*;

/** One player: the first throws a pot while the second watches, then both paint the same one at once. */
public class Client implements net.fabricmc.api.ClientModInitializer {
    int t = -1;
    static void say(String s) { System.out.println("[duo] " + Minecraft.getInstance().player.getGameProfile().name() + ": " + s); }
    static void use(BlockPos at) { var m = Minecraft.getInstance(); m.gameMode.useItemOn(m.player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at).add(0, -.2, .3), Direction.SOUTH, at, false)); }
    static MouseButtonEvent at(double x, double y) { return new MouseButtonEvent(x, y, new MouseButtonInfo(0, 0)); }
    public void onInitializeClient() {
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(m -> {
            BlockPos wheel = new BlockPos(0, -60, 0), pot = new BlockPos(3, -60, 0);
            if (m.player == null || t < 0 && !(m.level.getBlockEntity(wheel) instanceof WheelEntity)) return;
            t++;
            boolean a = m.player.getGameProfile().name().endsWith("a");
            var w = m.level.getBlockEntity(wheel) instanceof WheelEntity e ? e : null; var p = m.level.getBlockEntity(pot) instanceof PotEntity e ? e : null;
            if (a && (t == 20 || t == 26 || t == 32)) { m.player.getInventory().setSelectedSlot(0); use(wheel); }
            if (a && t == 40) m.player.getInventory().setSelectedSlot(4);
            if (a && t == 46) { use(wheel); say("screen " + m.gui.screen()); }
            if (a && t >= 55 && t <= 105 && m.gui.screen() instanceof ThrowScreen s) {                 // centers, opens, then pulls once
                var c = s.clay(); int k = (t - 55) % 17; double f = k / 16.; double[] q = t < 72 ? s.onScreen(c.radius(.5f), c.height() / 2) : t < 89 ? s.onScreen((float) Math.max(0, f - .5) * 4, c.height() - .2f - (float) f * 3) : s.onScreen(c.radius(.1f), (float) (.6 + f * (c.height() - .5)));
                if (k == 0) { s.mouseMoved(q[0], q[1]); s.mouseClicked(at(q[0], q[1]), false); } else if (k == 16) s.mouseReleased(at(q[0], q[1])); else s.mouseDragged(at(q[0], q[1]), 0, 0); }
            if (!a && t == 108) say("sees the clay as " + (w.pot() == null ? "none" : w.pot().height() + " high " + w.pot().form().widest() + " wide, hollow " + w.pot().form().hollow()) + " turning " + w.foot);
            if (a && t == 115 && m.gui.screen() instanceof ThrowScreen s) { double[] q = s.tool(6); s.mouseClicked(at(q[0], q[1]), false); }
            if (t == 150) m.player.getInventory().setSelectedSlot(1);
            if (t == 156) { use(pot); say("screen " + m.gui.screen()); }
            if (t == 175 && m.gui.screen() instanceof PaintScreen s) {
                var c = at(4 + (a ? 24 : 88), Math.max(2, s.height - 199) + (a ? 173 : 18)); s.mouseClicked(c, false); s.mouseReleased(c);
                double y = s.height / 2. + (a ? -12 : 30); s.mouseClicked(at(s.width / 2. - 20, y), false); s.mouseDragged(at(s.width / 2. + 20, y), 0, 0); s.mouseReleased(at(s.width / 2. + 20, y)); }
            if (t == (a ? 195 : 215) && m.gui.screen() != null) m.gui.screen().onClose();
            if (t == 250) say("sees " + Arrays.stream(p.pot().paint()).filter(i -> i != 0).distinct().count() + " colours");
        });
    }
}
