package dev.elysium.passtime;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.player.LocalPlayer;

/**
 * Moves the camera by the same step every frame, however slow the frames are, so ghosting and smearing in motion can be
 * compared between shader versions in a software renderer. Set the system property elysium.walk to
 * "NAME,x,y,z,yaw,pitch,frames": the view walks 0.09 blocks a frame ahead while it swings up to one degree a frame,
 * and frame number FRAMES is saved as screenshots/NAME.png.
 */
public final class Walk {
    private static String running = "";
    private static int frame;

    private Walk() {}

    static void begin() {
        String spec = System.getProperty("elysium.walk", "");
        if (spec.isEmpty()) { running = ""; return; }
        if (!spec.equals(running)) { running = spec; frame = 0; }
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return;
        frame++;
        String[] s = spec.split(",");
        double ahead = 0.09 * frame, heading = Math.toRadians(Double.parseDouble(s[4]));
        double x = Double.parseDouble(s[1]) - Math.sin(heading) * ahead, y = Double.parseDouble(s[2]);
        double z = Double.parseDouble(s[3]) + Math.cos(heading) * ahead;
        float yaw = Float.parseFloat(s[4]) + (float) (10.0 * Math.sin(0.1 * frame)), pitch = Float.parseFloat(s[5]);
        player.setPos(x, y, z);
        player.xo = player.xOld = x;
        player.yo = player.yOld = y;
        player.zo = player.zOld = z;
        player.setYRot(yaw);
        player.setXRot(pitch);
        player.yRotO = yaw;
        player.xRotO = pitch;
        player.setDeltaMovement(0, 0, 0);
    }

    static void end() {
        if (running.isEmpty()) return;
        String[] s = running.split(",");
        if (frame != Integer.parseInt(s[6])) return;
        Minecraft mc = Minecraft.getInstance();
        Screenshot.grab(mc.gameDirectory, s[0] + ".png", mc.gameRenderer.mainRenderTarget(), 1, c -> System.out.println("[walk] " + s[0] + " saved"));
        System.clearProperty("elysium.walk");
    }
}
