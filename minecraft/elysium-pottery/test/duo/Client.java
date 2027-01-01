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
            if (a && t >= 55 && t <= 85 && m.gui.screen() instanceof ThrowScreen s && w.hands != null) { double h = w.hands.height(); double[] q = s.onScreen((float) (w.hands.radius((int) h) + (t - 55) * .02), (float) (h - .4 + (t - 55) * .05)); if (t == 55) s.mouseClicked(at(q[0], q[1]), false); else if (t == 85) s.mouseReleased(at(q[0], q[1])); else s.mouseDragged(at(q[0], q[1]), 0, 0); }
            if (!a && t == 95) say("sees the clay as " + (w.pot() == null ? "none" : Arrays.toString(w.pot().radii())) + " turning " + w.turning());
            if (a && t == 110) for (var c : List.copyOf(m.gui.screen().children())) if (c instanceof net.minecraft.client.gui.components.Button b && b.getMessage().getString().equals("Lift Off")) b.onPress(at(0, 0));
            if (t == 150) m.player.getInventory().setSelectedSlot(1);
            if (t == 156) { use(pot); say("screen " + m.gui.screen()); }
            if (t == 175 && m.gui.screen() instanceof PaintScreen s) {
                int sw = a ? 0 : 14, top = s.height / 2 - 72; var c = at(12 + sw % 2 * 16 + 8, top + sw / 2 * 16 + 8); s.mouseClicked(c, false); s.mouseReleased(c);
                double y = s.height / 2. + (a ? -12 : 30); s.mouseClicked(at(s.width / 2. - 20, y), false); s.mouseDragged(at(s.width / 2. + 20, y), 0, 0); s.mouseReleased(at(s.width / 2. + 20, y)); }
            if (t == (a ? 195 : 215) && m.gui.screen() != null) m.gui.screen().onClose();
            if (t == 250) say("sees " + Arrays.stream(p.pot().paint()).filter(i -> i != 0).distinct().count() + " colours");
        });
    }
}
