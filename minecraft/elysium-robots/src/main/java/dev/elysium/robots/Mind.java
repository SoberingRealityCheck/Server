package dev.elysium.robots;

import net.minecraft.core.component.DataComponents;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.phys.Vec3;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;

/**
 * What a machine has worked out about whoever it fights: their habits, which of its own moves land on them and which
 * way of fighting pays. It scores what it could do next by how well each fits the moment and how it has gone before,
 * so a move that keeps missing is dropped for another, and tried again later in case they have grown careless.
 */
public final class Mind {
    /** Something it can do: when it fits (0 is never, 1 is just right), and how many ticks before it may again. */
    public record Move(int act, int pause, ToDoubleFunction<Mind> fit) {}

    private static final int MOST = 32;
    private final RandomSource random;
    private UUID who;
    private final float[] tried = new float[MOST], landed = new float[MOST];
    private final long[] ready = new long[MOST];
    private int last = -1, before = -1;

    // The moment.
    public LivingEntity target;
    /** Blocks between them over the ground, how far they are above it, and degrees off its nose, positive to its right. */
    public double far, above, off;
    public boolean seen;
    /** Ticks since they were last in sight. */
    public int hidden;
    public Vec3 lastSeen = Vec3.ZERO;
    /** How fast they close in, in blocks a tick, and how fast they go round it, positive as its nose would turn to follow. */
    public double closing, circling;
    /** They have a bow drawn, a shield up, something at their mouth; they are off the ground. */
    public boolean drawing, guarding, mending, airborne;

    // Habits, each 0 to 1, from the last quarter of a minute or so.
    public float hops, guards, shoots, hides, circles, rushes, perches;

    Mind(RandomSource random) { this.random = random; }

    private static float drift(float was, boolean is, float rate) { return was + ((is ? 1 : 0) - was) * rate; }

    /** Once a tick with a target. Someone new starts from nothing. */
    void watch(Machine me, LivingEntity t, boolean sees) {
        if (!t.getUUID().equals(who)) {
            who = t.getUUID();
            Arrays.fill(tried, 0);
            Arrays.fill(landed, 0);
            hops = guards = shoots = hides = circles = rushes = perches = 0;
        }
        target = t;
        Vec3 to = t.position().subtract(me.position()), flat = to.multiply(1, 0, 1), way = flat.normalize(), going = t.getKnownMovement();
        far = flat.length();
        above = to.y;
        off = Mth.wrapDegrees(Math.toDegrees(Math.atan2(-to.x, to.z)) - me.getYRot());
        seen = sees;
        hidden = sees ? 0 : hidden + 1;
        if (sees) lastSeen = t.position();
        closing = -going.dot(way);
        circling = way.x * going.z - way.z * going.x;
        ItemStack using = t.isUsingItem() ? t.getUseItem() : ItemStack.EMPTY;
        drawing = using.getItem() instanceof ProjectileWeaponItem;
        guarding = t.isBlocking();
        mending = !using.isEmpty() && using.has(DataComponents.CONSUMABLE);
        airborne = !t.onGround() && !t.isInWater();
        hops = drift(hops, airborne, 0.006f);
        guards = drift(guards, guarding, 0.006f);
        shoots = drift(shoots, drawing, 0.006f);
        hides = drift(hides, !sees, 0.004f);
        circles = drift(circles, Math.abs(circling) > 0.08 && far < 9, 0.01f);
        rushes = drift(rushes, closing > 0.1 || far < 4, 0.006f);
        perches = drift(perches, above > 2.5, 0.006f);
    }

    void forget() { target = null; }

    /** The share of the last few tries that landed, leaning on a fair guess while there are few. */
    public double luck(int act) { return (landed[act] + 1.2) / (tried[act] + 2.2); }

    /** Counts a try, and older ones for less. */
    void tried(int act, boolean hit) {
        tried[act] = tried[act] * 0.8f + 1;
        landed[act] = landed[act] * 0.8f + (hit ? 1 : 0);
    }

    /** The best thing to do now, or null if nothing is worth it. */
    Move choose(List<Move> moves, long now, Predicate<Move> allowed) {
        Move best = null;
        double most = 0.22;
        for (Move m : moves) {
            if (now < ready[m.act] || !allowed.test(m)) continue;
            double worth = m.fit.applyAsDouble(this) * (0.35 + 0.95 * luck(m.act)) * (0.8 + 0.4 * random.nextDouble());
            if (m.act == last) worth *= m.act == before ? 0.25 : 0.6;
            if (worth > most) {
                most = worth;
                best = m;
            }
        }
        if (best != null) {
            ready[best.act] = now + (long) (best.pause * (0.8 + 0.4 * random.nextDouble()));
            before = last;
            last = best.act;
        }
        return best;
    }

    /** 1 inside the range, falling to 0 over `soft` blocks past either end. */
    public static double within(double x, double low, double high, double soft) {
        return Math.clamp(1 - Math.max(low - x, x - high) / soft, 0, 1);
    }
}
