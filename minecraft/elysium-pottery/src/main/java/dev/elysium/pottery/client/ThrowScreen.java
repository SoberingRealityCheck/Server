package dev.elysium.pottery.client;

import dev.elysium.pottery.ElysiumPottery;
import dev.elysium.pottery.PotCodec;
import dev.elysium.pottery.ThrowPayload;
import dev.elysium.pottery.Vessel;
import dev.elysium.pottery.WheelEntity;
import dev.elysium.pottery.clay.Form;
import dev.elysium.pottery.clay.Pot;
import dev.elysium.pottery.clay.Strap;
import dev.elysium.pottery.clay.Throwing;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Util;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

/**
 * Sitting at the wheel. The world stays in view and the mouse is a hand on the clay, really on one side of it, while the wheel
 * brings the others past: see {@link Throwing}. The right button brings the second hand. With the wheel stopped, hands bend only
 * what they touch, dragging beside the pot turns it, and a strap of clay can be pulled for a handle: see {@link Strap}.
 */
public final class ThrowScreen extends CloseUp {
    private static final float BACK = 1.85f, OVER = 1.15f, HANG_X = 11.5f, HANG_Y = 14.5f;
    private enum Doing { NOTHING, WALL, RIM, OPEN, TRIM, TURN, STROKE, BEND }

    private final WheelEntity wheel;
    private Throwing clay;
    private final List<Form.Handle> handles = new ArrayList<>();
    private Strap strap;
    private Vessel vessel;
    private Doing doing = Doing.NOTHING;
    private boolean both, looping, dirty;
    private int grabbed = -1;
    /** From the hand to the clay when it took hold, so nothing jumps. */
    private float gapOut, gapUp, startX, depth, hole;
    /** The hand as it was a moment ago, and how fast it goes, in pixels a second. */
    private float x, y, fastOut, fastUp;
    private float pedal = 1.5f, before = 1.5f;
    private long drawn, shown;
    private int since;
    private Form now, sent;

    public ThrowScreen(WheelEntity wheel, Vec3 from) {
        super(Component.translatable("block.elysium_pottery.wheel"), Vec3.atBottomCenterOf(wheel.getBlockPos()).add(0, WheelRenderer.HEAD / 16, 0), from, BACK, OVER, .26f);
        this.wheel = wheel;
        sent = now = wheel.pot().form();
        clay = Throwing.resume(now);
        handles.addAll(now.handles());
        vessel = wheel.vessel();
        if (!handles.isEmpty()) pedal = 0;
    }

    private static final Identifier TOOLS = ElysiumPottery.id("textures/gui/wheel.png");
    private static final int SLATE_X = 10, LUMP_X = 92, PEDAL_X = 128, HANDLE_X = 14, LOOP_X = 42, WIRE_X = 82;
    private int right, top;

    @Override protected void init() {
        right = Math.max(width - 174, width / 2 + 40);
        top = height - 43;
        pointer(false);
        show(true);
    }

    /**
     * What on the bench the mouse is on: 0 to 2 a drawing on the slate (cup, bowl, ornament), 3 a fresh lump to start over,
     * 4 clay for a handle, 5 the loop tool, 6 the wire that cuts the pot off the wheel, 7 the pedal; or -1.
     */
    private int tool(double x, double y) {
        if (x >= SLATE_X + 4 && x < SLATE_X + 68 && y >= top - 20 && y < top + 12) return (int) Math.clamp((x - SLATE_X - 4) / 21.4, 0, 2);
        if (x >= LUMP_X && x < LUMP_X + 30 && y >= top - 2 && y < top + 24) return 3;
        if (x >= PEDAL_X && x < PEDAL_X + 40 && y >= top && y < top + 24) return 7;
        if (x >= right + HANDLE_X && x < right + HANDLE_X + 20 && y >= top - 4 && y < top + 26) return 4;
        if (x >= right + LOOP_X && x < right + LOOP_X + 20 && y >= top - 6 && y < top + 26) return 5;
        if (x >= right + WIRE_X && x < right + WIRE_X + 66 && y >= top && y < top + 26) return 6;
        return -1;
    }
    /** The middle of a tool on the screen, for whoever plays by script. */
    public double[] tool(int i) {
        return switch (i) { case 0, 1, 2 -> new double[]{SLATE_X + 14 + 21 * i, top - 4}; case 3 -> new double[]{LUMP_X + 15, top + 12}; case 4 -> new double[]{right + HANDLE_X + 8, top + 12};
            case 5 -> new double[]{right + LOOP_X + 8, top + 12}; case 6 -> new double[]{right + WIRE_X + 32, top + 14}; default -> new double[]{PEDAL_X + 20, top + 14}; };
    }
    public Strap strap() { return strap; }
    public Throwing clay() { return clay; }
    private static final Vessel[] DRAWN = {Vessel.CUP, Vessel.BOWL, Vessel.ORNAMENT};
    private void sound(net.minecraft.sounds.SoundEvent s, float pitch) { minecraft.getSoundManager().play(SimpleSoundInstance.forUI(s, pitch)); }

    private void use(int tool, boolean second) {
        if (tool != 4) keep();
        switch (tool) {
            case 0, 1, 2 -> { vessel = DRAWN[tool]; sound(SoundEvents.UI_LOOM_SELECT_PATTERN, 1.3f); }
            case 3 -> { clay = Throwing.lump(wheel.balls(), minecraft.level.getRandom().nextLong()); handles.clear(); looping = false; pedal = before; sound(SoundEvents.MUD_PLACE, .8f); show(true); }
            case 4 -> {
                if (strap != null) strap = null;
                else if (second || handles.size() == 2) { if (!handles.isEmpty()) handles.removeLast(); }
                else if (!clay.solid()) { tread(0); looping = false; strap = new Strap(HANG_X, HANG_Y); }
                sound(SoundEvents.MUD_PLACE, 1.4f); show(true);
            }
            case 5 -> { looping = !looping; sound(SoundEvents.BAMBOO_WOOD_HIT, 1.5f); }
            case 6 -> { send(true); sent = null; onClose(); }
            case 7 -> tread(pedal > 0 ? 0 : before);
            default -> { }
        }
    }

    /** A turning pot would throw its handle off, so the wheel stands still once it has one. */
    private void tread(float to) {
        if (to > 0 && (strap != null || !handles.isEmpty())) { sound(SoundEvents.WOODEN_BUTTON_CLICK_OFF, .7f); return; }
        if (pedal > 0) before = Math.max(.8f, pedal);
        if (to > 0 != pedal > 0) sound(to > 0 ? SoundEvents.WOODEN_PRESSURE_PLATE_CLICK_ON : SoundEvents.WOODEN_PRESSURE_PLATE_CLICK_OFF, .8f);
        pedal = to;
    }

    /** The strap as it is becomes part of the pot, if it is on it. */
    private void keep() {
        if (strap == null) return;
        if (strap.top || strap.foot) handles.add(strap.handle(side(1)));
        strap = null;
        show(true);
    }

    // ---- where things are

    /** Where the mouse is on a sheet of glass standing in the middle of the clay: pixels out from the middle, and up from the wheel head. */
    private float[] hand() {
        Vector3f ray = ray(mouseX, mouseY);
        float t = BACK / -ray.z;
        return new float[]{ray.x * t * 16, (OVER + ray.y * t) * 16};
    }
    /** The other way round: where on the screen that place is. */
    public double[] onScreen(float out, float above) { return onScreen(new Vector3f(out / 16, above / 16 - OVER, -BACK)); }
    /** Which side of the clay faces right (or left) on the screen now, in turns. */
    private float side(float x) {
        double a = Math.atan2(-Math.sin(Math.toRadians(yaw())), -Math.cos(Math.toRadians(yaw()))) / (2 * Math.PI) - wheel.angle / 360;
        return (float) (a + (x < 0 ? .5 : 0));
    }

    // ---- hands

    @Override public boolean mouseClicked(MouseButtonEvent e, boolean twice) {
        mouseX = e.x(); mouseY = e.y();
        int tool = tool(mouseX, mouseY);
        if (tool >= 0) { use(tool, e.button() == 1); return true; }
        if (mouseY > top && (mouseX < 176 || mouseX > right)) return true;
        float[] at = hand();
        x = startX = at[0]; y = at[1]; fastOut = fastUp = 0;
        both = e.button() == 1;
        if (strap != null) {
            grabbed = strap.near(x, y, 1.9f);
            boolean hanging = !strap.top && !strap.foot;
            if (hanging && grabbed >= 0) { if (y > strap.y[0] - .7f) grabbed = 0; else if (grabbed == 0) grabbed = 1; }
            else if (grabbed >= 0) for (int i = 0; i < Strap.N; i += Strap.N - 1) if (Math.hypot(strap.x[i] - x, strap.y[i] - y) < .9) grabbed = i;          // an end is what one means near an end
            if (grabbed < 0 && !hanging) { keep(); doing = Doing.NOTHING; return true; }
            if (grabbed >= 0) { gapOut = strap.x[grabbed] - x; gapUp = strap.y[grabbed] - y; }
            doing = grabbed < 0 ? Doing.NOTHING : hanging && grabbed > 0 && !both ? Doing.STROKE : Doing.BEND;
            return true;
        }
        float h = clay.height(), share = Math.clamp(y / h, 0, 1), wall = clay.radius(share, side(x));
        gapOut = wall - Math.abs(x); gapUp = h - y;
        boolean turning = wheel.speed > 60;
        if (y > h + 5 || Math.abs(x) > wall + 3) doing = turning ? Doing.NOTHING : Doing.TURN;
        else if (looping) doing = Doing.TRIM;
        else if (turning && Math.abs(x) < .55f * clay.radius(1) && y > h - 1.6f) { doing = Doing.OPEN; depth = clay.floor(); hole = clay.solid() ? .7f : clay.radius(.6f) - clay.wall(); }
        else doing = y > h - Math.max(1.3f, h * .14f) ? Doing.RIM : Doing.WALL;
        return true;
    }
    @Override public boolean mouseReleased(MouseButtonEvent e) {
        if (doing == Doing.BEND && strap != null && (grabbed == 0 || grabbed == Strap.N - 1)) {
            if (strap.join(grabbed > 0, now, side(1))) sound(SoundEvents.MUD_PLACE, 1.5f);
        } else if ((doing == Doing.WALL || doing == Doing.RIM) && !clay.solid()) clay.release(Math.clamp(y / clay.height(), 0, 1), side(x), fastOut * Math.signum(x), wheel.speed / 360);
        doing = Doing.NOTHING; grabbed = -1; dirty = true;
        return super.mouseReleased(e);
    }
    @Override public boolean mouseScrolled(double mx, double my, double sx, double sy) { if (pedal > 0 || sy > 0) tread(Math.clamp(Math.round((pedal + .25f * Math.signum((float) sy)) * 4) / 4f, 0, 2.25f)); return true; }
    @Override public boolean keyPressed(KeyEvent e) { if (e.key() == GLFW.GLFW_KEY_SPACE) { tread(pedal > 0 ? 0 : before); return true; } return super.keyPressed(e); }

    /** So much time goes by, in short steps, with the hand going evenly from where it was to where it is. */
    private void work(float seconds) {
        float[] to = hand();
        int n = Math.max(1, Math.round(seconds * 120));
        float dt = seconds / n, sx = (to[0] - x) / n, sy = (to[1] - y) / n, spin = wheel.speed / 360;
        for (int i = 0; i < n; i++) {
            float py = y, ease = 1 - (float) Math.exp(-dt * 25);
            x += sx; y += sy;
            fastOut += (sx / dt - fastOut) * ease; fastUp += (sy / dt - fastUp) * ease;
            float turn = side(x) - spin * dt * i, h = clay.height(), share = Math.clamp(y / h, 0, 1), out = Math.abs(x) + gapOut, go = fastOut * Math.signum(x);
            switch (doing) {
                case WALL -> clay.press(share, out, turn, fastUp, go, spin, both, dt);
                case RIM -> { if (y + gapUp < h - .15f && fastUp < 1) clay.lower(y + gapUp, spin, dt); clay.press(1, out, turn, y + gapUp > h ? Math.max(fastUp, 0) : 0, go, spin, both, dt); }
                case OPEN -> clay.open(depth - (h - gapUp - y) * 1.15f, hole + Math.max(0, Math.abs(x - startX) - .4f), spin, dt);
                case TRIM -> clay.trim(share, Math.min(clay.radius(share), out), turn, spin, dt);
                case TURN -> wheel.angle += sx * 6;
                case STROKE -> strap.stroke(py, y, x - strap.x[0], dt);
                case BEND -> strap.settle(grabbed, x + gapOut, y + gapUp, now, side(1), dt);
                default -> { if (strap != null) strap.settle(-1, 0, 0, now, side(1), dt); }
            }
        }
        if (doing != Doing.NOTHING) dirty = true;
        else if (strap != null) dirty = true;
    }

    private void show(boolean at_once) {
        long time = Util.getMillis();
        if (!at_once && time - shown < 30) return;
        shown = time; dirty = false;
        List<Form.Handle> on = new ArrayList<>(handles);
        now = clay.form(on);
        if (strap != null && on.size() < 2) on.add(strap.handle(side(1)));
        Form f = now.with(on);
        Pot old = wheel.hands, was = old != null ? old : wheel.pot();
        if (was == null || old != null && old.form().equals(f)) return;
        wheel.hands = was.with(f);
        if (old != null) PotSkin.done(old);
    }

    // ---- what is seen

    private static void art(GuiGraphicsExtractor g, int x, int y, int u, int v, int w, int h, int color) { g.blit(RenderPipelines.GUI_TEXTURED, TOOLS, x, y, u, v, w, h, 128, 128, color); }
    private void board(GuiGraphicsExtractor g, String name, int x) { g.blit(RenderPipelines.GUI_TEXTURED, ElysiumPottery.id("textures/gui/" + name + ".png"), x, top - 1, 0, 0, 180, 48, 192, 48, -1); }

    private void bench(GuiGraphicsExtractor g) {
        int over = doing != Doing.NOTHING ? -1 : tool(mouseX, mouseY), raw = 0xFF000000 | wheel.pot().clay().raw, faint = raw & 0x50FFFFFF;
        board(g, "wheel_board", -4);
        board(g, "wheel_board_2", right);
        art(g, SLATE_X, top - 20, 0, 0, 72, 32, -1);
        for (int i = 0; i < 3; i++) if (vessel == DRAWN[i]) art(g, SLATE_X + 4 + i * 21, top - 14, 72, 0, 22, 20, -1);
        art(g, LUMP_X, top + 1 - (over == 3 ? 2 : 0), 0, 32, 30, 22, raw);
        art(g, PEDAL_X, top + 1, 68, pedal > 0 ? 84 : 60, 40, 22, -1);
        art(g, right + HANDLE_X, top - (over == 4 ? 2 : 0), 32, 32, 16, 24, strap != null || clay.solid() || handles.size() == 2 ? faint : raw);
        if (!looping) art(g, right + LOOP_X, top - 2 - (over == 5 ? 2 : 0), 48, 60, 16, 28, -1);
        art(g, right + WIRE_X, top + 4 - (over == 6 ? 2 : 0), 48, 32, 64, 20, -1);
        int mx = (int) mouseX, my = (int) mouseY;
        if (looping && over < 0) { art(g, mx - 8, my - 6, 48, 60, 16, 28, -1); return; }
        float[] at = hand();
        boolean down = doing == Doing.OPEN || doing == Doing.NOTHING && strap == null && over < 0 && wheel.speed > 60 && Math.abs(at[0]) < .55f * clay.radius(1) && at[1] > clay.height() - 1.6f && at[1] < clay.height() + 5;
        if (down) art(g, mx - 9, my - 14, 0, 88, 20, 18, raw);
        else art(g, mx - 7, my - 6, doing != Doing.NOTHING ? 24 : 0, 64, 20, 20, raw);
        if (strap != null && !strap.top && !strap.foot && grabbed != 0) { double[] up = onScreen(strap.x[0], strap.y[0] + .3f); art(g, (int) up[0] - 10, (int) up[1] - 10, 24, 64, 20, 20, raw); }      // the other hand holds the lump
        if (both && (doing == Doing.WALL || doing == Doing.RIM)) { double[] other = onScreen(-at[0], at[1]); art(g, (int) other[0] - 11, (int) other[1] - 6, 24, 64, 20, 20, raw); }
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float partial) {
        long time = Util.getNanos();
        float seconds = drawn == 0 ? 0 : Math.min(.15f, (time - drawn) / 1e9f);
        drawn = time;
        wheel.foot = pedal;
        if (seconds > 0) work(seconds);
        if (dirty) show(false);
        super.extractRenderState(g, mx, my, partial);
        if (wheel.pot() != null) bench(g);
    }

    @Override public void tick() {
        if (wheel.isRemoved() || wheel.pot() == null || minecraft.player == null || minecraft.player.isDeadOrDying()) { sent = null; onClose(); return; }
        if (++since % 4 == 0) send(false);
        boolean wet = doing == Doing.WALL || doing == Doing.RIM || doing == Doing.OPEN || doing == Doing.STROKE && fastUp < -2;
        if (wet && since % 7 == 0) minecraft.player.playSound(SoundEvents.MUD_STEP, .25f, .6f + .03f * Math.min(15, Math.abs(fastUp) + Math.abs(fastOut)) + .15f * minecraft.player.getRandom().nextFloat());
        if (doing == Doing.TRIM && since % 5 == 0) minecraft.player.playSound(SoundEvents.SAND_HIT, .3f, 1.5f);
    }
    private void send(boolean lift) {
        if (lift) show(true);
        if (!lift && now.equals(sent) && wheel.vessel() == vessel) return;
        sent = now;
        ClientPlayNetworking.send(new ThrowPayload(wheel.getBlockPos(), PotCodec.write(now), vessel, lift));
    }

    @Override public void removed() {
        super.removed();
        pointer(true);
        if (sent != null && wheel.pot() != null && !wheel.isRemoved()) { keep(); send(false); }
        wheel.hands = null;
    }
}
