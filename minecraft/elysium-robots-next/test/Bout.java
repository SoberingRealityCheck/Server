import dev.elysium.robots.*;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.phys.*;
import java.util.*;

/** The later machines, each on a copy of its place in the practice ground, against scripted fighters with one habit apiece. */
public class Bout implements ModInitializer {
    static final int LONG = Integer.getInteger("bout", 1000);
    static final class Pen { String foe, style; Arena.Site s; Machine w; Mob p; int t, cool, last = -1, blows, still, death = -1; double dealt, hurt; Vec3 at; Map<Integer, Integer> acts = new TreeMap<>(); Map<String, Float> by = new TreeMap<>(); StringBuilder first = new StringBuilder(); double range, moved; Vec3 was; }
    final List<Pen> pens = new ArrayList<>();
    int t; long began;

    public void onInitialize() {
        ServerLivingEntityEvents.AFTER_DAMAGE.register((e, src, base, taken, blocked) -> { for (Pen q : pens) if (e == q.p) { q.hurt += taken; q.by.merge(src.typeHolder().getRegisteredName().replace("elysium_robots:", "").replace("minecraft:", ""), taken, Float::sum); q.p.setHealth(1000); } });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            ServerLevel l = server.overworld(); t++;
            var c = server.createCommandSourceStack().withSuppressedOutput();
            if (t == 5) { server.setDifficulty(Difficulty.NORMAL, true); server.getCommands().performPrefixedCommand(c, "gamerule spawn_mobs false"); server.getCommands().performPrefixedCommand(c, "forceload add -20 -60 235 60"); server.getCommands().performPrefixedCommand(c, "forceload add -60 200 215 310"); }
            if (t == 60) {
                int i = 0;
                for (String s : new String[] {"ladder", "ledge", "archer", "foot"}) pen(l, "climber", s, new Arena.Site(i++ * 40, -40, 16, 0, 0, 0, ""), 2.5, 16, 0);
                i = 0;
                for (String s : new String[] {"brawler", "circler", "archer", "dodger"}) pen(l, "gardener", s, new Arena.Site(i++ * 45, 20, 22, 0, 0, 0, ""), 0, -3, 0);
                i = 0;
                for (String s : new String[] {"walker", "archer", "dodger"}) pen(l, "lineman", s, new Arena.Site(i++ * 65, 230, 34, 0, 0, 0, ""), 5, 1, 0);
                i = 0;
                for (String s : new String[] {"swimmer", "bank"}) pen(l, "dredger", s, new Arena.Site(i++ * 110, 295, 50, 0, 0, 0, ""), 0, 3, -14);
            }
            if (t == 80) { began = System.nanoTime(); server.getCommands().performPrefixedCommand(c, "tick sprint " + (LONG + 20)); }
            if (t < 80) return;
            for (Pen q : pens) step(l, q);
            if (t == 80 + LONG) { for (Pen q : pens) report(q); System.out.printf("[trial] %.2f ms a tick, %d machines%n", (System.nanoTime() - began) / 1e6 / LONG, pens.size()); server.halt(false); }
        });
    }

    void pen(ServerLevel l, String foe, String style, Arena.Site s, double mx, double mup, double mz) {
        if (!foe.contains(System.getProperty("only", ""))) return;
        Pen q = new Pen(); q.foe = foe; q.style = style; q.s = s;
        RandomSource r = RandomSource.create(5 + pens.size());
        switch (foe) { case "climber" -> Arena.mast(l, s, r); case "gardener" -> Arena.garden(l, s, r); case "lineman" -> Arena.hall(l, s, r); default -> Arena.lake(l, s, r); }
        EntityType<?> type = switch (foe) { case "climber" -> NextRobots.CLIMBER; case "gardener" -> NextRobots.GARDENER; case "lineman" -> NextRobots.LINEMAN; default -> NextRobots.DREDGER; };
        q.w = (Machine) type.create(l, EntitySpawnReason.COMMAND);
        double z = switch (foe) { case "gardener" -> s.z() - 3; case "dredger" -> s.z() - 14; default -> s.z(); };
        q.w.snapTo(s.x() + (foe.equals("climber") ? 2.5 : mx) + .5, Arena.FLOOR + (foe.equals("gardener") ? 0 : mup), z + .5, 0, 0);
        q.w.setPersistenceRequired(); l.addFreshEntity(q.w);
        q.p = EntityTypes.VILLAGER.create(l, EntitySpawnReason.COMMAND);
        double pz = switch (foe) { case "climber" -> style.equals("archer") ? 14 : 1.2; case "gardener" -> 11; case "lineman" -> 6; default -> style.equals("bank") ? 39 : 8; };
        q.p.snapTo(s.x() + .5, Arena.FLOOR + (foe.equals("dredger") ? 5 : 0), s.z() + pz + .5, 180, 0); q.p.setPersistenceRequired();
        q.p.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000); q.p.setHealth(1000); q.p.getAttribute(Attributes.STEP_HEIGHT).setBaseValue(1.0); q.p.getBrain().removeAllBehaviors(); l.addFreshEntity(q.p);
        q.at = q.p.position();
        pens.add(q);
    }

    void go(Pen q, Vec3 way, double speed) {
        if (q.p.hurtTime > 4) return;
        Vec3 v = q.p.getDeltaMovement(), h = way.multiply(1, 0, 1); if (h.length() > .01) h = h.normalize().scale(speed / 20);
        q.p.setDeltaMovement(h.x, q.p.isInWater() ? .03 : v.y, h.z);
    }

    void hit(ServerLevel l, Pen q, float amount, double reach, boolean arrow) {
        if (--q.cool > 0 || q.w.getBoundingBox().distanceToSqr(q.p.getEyePosition()) > reach * reach) return;
        q.cool = arrow ? 22 : 13; float was = q.w.getHealth();
        q.w.hurtServer(l, arrow ? l.damageSources().arrow(new Arrow(EntityTypes.ARROW, l) {{ setPos(q.p.getEyePosition()); }}, q.p) : l.damageSources().mobAttack(q.p), amount);
        q.blows++; q.dealt += was - q.w.getHealth();
    }

    void step(ServerLevel l, Pen q) {
        if (q.death >= 0) return; q.t++;
        if (!q.w.isAlive()) { q.death = q.t; return; }
        if (q.t == 1) q.w.hurtServer(l, l.damageSources().mobAttack(q.p), 1);
        int a = q.w.act();
        if (a != q.last) { q.acts.merge(a, 1, Integer::sum); if (q.first.length() < 170) q.first.append(a).append('@').append(q.t).append(' '); q.last = a; }
        Vec3 to = q.w.position().subtract(q.p.position()).multiply(1, 0, 1), way = to.normalize(), round = new Vec3(-way.z, 0, way.x), home = new Vec3(q.s.x() + .5, 0, q.s.z() + .5).subtract(q.p.position()).multiply(1, 0, 1);
        double far = to.length(); q.range += far; if (q.was != null) q.moved += q.was.distanceTo(q.w.position()); q.was = q.w.position();
        boolean see = q.p.hasLineOfSight(q.w);
        switch (q.foe) {
            case "climber" -> {
                double y = q.p.getY() - Arena.FLOOR;
                switch (q.style) {
                    case "ladder", "ledge" -> {
                        // up the ladder; the second one steps out on the ring below when it clenches, and goes for it once it has come down
                        if (q.p.hurtTime > 5 && q.p.getZ() - q.s.z() > 2) { q.p.setNoGravity(false); q.still = 30; }
                        if (q.still > 0) { q.still--; if (q.p.onGround() && q.still < 10) q.still = 0; if (q.still == 0) { q.p.snapTo(q.s.x() + .5, q.p.getY(), q.s.z() + 1.5); q.p.setNoGravity(true); } hit(l, q, 7, 3, false); return; }
                        q.p.setNoGravity(true); q.p.setDeltaMovement(Vec3.ZERO);
                        boolean out = q.style.equals("ledge") && (a == Climber.CLENCH && q.w.age(0) > 8 || a == Climber.SLIDE);
                        double x = q.s.x() + .5, z = q.s.z() + (out ? 3.1 : 1.45);
                        if (out) { int ring = y > 24 ? 25 : y > 18 ? 19 : y > 11 ? 12 : y > 5 ? 6 : 0; q.p.setPos(x, Arena.FLOOR + ring, z); }
                        else q.p.setPos(x, Arena.FLOOR + Math.clamp(y + Math.signum(q.w.getY() - 1 - q.p.getY()) * (a == Climber.SPENT ? .14 : .11), 0, 25), z);
                        hit(l, q, 7, 3, false);
                    }
                    case "archer" -> { go(q, round.scale(q.t / 70 % 2 == 0 ? 1 : -1).add(way.scale((far - 13) * .2)), 3.5); if (see) hit(l, q, 8, 40, true); }
                    default -> { go(q, far > 2.6 ? to : Vec3.ZERO, 4.3); hit(l, q, 7, 3, false); }
                }
            }
            case "gardener" -> {
                boolean edge = home.length() > 13; Vec3 nose = Vec3.directionFromRotation(0, q.w.getYRot()), behind = q.w.position().subtract(nose.scale(2.4)).subtract(q.p.position());
                switch (q.style) {
                    case "brawler" -> { go(q, far > 2.4 ? to : Vec3.ZERO, 5.6); hit(l, q, 7, 3, false); }
                    case "circler" -> { go(q, edge ? home : behind.length() > 1 ? round.add(behind.normalize()) : Vec3.ZERO, 5.6); hit(l, q, 7, 3, false); }
                    case "archer" -> { go(q, edge ? home.add(round.scale(5)) : far < 9 ? way.scale(-1).add(round.scale(.6)) : round.scale(.6), 4.3); if (see) hit(l, q, 8, 40, true); }
                    default -> { if (a == Gardener.POINT && q.w.age(0) > 14 || a == Gardener.JAB) go(q, round, 5.6); else if (a == Gardener.STUCK) { go(q, behind.length() > 1 ? behind : to, 5.6); if (behind.length() < 2) hit(l, q, 7, 3.4, false); } else go(q, edge ? home : way.scale((far - 8) * .4).add(round.scale(.4)), 5); }
                }
            }
            case "lineman" -> {
                boolean edge = Math.abs(q.p.getX() - q.s.x()) > 20 || Math.abs(q.p.getZ() - q.s.z()) > 8;
                switch (q.style) {
                    case "walker" -> { go(q, new Vec3(q.t / 160 % 2 == 0 ? 1 : -1, 0, Math.sin(q.t * .03) * .4), 4.3); hit(l, q, 7, 3, false); }
                    case "archer" -> { go(q, edge ? home : round.scale(q.t / 60 % 2 == 0 ? .6 : -.6), 4.3); if (see) hit(l, q, 8, 40, true); }
                    default -> { boolean danger = a == Lineman.POISE && q.w.age(0) > 12 || a == Lineman.DROP || a == Lineman.WIND && q.w.age(0) > 10 || a == Lineman.SWOOP; if (danger) go(q, edge ? home : round, 5.6); else if (a == Lineman.DOWN || a == Lineman.STUNNED) { go(q, far > 2 ? to : Vec3.ZERO, 5.6); hit(l, q, 7, 3, false); } else if (a == Lineman.WHEEL || a == Lineman.SWEEP) go(q, way.scale(-1), 5.6); else go(q, edge ? home : round, 4.3); }
                }
            }
            default -> {
                if (q.style.equals("bank")) { go(q, new Vec3(q.t / 90 % 2 == 0 ? 1 : -1, 0, 0), 2.5); if (see) hit(l, q, 8, 60, true); }
                else { go(q, home.length() > 20 ? home : new Vec3(Math.cos(q.t * .02), 0, Math.sin(q.t * .02)), 4); hit(l, q, 7, 3, false); }
            }
        }
    }

    void report(Pen q) {
        double s = q.t / 20.0;
        System.out.printf("[trial] %-8s %-8s %s after %.0f s | took %.0f in %d | dealt %.1f per 10 s %s | range %.1f, moved %.1f b/s | acts %s%n[trial]     %s%n", q.foe, q.style, q.death >= 0 ? "DEAD" : String.format("health %.0f", q.w.getHealth()), s, q.dealt, q.blows, q.hurt / s * 10, q.by, q.range / q.t, q.moved / s, q.acts, q.first);
    }
}
