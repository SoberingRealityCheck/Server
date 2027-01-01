package dev.elysium.pottery.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

/** Leaning in over a pot, with the world still in view and the mouse as a hand. */
public abstract class CloseUp extends Screen {
    public static final float FOV = 46;
    public static CloseUp open;

    protected final float back, over;
    private final Vec3 eye, look;
    private final float yaw, pitch;
    private final net.minecraft.world.level.Level level = net.minecraft.client.Minecraft.getInstance().level;
    protected double mouseX, mouseY;

    /** @param foot where the pot stands; @param from where the player is */
    protected CloseUp(Component title, Vec3 foot, Vec3 from, float back, float over, float aim) {
        super(title);
        this.back = back; this.over = over;
        from = Ship.in(level, foot, from);
        Vec3 away = new Vec3(from.x - foot.x, 0, from.z - foot.z);
        away = away.lengthSqr() < 1e-4 ? new Vec3(0, 0, 1) : away.normalize();
        eye = foot.add(away.x * back, over, away.z * back);
        look = foot.add(0, aim, 0).subtract(eye);
        yaw = (float) Math.toDegrees(Math.atan2(-look.x, look.z));
        pitch = (float) -Math.toDegrees(Math.atan2(look.y, Math.hypot(look.x, look.z)));
        open = this;
    }

    /** Where the view is from in the world, which for a pot aboard a ship moves, and its yaw and pitch. */
    public Vec3 eye() { return Ship.out(level, eye); }
    public float[] gaze() {
        Vec3 to = Ship.out(level, eye.add(look)).subtract(eye());
        return new float[]{(float) Math.toDegrees(Math.atan2(-to.x, to.z)), (float) -Math.toDegrees(Math.atan2(to.y, Math.hypot(to.x, to.z)))};
    }
    public float yaw() { return yaw; }
    public float pitch() { return pitch; }

    /** The way the mouse points: x to the right, y up, z toward the player, level with the ground. */
    protected Vector3f ray(double mx, double my) {
        float up = (float) Math.tan(Math.toRadians(FOV / 2)), x = (float) (mx / width * 2 - 1) * up * width / height, y = (float) (1 - my / height * 2) * up;
        return new Vector3f(x, y, -1).rotateX((float) -Math.toRadians(pitch));
    }
    /** Where on the screen a point is, in the same directions, from the eye. */
    protected double[] onScreen(Vector3f from) {
        Vector3f v = new Vector3f(from).rotateX((float) Math.toRadians(pitch));
        double up = Math.tan(Math.toRadians(FOV / 2)) * -v.z;
        return new double[]{(v.x / up * height / width + 1) / 2 * width, (1 - v.y / up) / 2 * height};
    }

    /** A brush or a hand takes the place of the mouse pointer. */
    protected void pointer(boolean shown) { GLFW.glfwSetInputMode(minecraft.getWindow().handle(), GLFW.GLFW_CURSOR, shown ? GLFW.GLFW_CURSOR_NORMAL : GLFW.GLFW_CURSOR_HIDDEN); }

    @Override public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) { mouseX = e.x(); mouseY = e.y(); return super.mouseDragged(e, dx, dy); }
    @Override public void mouseMoved(double x, double y) { mouseX = x; mouseY = y; }
    @Override public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float partial) { }
    @Override public void removed() { if (open == this) open = null; }
    @Override public boolean isPauseScreen() { return false; }
    @Override public boolean isInGameUi() { return true; }
}
