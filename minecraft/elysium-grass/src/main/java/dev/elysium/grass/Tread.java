package dev.elysium.grass;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/**
 * Where creatures stand and have just walked, so that grass parts around them and rises again behind them. Each keeps a
 * print under its feet and leaves prints on its way, which fade in a few seconds. The shaders get the nearest and
 * freshest of them, four to a matrix, a column each: xyz from the camera, and in w the radius in whole 32nds of a block
 * with the strength as its fraction.
 */
public final class Tread {
    public static final int MATRICES = 8, SLOTS = 4 * MATRICES;
    public static final Matrix4f[] prints = new Matrix4f[MATRICES];
    /** Blocks from the camera beyond which a creature's grass is too small to see part. */
    private static final double REACH = 40;
    /** Seconds in which a print falls to a third, and those a blade takes to be pushed aside. */
    private static final double FADE = 1.3, PRESS = 0.12;
    /** A bee or a butterfly bends nothing. */
    private static final float LEAST = 0.35F;

    private static final class Print {
        double x, y, z;
        /** Where its creature stood when it last left one behind. */
        double fromX, fromZ;
        float radius, strength, weight;
        boolean held;
    }

    private static final Int2ObjectOpenHashMap<Print> under = new Int2ObjectOpenHashMap<>();
    private static final List<Print> all = new ArrayList<>();
    private static ClientLevel world;
    /** How many prints there are to look at. */
    static int count;

    static {
        for (int i = 0; i < MATRICES; i++) prints[i] = new Matrix4f().zero();
    }

    private Tread() {}

    /** Once a frame, before the terrain is drawn. */
    static void update(Minecraft client, Vec3 eye, double dt) {
        if (client.level != world) {
            world = client.level;
            under.clear();
            all.clear();
        }
        count = 0;
        if (!ElysiumGrass.settings.part) return;
        float partial = client.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        for (Print print : all) print.held = false;
        for (Entity entity : world.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity) || entity.isSpectator() || entity.isInvisible() || entity.getBbWidth() < LEAST || entity.isPassenger()) continue;
            Vec3 at = entity.getPosition(partial);
            if (at.distanceToSqr(eye) > REACH * REACH) continue;
            float radius = Math.min(3F, 0.5F * entity.getBbWidth() + 0.55F);
            Print print = under.get(entity.getId());
            double gone = print == null ? 0 : Math.hypot(at.x - print.fromX, at.z - print.fromZ);
            if (print == null || gone > 8) { // new here, or sent elsewhere
                print = new Print();
                print.fromX = at.x;
                print.fromZ = at.z;
                all.add(print);
                under.put(entity.getId(), print);
            } else if (gone > radius) {
                Print left = new Print();
                left.x = print.x;
                left.y = print.y;
                left.z = print.z;
                left.radius = print.radius;
                left.strength = print.strength;
                all.add(left);
                print.fromX = at.x;
                print.fromZ = at.z;
            }
            print.x = at.x;
            print.y = at.y;
            print.z = at.z;
            print.radius = radius;
            print.held = true;
        }
        float press = (float) (1 - Math.exp(-dt / PRESS)), fade = (float) Math.exp(-dt / FADE);
        all.removeIf(print -> {
            print.strength = print.held ? print.strength + (1 - print.strength) * press : print.strength * fade;
            print.weight = print.strength / (float) (1 + Math.hypot(print.x - eye.x, print.z - eye.z) / 12);
            return !print.held && print.strength < 0.03F;
        });
        under.values().removeIf(print -> !print.held);
        // With more than fit, those near the cut are weakened, so that none goes at a stroke.
        float cut = 0F;
        if (all.size() > SLOTS) {
            all.sort((a, b) -> Float.compare(b.weight, a.weight));
            cut = all.get(SLOTS).weight;
        }
        for (Print print : all) {
            if (count == SLOTS) break;
            float strength = cut == 0F ? print.strength : print.strength * Math.min(1F, 4F * (print.weight - cut) / print.weight);
            // the last hundredths are taken off, so that a print ends at nothing
            strength = Math.clamp((strength - 0.03F) / 0.97F, 0F, 0.99F);
            prints[count >> 2].setColumn(count & 3, new Vector4f((float) (print.x - eye.x), (float) (print.y - eye.y), (float) (print.z - eye.z),
                    Math.round(print.radius * 32F) + strength));
            count++;
        }
        // the rest of the last matrix in use may hold prints of the frame before
        for (int i = count; (i & 3) != 0; i++) prints[i >> 2].setColumn(i & 3, new Vector4f());
    }
}
