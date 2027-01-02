package dev.elysium.fauna;

import com.mojang.serialization.Codec;
import dev.elysium.guide.Almanac;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Birds that are in the world already leave when their time comes, and while birds are on the move some flocks pass overhead. Who comes
 * is left to the spawning: {@link Calendar}.
 */
final class Migration {
    /** How much of its species was there when a bird last looked. Of those, as many leave as the species has lost since. */
    private static AttachmentType<Float> SINCE;
    /** A bird that a player has fed, or the young of one: it stays. */
    private static AttachmentType<Boolean> KEPT;

    /** Birds of species that come and go, in the land that is loaded; and those about to leave, with the time they do. */
    private static final Map<Mob, Forms.Form> BIRDS = new HashMap<>();
    private static final Map<Mob, Long> LEAVING = new LinkedHashMap<>();

    /** Out of this many blocks nobody sees a bird go. */
    private static final double SIGHT = 96;
    /** One flock overhead at a time within this distance. Chances are for each player every half minute, by day. */
    private static final double APART = 400, CHANCE = 0.05, MOST = 0.1;

    static void set() {
        SINCE = AttachmentRegistry.create(Identifier.fromNamespaceAndPath("elysium_fauna", "since"), b -> b.persistent(Codec.FLOAT));
        KEPT = AttachmentRegistry.create(Identifier.fromNamespaceAndPath("elysium_fauna", "kept"), b -> b.persistent(Codec.BOOL));
        ServerEntityEvents.ENTITY_LOAD.register((e, level) -> arrive(e, level));
        ServerEntityEvents.ENTITY_UNLOAD.register((e, level) -> { if (e instanceof Mob m) { BIRDS.remove(m); LEAVING.remove(m); } });
        UseEntityCallback.EVENT.register((player, level, hand, e, hit) -> {
            if (!level.isClientSide() && e instanceof Mob m && BIRDS.containsKey(m) && !player.getItemInHand(hand).isEmpty()) ((AttachmentTarget) m).setAttached(KEPT, true);
            return InteractionResult.PASS;
        });
        ServerTickEvents.END_LEVEL_TICK.register(level -> {
            if (level.dimension() != Level.OVERWORLD) return;
            if (!LEAVING.isEmpty() && level.getGameTime() % 5 == 0) leave(level);
            if (level.getGameTime() % 600 != 0) return;
            level.getEntities(ElysiumFauna.PASSAGE, Passage::over).forEach(Entity::discard);      // any the world stopped around, as their players left
            for (ServerPlayer p : level.players()) pass(p);
        });
    }

    static void clear() { BIRDS.clear(); LEAVING.clear(); }

    private static void arrive(Entity e, ServerLevel level) {
        if (!(e instanceof Mob m) || level.dimension() != Level.OVERWORLD) return;
        Forms.Form form = Forms.get(ElysiumFauna.form(m));
        if (!Calendar.moves(form)) return;
        BIRDS.put(m, form);
        AttachmentTarget own = (AttachmentTarget) m;
        if (own.getAttached(SINCE) != null) {
            look(m, form, level, true);
            return;
        }
        own.setAttached(SINCE, (float) Calendar.here(form, Calendar.now));
        if (m.isBaby() && !level.getEntitiesOfClass(Mob.class, m.getBoundingBox().inflate(8), o -> o != m && o.getType() == m.getType() && kept(o)).isEmpty()) own.setAttached(KEPT, true);
    }

    /** The calendar has moved on. */
    static void turn(ServerLevel level) {
        for (var e : List.copyOf(BIRDS.entrySet())) look(e.getKey(), e.getValue(), level, false);
    }

    private static void look(Mob m, Forms.Form form, ServerLevel level, boolean late) {
        if (LEAVING.containsKey(m)) return;
        AttachmentTarget own = (AttachmentTarget) m;
        float before = own.getAttachedOrElse(SINCE, 1f), now = (float) Calendar.here(form, Calendar.now);
        if (now >= before) {
            if (now > before) own.setAttached(SINCE, now);
            return;
        }
        // Birds of a species that are close to one another decide together.
        long flock = BlockPos.asLong(m.getBlockX() >> 6, 0, m.getBlockZ() >> 6) * 31 + form.id().hashCode();
        if (now > 0 && Calendar.unit(flock, Double.doubleToLongBits(Calendar.day)) * before < now || kept(m)) {
            own.setAttached(SINCE, now);
            return;
        }
        // Some time in the next hours, one shortly after the other. Those that should have been gone long ago go at once,
        // or once a ship they live on has had the time to load.
        LEAVING.put(m, level.getGameTime() + (late ? 60 : (long) (Calendar.unit(flock, 7) * 9000) + level.getRandom().nextInt(160)));
    }

    /** Someone's own, or not free to go. */
    private static boolean kept(Mob m) {
        return m.hasCustomName() || m.isLeashed() || m.isPassenger() || m.isVehicle() || m.isPersistenceRequired() || m instanceof TamableAnimal t && t.isTame()
                || ((AttachmentTarget) m).getAttachedOrElse(KEPT, false);
    }

    private static void leave(ServerLevel level) {
        long time = level.getGameTime();
        List<Mob> gone = new ArrayList<>();
        for (Iterator<Map.Entry<Mob, Long>> all = LEAVING.entrySet().iterator(); all.hasNext(); ) {
            var e = all.next();
            Mob m = e.getKey();
            if (time < e.getValue()) continue;
            if (!m.isAlive() || kept(m)) {
                all.remove();
                continue;
            }
            double way = Calendar.way(BIRDS.get(m), m.getX(), m.getZ());
            boolean seen = level.hasNearbyAlivePlayer(m.getX(), m.getY(), m.getZ(), SIGHT);
            if (busy(m) || covered(level, m) || seen && !(flies(Forms.type(m)) && open(level, m, way))) e.setValue(time + 100);      // later, or when nobody looks
            else if (!seen || Passage.leave(level, BIRDS.get(m), m, way + level.getRandom().nextDouble() * 0.5 - 0.25)) gone.add(m);
        }
        gone.forEach(Entity::discard);
    }

    private static boolean flies(String kind) { return kind.startsWith("birdsandflocks:"); }

    /** Has something in its bill, as a crow that took a coin and still owes a gift for it. It goes once it has paid. */
    private static boolean busy(Mob m) { return !m.getMainHandItem().isEmpty(); }

    /** Under a roof, such as a coop's, or aboard a ship. Leaves don't count. */
    private static boolean covered(ServerLevel level, Mob m) {
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, m.getBlockX(), m.getBlockZ()) > m.getBlockY() + 2 || Ships.aboard(level, m);
    }

    /** Whether a bird can rise from here in the way it wants to go without flying through a tree. */
    private static boolean open(ServerLevel level, Mob m, double way) {
        for (int far = 0; far <= 36; far += 4) {
            int x = Mth.floor(m.getX() + Math.cos(way) * far), z = Mth.floor(m.getZ() + Math.sin(way) * far);
            if (level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) > m.getY() + 1.5 + far * 0.6) return false;
        }
        return true;
    }

    // ---- flocks on their way

    /** How a kind of bird travels: fewest, most, and whether in a line. Owls go alone at night, and parakeets stay. */
    private record Habit(int few, int many, boolean line) {}
    private static final Map<String, Habit> HABITS = Map.of(
            "birdsandflocks:river_mallard", new Habit(7, 34, true), "birdsandflocks:marsh_heron", new Habit(3, 11, true),
            "birdsandflocks:shore_gull", new Habit(5, 22, true), "birdsandflocks:azure_swift", new Habit(12, 44, false),
            "birdsandflocks:grove_finch", new Habit(14, 48, false), "birdsandflocks:cloud_dove", new Habit(6, 22, false),
            "birdsandflocks:sable_raven", new Habit(10, 40, false));

    private static void pass(ServerPlayer player) {
        ServerLevel level = player.level();
        if (player.isSpectator() || level.isThundering() || Almanac.sun(level, player.blockPosition()) < 3) return;
        if (player.getY() < level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, player.getBlockX(), player.getBlockZ()) - 6) return;       // below ground
        int region = ElysiumFauna.region(level, player.getX(), player.getZ());
        if (level.getRandom().nextDouble() < Math.min(MOST, CHANCE * moving(region).values().stream().mapToDouble(x -> x).sum())) pass(level, player.position(), region);
    }

    /** The region's species that are on the move today, and how much. */
    private static Map<Flock, Double> moving(int region) {
        Map<Flock, Double> out = new LinkedHashMap<>();
        Map<String, List<Forms.Form>> forms = Forms.of(region);
        if (forms != null) for (String kind : new java.util.TreeSet<>(HABITS.keySet())) for (Forms.Form f : forms.getOrDefault(kind, List.of())) {
            double n = Calendar.passing(f);
            if (n > 0.05) out.put(new Flock(f, kind), n);
        }
        return out;
    }
    private record Flock(Forms.Form form, String kind) {}

    /** Sends a flock of one of them over a place. Null if none is on the move, or one is in the air already. */
    static Passage pass(ServerLevel level, Vec3 near, int region) {
        Map<Flock, Double> moving = moving(region);
        if (moving.isEmpty() || !level.getEntities(ElysiumFauna.PASSAGE, p -> !p.leaving() && p.position().subtract(near).horizontalDistance() < APART).isEmpty()) return null;
        RandomSource r = level.getRandom();
        double left = r.nextDouble() * moving.values().stream().mapToDouble(x -> x).sum();
        Flock who = null;
        for (var e : moving.entrySet()) if ((left -= e.getValue()) < 0 || who == null) { who = e.getKey(); if (left < 0) break; }
        Habit habit = HABITS.get(who.kind);
        double way = Calendar.way(who.form, near.x, near.z) + r.nextGaussian() * 0.22, aside = (r.nextDouble() - 0.5) * 90;
        double x = near.x - Math.sin(way) * aside, z = near.z + Math.cos(way) * aside;
        // Over the ground and trees on their way, higher where those are. Small birds fly lower than ducks and herons.
        double[] top = new double[3];
        for (int part = 0; part < 3; part++) {
            top[part] = part == 0 ? near.y + 4 : top[0];
            for (int far = -64; far <= 64; far += 8) {
                int along = far + new int[]{0, -124, 124}[part];
                BlockPos p = BlockPos.containing(x + Math.cos(way) * along, near.y, z + Math.sin(way) * along);
                if (level.isLoaded(p)) top[part] = Math.max(part == 0 || far > -64 ? top[part] : -1e9, level.getHeight(Heightmap.Types.MOTION_BLOCKING, p.getX(), p.getZ()));
            }
        }
        double high = top[0] + 10 + r.nextDouble() * (habit.line ? 26 : 14), share = r.nextDouble();        // squared: large flocks are the rarer ones
        return Passage.over(level, who.form, who.kind, new Vec3(x, high, z), near.y, way, top[1] - top[0], top[2] - top[0],
                habit.few + (int) (share * share * (habit.many - habit.few + 1)), habit.line);
    }

    private Migration() {}
}
