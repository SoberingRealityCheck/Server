package dev.elysium.guide.client;

import dev.elysium.guide.Guide;
import dev.elysium.guide.Locals;
import dev.elysium.guide.Net;
import dev.elysium.guide.Spyglass;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.ParticleGroup;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Field;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

/**
 * World Alive's flat birds, butterflies, moths, cicadas and geckos. They are particles, drawn only by the player's own game, so
 * the server cannot see them: this finds the one nearest the middle of the glass and reports it. World Alive has no interface for
 * other mods and is optional, so it is read by name.
 */
final class Critters {
    private static final String HOME = "pigcart.cosycritters.particle.";
    private static final int EVERY = 2;

    private static Field groups, members;
    private static boolean broken;
    /** What a particle class is recorded as: its species field, or a fixed id where it has none. Classes that are neither are left out. */
    private static final Map<Class<?>, Object> KINDS = new HashMap<>();

    private static Particle last;
    private static String lastId = "";

    /** Reports the critter being looked at, every few ticks while the spyglass is up. */
    static void tick(Minecraft mc) {
        if (mc.player == null || !mc.player.isScoping()) { last = null; lastId = ""; return; }
        if (broken || mc.player.tickCount % EVERY != 0 || !ClientPlayNetworking.canSend(Net.Glimpse.TYPE)) return;
        try {
            find(mc);
        } catch (ReflectiveOperationException | RuntimeException e) {
            broken = true;
            LoggerFactory.getLogger("elysium_guide").warn("cannot read World Alive's birds; the spyglass will pass over them", e);
        }
        if (last != null) ClientPlayNetworking.send(new Net.Glimpse(lastId, middle(last), size(last)));
    }

    /** Where the critter of this species seen last is now, or null if it is gone. */
    static Vec3 at(String species) {
        return last != null && last.isAlive() && lastId.equals(Locals.plain(species)) ? middle(last) : null;
    }

    private static void find(Minecraft mc) throws ReflectiveOperationException {
        if (groups == null) {
            groups = open(ParticleEngine.class, "particles");
            members = open(ParticleGroup.class, "particles");
        }
        Vec3 from = mc.player.getEyePosition(), aim = mc.player.getViewVector(1);
        Particle best = null;
        String id = "";
        double least = Spyglass.AIM;
        for (Object group : ((Map<?, ?>) groups.get(mc.particleEngine)).values()) {
            for (Object o : (Collection<?>) members.get(group)) {
                if (!o.getClass().getName().startsWith(HOME)) continue;
                Particle p = (Particle) o;
                Vec3 to = middle(p).subtract(from);
                double d = to.length();
                if (d < 0.5 || d > Spyglass.RANGE || !p.isAlive()) continue;
                double off = Math.acos(Math.max(-1, Math.min(1, aim.dot(to) / d))) - Math.atan(size(p) / d);
                if (p == last) off -= Math.toRadians(1);
                if (off >= least) continue;
                String species = species(p);
                if (species == null || !Spyglass.clear(mc.level, from, middle(p))) continue;
                best = p;
                id = species;
                least = off;
            }
        }
        last = best;
        lastId = id;
    }

    private static String species(Particle p) throws ReflectiveOperationException {
        Object kind = KINDS.get(p.getClass());
        if (kind == null) {
            String name = p.getClass().getSimpleName();
            kind = "";
            for (Class<?> c = p.getClass(); c != null && c != Particle.class && kind.equals(""); c = c.getSuperclass())
                for (Field f : c.getDeclaredFields())
                    if (f.getName().equals("species")) { f.setAccessible(true); kind = f; }
            if (kind.equals("") && (name.equals("CicadaParticle") || name.equals("MothParticle")))
                kind = "worldalive:" + name.substring(0, name.indexOf("Particle")).toLowerCase(java.util.Locale.ROOT);
            KINDS.put(p.getClass(), kind);
        }
        String id = "";
        if (kind instanceof Field f) {
            Object s = f.get(p);
            if (s != null) id = String.valueOf(open(s.getClass(), "id").get(s));
        } else id = (String) kind;
        return Guide.page(id, 0) == null ? null : id;
    }

    private static Field open(Class<?> c, String name) throws NoSuchFieldException {
        Field f = c.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    /** They are drawn around their position, which is the foot of their box. */
    private static Vec3 middle(Particle p) {
        AABB b = p.getBoundingBox();
        return new Vec3((b.minX + b.maxX) / 2, b.minY, (b.minZ + b.maxZ) / 2);
    }

    private static float size(Particle p) {
        AABB b = p.getBoundingBox();
        return (float) Math.max(0.15, Math.min(1.5, Math.max(b.getXsize(), b.getYsize()) / 2));
    }

    private Critters() {}
}
