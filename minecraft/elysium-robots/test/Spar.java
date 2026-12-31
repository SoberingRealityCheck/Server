import dev.elysium.robots.*;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import java.util.*;

/** Scripted fighters, each with one way of playing, against a walker of their own: what it does about them, and what it costs. */
public class Spar implements ModInitializer {
    static final String[] ACT = {"fight","SPIN","BURST","LOAD","LOB","REAR","PAW","CHARGE","SPENT","RAISE","SWIPE","COIL","KICK","CROUCH","LEAP","LANDED","BUCK","DOWN"};
    static final boolean GUN = "sentinel".equals(System.getProperty("foe"));
    static final String[] SACT = {"watch","TRACK","LOCK","FIRE","VENT","MINES","SPIN","BURST","POD","SALVO"};
    static final int LONG = Integer.getInteger("spar", 1800);
    /** Nothing but missiles, two every nine seconds: test/spar.sh TICKS missiles. */
    static final boolean VOLLEY = Boolean.getBoolean("volley");
    class Pen { int sent, struckBy; long ringed; List<Long> warned = new ArrayList<>();
        String style; double cx, cz; Machine w; Mob p; int cool, t, death = -1, openings, backTicks, blows, backBlows, stuck; double hurt, dealt; Vec3 was;
        Map<String,Integer> acts = new LinkedHashMap<>(); List<Mite> mites = new ArrayList<>(); int welded, aboard, knocked; float healed, health; StringBuilder first = new StringBuilder(); int last = -1; Map<String,Float> by = new TreeMap<>(); double range; int n; double moved;
    }
    static final int MITES = Integer.getInteger("mites", 0);
    final List<Pen> pens = new ArrayList<>();
    int t; long began;

    public void onInitialize() {
        ServerLivingEntityEvents.AFTER_DAMAGE.register((e, src, base, taken, blocked) -> { for (Pen q : pens) if (e == q.p) { q.hurt += taken; if (taken > .5) q.struckBy++; if (q.ringed > 0) q.warned.add(q.t - q.ringed); q.by.merge(src.typeHolder().getRegisteredName().replace("elysium_robots:", ""), taken, Float::sum); q.p.setHealth(1000); } });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            ServerLevel level = server.overworld(); t++;
            var c = server.createCommandSourceStack().withSuppressedOutput();
            if (t == 5) { server.setDifficulty(Difficulty.NORMAL, true); server.getCommands().performPrefixedCommand(c, "gamerule spawn_mobs false"); server.getCommands().performPrefixedCommand(c, "forceload add 0 0 230 170"); }
            if (t == 40) { int i = 0; for (String s : (VOLLEY ? new String[] {"still","shield","dodger","late","stroller","roofed","archer","runner"} : GUN ? new String[] {"still","circler","archer","shield","camper","runner","brawler","dodger"} : new String[] {"still","circler","archer","jumper","camper","percher","brawler","sidestep"})) build(level, s, 28 + 58 * (i % 4), 28 + 80 * (i++ / 4)); }
            if (t == 60) { began = System.nanoTime(); server.getCommands().performPrefixedCommand(c, "tick sprint " + (LONG + 20)); }
            if (t < 60) return;
            for (Pen q : pens) step(level, q);
            if (t == 60 + LONG) { for (Pen q : pens) report(q); System.out.printf("[trial] %.2f ms a tick, 8 walkers%n", (System.nanoTime() - began) / 1e6 / LONG); server.halt(false); }
        });
    }
    void build(ServerLevel l, String style, int cx, int cz) {
        Pen q = new Pen(); q.style = style; q.cx = cx; q.cz = cz;
        for (int x = -26; x <= 26; x++) for (int z = -26; z <= 26; z++) if (Math.max(Math.abs(x), Math.abs(z)) == 26) for (int y = -60; y < -54; y++) l.setBlock(new BlockPos(cx + x, y, cz + z), Blocks.STONE.defaultBlockState(), 2);
        for (int[] b : new int[][] {{-9,-4},{8,6},{-6,11},{12,-10}}) for (int x = 0; x < 4; x++) for (int y = 0; y < 3; y++) l.setBlock(new BlockPos(cx + b[0] + x, -60 + y, cz + b[1]), Blocks.STONE.defaultBlockState(), 2);
        if (style.equals("percher")) for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) for (int y = 0; y < 5; y++) l.setBlock(new BlockPos(cx + x, -60 + y, cz + 8 + z), Blocks.STONE.defaultBlockState(), 2);
        if (style.equals("roofed")) for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) l.setBlock(new BlockPos(cx + x, -56, cz + 8 + z), Blocks.STONE.defaultBlockState(), 2);
        q.w = (GUN ? ElysiumRobots.SENTINEL : ElysiumRobots.WALKER).create(l, EntitySpawnReason.COMMAND); q.w.snapTo(cx + .5, -60, cz - 14, 0, 0); q.w.setPersistenceRequired(); l.addFreshEntity(q.w);
        q.p = EntityTypes.VILLAGER.create(l, EntitySpawnReason.COMMAND); q.p.snapTo(cx + .5, style.equals("percher") ? -55 : -60, cz + 8.5, 180, 0); q.p.setPersistenceRequired();
        q.p.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000); q.p.setHealth(1000); q.p.getAttribute(Attributes.STEP_HEIGHT).setBaseValue(1.0); q.p.getBrain().removeAllBehaviors(); l.addFreshEntity(q.p);
        for (int i = 0; i < MITES; i++) { Mite m = ElysiumRobots.MITE.create(l, EntitySpawnReason.COMMAND); m.snapTo(cx - 2 + i * 2, -60, cz - 19, 0, 0); m.setPersistenceRequired(); l.addFreshEntity(m); q.mites.add(m); }
        pens.add(q);
    }
    void go(Pen q, Vec3 way, double speed) {
        if (q.p.hurtTime > 4) return;
        Vec3 v = q.p.getDeltaMovement(), h = way.multiply(1, 0, 1); if (h.length() > .01) h = h.normalize().scale(speed / 20);
        q.p.setDeltaMovement(h.x, v.y, h.z);
    }
    void hit(ServerLevel l, Pen q, float amount, double reach, boolean arrow) {
        if (--q.cool > 0) return;
        Vec3 d = q.w.position().subtract(q.p.position()).multiply(1, 0, 1);
        if (d.length() - 1.4 > reach) return;
        q.cool = arrow ? 22 : 13; float was = q.w.getHealth(); boolean back = q.w.position().subtract(q.p.position()).normalize().dot(Vec3.directionFromRotation(0, GUN ? q.w.aimYaw(1) : q.w.getYRot())) > .47;
        q.w.hurtServer(l, arrow ? l.damageSources().arrow(new net.minecraft.world.entity.projectile.arrow.Arrow(EntityTypes.ARROW, l) {{ setPos(q.p.getEyePosition()); }}, q.p) : l.damageSources().mobAttack(q.p), amount);
        q.blows++; if (back) q.backBlows++; q.dealt += was - q.w.getHealth();
    }
    void step(ServerLevel l, Pen q) {
        if (q.death >= 0) return; q.t++;
        if (!q.w.isAlive()) { q.death = q.t; return; }
        q.w.setTarget(q.p);
        if (VOLLEY) {
            q.w.setNoAi(true);
            if (q.t % 180 == 20 || q.t % 180 == 48) try {
                Missile m = new Missile(ElysiumRobots.MISSILE, l); m.setOwner(q.w);
                var send = Missile.class.getDeclaredMethod("send", Vec3.class, Vec3.class, LivingEntity.class); send.setAccessible(true);
                send.invoke(m, q.w.position().add(0, 3.5, 0), new Vec3(q.t % 180 == 20 ? .2 : -.2, .75, .2), q.p); l.addFreshEntity(m); q.sent++;
            } catch (ReflectiveOperationException e) { throw new RuntimeException(e); }
            boolean ring = !l.getEntitiesOfClass(Mark.class, q.p.getBoundingBox().inflate(12, 6, 12)).isEmpty();
            if (ring && q.ringed == 0) q.ringed = q.t; if (!ring) q.ringed = 0;
        }
        if (Boolean.getBoolean("trace") && (q.style.equals("percher")||q.style.equals("archer")) && q.t%40==0) for (Mite m : q.mites) System.out.printf("[trial] T %s %d walker %.0f %.1f,%.1f hp | mite %.1f,%.1f,%.1f nav %s welding %d on %s v %.2f%n", q.style, q.t, q.w.getHealth(), q.w.getX()-q.cx, q.w.getZ()-q.cz, m.getX()-q.cx, m.getY()+60, m.getZ()-q.cz, m.getNavigation().getTargetPos(), m.welding(), m.onGround(), m.getDeltaMovement().horizontalDistance());
        for (Mite m : q.mites) { if (!m.isAlive()) continue; if (m.welding() >= 0) q.welded++; if (m.aloft()) { q.aboard++; if (q.t % 60 == 0 && m.distanceTo(q.p) < 4 && !q.style.equals("still")) { m.hurtServer(l, l.damageSources().mobAttack(q.p), 7); q.knocked++; } } }
        if (q.w.getHealth() > q.health && q.health > 0) q.healed += q.w.getHealth() - q.health; q.health = q.w.getHealth();
        int a = q.w.act(); if (a != q.last) { q.acts.merge((GUN ? SACT : ACT)[a], 1, Integer::sum); if (a != 0 && q.first.length() < 260) q.first.append((GUN ? SACT : ACT)[a]).append('@').append(q.t).append(' '); q.last = a; if (a == (GUN ? 4 : Walker.SPENT)) q.openings++; }
        Vec3 to = q.w.position().subtract(q.p.position()).multiply(1, 0, 1), way = to.normalize(), round = new Vec3(-way.z, 0, way.x); double far = to.length(); q.range += far; q.n++;
        if (q.was != null) q.moved += q.w.position().distanceTo(q.was); q.was = q.w.position();
        Vec3 nose = Vec3.directionFromRotation(0, GUN ? q.w.aimYaw(1) : q.w.getYRot()); if (way.dot(nose) > .47 && far < 6) q.backTicks++;
        Vec3 home = new Vec3(q.cx, 0, q.cz).subtract(q.p.position()).multiply(1, 0, 1); boolean edge = home.length() > 19;
        Vec3 behind = q.w.position().subtract(nose.scale(3.2)).subtract(q.p.position()).multiply(1, 0, 1);
        switch (q.style) {
            case "circler" -> { if (GUN ? a == 4 : a == Walker.SPENT) go(q, behind.length() > 1 ? behind : to, 5.6); else go(q, edge ? home : round.add(way.scale((far - 4) * .4)), 5.6); hit(l, q, 7, 2.2, false); }
            case "archer" -> { go(q, edge ? home.add(round.scale(6)) : far < 14 ? way.scale(-1).add(round.scale(.5)) : round.scale(.6), 4.3); if (q.p.hasLineOfSight(q.w)) hit(l, q, 8, 40, true); }
            case "jumper" -> { go(q, far > 3.6 ? to : round, 4.3); if (q.p.onGround() && q.t % 14 == 0) q.p.setDeltaMovement(q.p.getDeltaMovement().add(0, .42, 0)); hit(l, q, 7, 2.2, false); }
            case "camper" -> { Vec3 at = new Vec3(q.cx + 10, 0, q.cz + 7.6 + (q.w.getZ() > q.cz + 7 ? -2.4 : 0)).subtract(q.p.position()).multiply(1, 0, 1); go(q, at.length() > .4 ? at : Vec3.ZERO, 4.3); hit(l, q, 7, 2.2, false); if (q.t % 60 < 3 && q.p.hasLineOfSight(q.w)) hit(l, q, 8, 40, true); }
            case "percher" -> { if (q.p.hasLineOfSight(q.w)) hit(l, q, 8, 40, true); }
            case "brawler" -> { go(q, far > 3 ? to : Vec3.ZERO, 5.6); hit(l, q, 7, 2.2, false); }
            case "sidestep" -> { if (a == Walker.CHARGE || a == Walker.PAW && q.w.age(0) > 18) go(q, round, 5.6); else if (a == Walker.SPENT) { go(q, behind.length() > 1 ? behind : to, 5.6); hit(l, q, 7, 2.2, false); } else if (a == Walker.BURST) go(q, edge ? home : round, 5.6); else go(q, edge ? home : far < 9 ? way.scale(-1) : round.scale(.5), 4.3); }
            case "runner" -> { Vec3 r2 = new Vec3(q.t / 45 % 2 == 0 ? 12 : -12, 0, 10).subtract(q.p.position().subtract(q.cx, 0, q.cz)).multiply(1, 0, 1); go(q, r2.length() > 1 ? r2 : Vec3.ZERO, 5.6); if (q.p.hasLineOfSight(q.w)) hit(l, q, 8, 40, true); }
            // stands and faces it with a shield up, moves for nothing
            case "shield" -> { q.p.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, q.w.getEyePosition()); q.p.setYHeadRot(q.p.getYRot()); if (!q.p.isUsingItem()) { q.p.setItemInHand(InteractionHand.OFF_HAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.SHIELD)); q.p.startUsingItem(InteractionHand.OFF_HAND); } }
            // steps out of a ring a quarter of a second after it shows, steps aside as long after the gun has gone still, comes in for the opening
            case "dodger" -> { Mark ring = l.getEntitiesOfClass(Mark.class, q.p.getBoundingBox().inflate(4, 3, 4), m -> m.tickCount > 5 && m.position().subtract(q.p.position()).horizontalDistance() < m.wide() + .8).stream().findFirst().orElse(null);
                if (ring != null) { Vec3 off = q.p.position().subtract(ring.position()).multiply(1, 0, 1); go(q, off.length() > .3 ? off : round, 4.3); }
                else if (a == 2 && q.w.age(0) > Sentinel.LOCK_TICKS - Sentinel.STILL + 5 || a == 3) go(q, round, 4.3); else if (a == 4) { go(q, far > 2.8 ? to : Vec3.ZERO, 5.6); hit(l, q, 7, 2.2, false); } else if (a == 7 || a >= 8) go(q, edge ? home : round.add(way.scale((far - 9) * .2)), 5.6); else if (a == 5) go(q, way.scale(-1), 5.6); else go(q, edge ? home : way.scale((far - 9) * .3), 4.3); }
            // sees the ring half a second late
            case "late" -> { Mark ring = l.getEntitiesOfClass(Mark.class, q.p.getBoundingBox().inflate(4, 3, 4), m -> m.tickCount > 10 && m.position().subtract(q.p.position()).horizontalDistance() < m.wide() + .8).stream().findFirst().orElse(null); if (ring != null) { Vec3 off = q.p.position().subtract(ring.position()).multiply(1, 0, 1); go(q, off.length() > .3 ? off : round, 4.3); } }
            case "stroller" -> go(q, edge ? home : round, 4.3);
            default -> { }
        }
    }
    void report(Pen q) {
        if (VOLLEY) { System.out.printf("[trial] %-9s %d missiles, %d struck, harm %.0f, ticks from ring to blow %s%n", q.style, q.sent, q.struckBy, q.hurt, q.warned); return; }
        double s = q.n / 20.0;
        if (MITES > 0) System.out.printf("[trial] mites: %d of %d left, welding %.0f s, aboard %.0f s, struck off %d times, gave back %.0f health%n", (int) q.mites.stream().filter(LivingEntity::isAlive).count(), MITES, q.welded / 20.0, q.aboard / 20.0, q.knocked, q.healed);
        System.out.printf("[trial] %-9s %s after %.0f s | it took %.0f in %d blows (%d to the back) | dealt %.1f per 10 s %s | mean range %.1f, walked %.1f b/s, at its back %.0f%% | openings %d%n[trial]     %s%n[trial]     %s%n", q.style, q.death >= 0 ? "DEAD" : String.format("health %.0f", q.w.getHealth()), s, q.dealt, q.blows, q.backBlows, q.hurt / s * 10, q.by, q.range / q.n, q.moved / s, 100.0 * q.backTicks / q.n, q.openings, q.acts, q.first);
    }
}
