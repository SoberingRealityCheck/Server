package dev.elysium.mounts;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/**
 * Epona's blessing: a mount hears the whistle from anywhere in the same world. The world keeps where each blessed mount was last seen. Called, the
 * land there is loaded, the animal itself is moved to where its rider cannot see it, and it runs the rest of the way (Company.come).
 */
final class Afar {
    /** Where a blessed mount was last seen, and who rode it last. */
    private record Left(GlobalPos at, UUID rider) {
        static final Codec<Left> CODEC = RecordCodecBuilder.create(i -> i.group(GlobalPos.CODEC.fieldOf("at").forGetter(Left::at), UUIDUtil.STRING_CODEC.fieldOf("rider").forGetter(Left::rider)).apply(i, Left::new));
    }

    private static final class Book extends SavedData {
        static final Codec<Book> CODEC = Codec.unboundedMap(UUIDUtil.STRING_CODEC, Left.CODEC).xmap(m -> { Book b = new Book(); b.mounts.putAll(m); return b; }, b -> b.mounts);
        static final SavedDataType<Book> TYPE = new SavedDataType<>(ElysiumMounts.id("mounts"), Book::new, CODEC, DataFixTypes.LEVEL);
        final Map<UUID, Left> mounts = new HashMap<>();
    }

    /** One that is being fetched: its land is loading. */
    private static final class Fetch { UUID mount; Left left; int ticks; }

    /**
     * Land kept loaded until the next save of the world. The place it left and the place it came to are then written by the same save, so a crash
     * between the two cannot leave it in both, or in neither.
     */
    private static final class Hold { ServerLevel level; ChunkPos from; UUID mount; int ticks; }

    private static final Map<UUID, Fetch> FETCHES = new HashMap<>();
    private static final List<Hold> HOLDS = new ArrayList<>();
    private static final int PATIENCE = 400, LONGEST = 24000;

    private Afar() {}

    static void clear() { FETCHES.clear(); HOLDS.clear(); }

    static void saved() { HOLDS.clear(); }

    private static Book book(MinecraftServer server) { return server.overworld().getDataStorage().computeIfAbsent(Book.TYPE); }

    static boolean blessed(AbstractHorse m) { return m.isTamed() && Prayers.has(m, Prayers.KINSHIP); }

    // Where they are ----------------------------------------------------------------------------

    static void ridden(AbstractHorse m, ServerPlayer rider) {
        Book book = book(rider.level().getServer());
        if (blessed(m)) book.mounts.put(m.getUUID(), new Left(GlobalPos.of(m.level().dimension(), m.blockPosition()), rider.getUUID()));
        else if (book.mounts.remove(m.getUUID()) == null) return;
        book.setDirty();
    }

    /** It is loaded, unloaded or about to be saved: wherever it was led or carried meanwhile is where it is. */
    static void seen(Entity e, ServerLevel level) {
        if (!(e instanceof AbstractHorse m)) return;
        Book book = book(level.getServer());
        Left left = book.mounts.get(m.getUUID());
        if (left == null) return;
        var why = m.getRemovalReason();
        if (why == Entity.RemovalReason.CHANGED_DIMENSION) return;                                         // it is loaded there next
        if (why != null && why.shouldDestroy()) book.mounts.remove(m.getUUID());
        else {
            GlobalPos now = GlobalPos.of(level.dimension(), m.blockPosition());
            if (now.equals(left.at())) return;
            book.mounts.put(m.getUUID(), new Left(now, left.rider()));
        }
        book.setDirty();
    }

    static void saving(MinecraftServer server) {
        for (UUID id : List.copyOf(book(server).mounts.keySet())) {
            ServerLevel level = server.getLevel(book(server).mounts.get(id).at().dimension());
            Entity e = level == null ? null : level.getEntity(id);
            if (e != null) seen(e, level);
        }
    }

    // The call ----------------------------------------------------------------------------------

    /** Why it is not coming (see answer), or null if it is on its way. */
    static String call(ServerPlayer p, UUID mount) {
        if (FETCHES.containsKey(p.getUUID())) return null;
        Left left = mount == null ? null : book(p.level().getServer()).mounts.get(mount);
        if (left == null) return mount == null ? "no_answer" : "too_far";
        if (left.at().dimension() != p.level().dimension()) return "elsewhere";
        if (taken(p, mount)) return "no_answer";
        Entity here = p.level().getEntity(mount);
        if (here instanceof AbstractHorse h) {
            String no = refuses(p, h);
            if (no != null) return no;
        }
        if (spot(p, 0) == null) return "no_way";
        Fetch f = new Fetch();
        f.mount = mount;
        f.left = left;
        FETCHES.put(p.getUUID(), f);
        return null;
    }

    /** It is on its way to someone else. */
    static boolean taken(ServerPlayer p, UUID mount) {
        for (var f : FETCHES.entrySet()) if (!f.getKey().equals(p.getUUID()) && f.getValue().mount.equals(mount)) return true;
        return Company.comingToOther(p, mount);
    }

    /** It comes to who rode it last and to whose it is, unless it is in use, tied up, or has lost its blessing. */
    private static String refuses(ServerPlayer p, AbstractHorse m) {
        if (!m.isAlive()) return "no_answer";
        if (m.isPassenger()) return "tied";                                                                  // in a boat, or on a seat
        if (m.isVehicle()) return "in_use";
        if (m.getLeashData() != null) return "tied";                                                         // also just loaded, when it has yet to find its knot
        if (!blessed(m)) return "too_far";
        Left left = book(p.level().getServer()).mounts.get(m.getUUID());
        var owner = m.getOwnerReference();
        return left != null && left.rider().equals(p.getUUID()) || owner != null && owner.getUUID().equals(p.getUUID()) ? null : "no_answer";
    }

    static void tick(MinecraftServer server) {
        for (var i = FETCHES.entrySet().iterator(); i.hasNext(); ) {
            var e = i.next();
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            String said = p == null ? "" : fetch(p, e.getValue());
            if (said == null) continue;
            i.remove();
            if (!said.isEmpty()) answer(p, e.getValue().mount, said);
        }
        for (Hold h : HOLDS) {
            if (h.ticks++ % 100 != 0) continue;
            load(h.level, h.from);
            Entity m = h.level.getEntity(h.mount);
            if (m != null) load(h.level, m.chunkPosition());
        }
        HOLDS.removeIf(h -> h.ticks > LONGEST);
    }

    private static void load(ServerLevel level, ChunkPos at) { level.getChunkSource().addTicketWithRadius(TicketType.PORTAL, at, 1); }

    /**
     * What comes back when it is not coming. Nothing is written: a blessed one that hears is heard from its own side, far off, and
     * one in another dimension as if from under water. From any other there is silence.
     */
    static void answer(ServerPlayer p, UUID mount, String what) {
        Left left = mount == null ? null : book(p.level().getServer()).mounts.get(mount);
        if (left == null) return;
        switch (what) {
            case "elsewhere" -> cry(p, p.position().subtract(p.getLookAngle().scale(6)), SoundEvents.HORSE_AMBIENT, 0.35f, 0.5f);
            case "tied" -> cry(p, Vec3.atCenterOf(left.at().pos()), SoundEvents.HORSE_ANGRY, 0.4f, 0.9f);
            case "no_way" -> cry(p, Vec3.atCenterOf(left.at().pos()), SoundEvents.HORSE_AMBIENT, 0.4f, 0.9f);
            default -> {}
        }
    }

    /** A voice from that side, no further off than it can be heard. */
    static void cry(ServerPlayer p, Vec3 from, SoundEvent voice, float volume, float pitch) {
        Vec3 way = from.subtract(p.position());
        if (way.length() > 12) way = way.normalize().scale(12);
        p.level().playSound(null, p.getX() + way.x, p.getY() + way.y, p.getZ() + way.z, voice, SoundSource.NEUTRAL, volume, pitch);
    }

    /** Null while it goes on, otherwise why it ended, if there is a why. */
    private static String fetch(ServerPlayer p, Fetch f) {
        ServerLevel level = p.level();
        if (level.dimension() != f.left.at().dimension() || !p.isAlive()) return "";
        // The whistle comes back twice from far away, which one for a mount without the blessing does not.
        f.ticks++;
        if (f.ticks == 9 || f.ticks == 18) level.playSound(null, p.blockPosition(), SoundEvents.NOTE_BLOCK_FLUTE.value(), SoundSource.PLAYERS, f.ticks == 9 ? 0.35f : 0.15f, 1.6f);
        if (!(level.getEntity(f.mount) instanceof AbstractHorse m) || f.ticks < 30) {
            if (f.ticks % 20 == 1) load(level, ChunkPos.containing(f.left.at().pos()));
            return f.ticks > PATIENCE ? "no_answer" : null;
        }
        String no = refuses(p, m);
        if (no != null) return no;
        if (!bring(p, m, 0)) return "no_way";
        Company.coming(p, m);
        return "";
    }

    /** Moves it to where its rider cannot see it, nearer with each try. It is the same animal all the way, never a copy. */
    static boolean bring(ServerPlayer p, AbstractHorse m, int tried) {
        ServerLevel level = p.level();
        Vec3 to = spot(p, tried);
        if (to == null) return false;
        Hold h = new Hold();
        h.level = level;
        h.from = m.chunkPosition();
        h.mount = m.getUUID();
        HOLDS.add(h);
        m.getNavigation().stop();
        m.clearHome();
        Deck.leave(m);
        m.setDeltaMovement(Vec3.ZERO);
        m.resetFallDistance();
        m.teleportTo(to.x, to.y, to.z);
        m.setYRot((float) (Mth.atan2(p.getZ() - to.z, p.getX() - to.x) * Mth.RAD_TO_DEG) - 90);
        m.setYBodyRot(m.getYRot());
        m.setYHeadRot(m.getYRot());
        cry(p, to, m instanceof Elk ? SoundEvents.HORSE_BREATHE : SoundEvents.HORSE_AMBIENT, 0.8f, 0.95f);
        return true;
    }

    // Where it can come from --------------------------------------------------------------------

    private static final int[][] RINGS = {{26, 44}, {18, 34}, {12, 24}, {8, 16}};
    private static final int HIGH = 12;

    /** Firm ground with room for it, out of the player's sight, on the same surface as they are: under the sky, or under the same roof. */
    private static Vec3 spot(ServerPlayer p, int tried) {
        ServerLevel level = p.level();
        var random = level.getRandom();
        boolean open = true;
        for (int h = 2; h <= HIGH && open; h++) {
            BlockPos at = p.blockPosition().above(h);
            var s = level.getBlockState(at);
            open = s.is(BlockTags.LEAVES) || s.getCollisionShape(level, at).isEmpty();
        }
        Vec3 look = p.getLookAngle(), eye = p.getEyePosition();
        for (int ring = Math.min(tried, RINGS.length - 1); ring < RINGS.length; ring++)
            for (int i = 0; i < 48; i++) {
                double far = Mth.lerp(random.nextDouble(), RINGS[ring][0], RINGS[ring][1]), turn = random.nextDouble() * Math.PI * 2;
                int x = Mth.floor(p.getX() + Math.cos(turn) * far), z = Mth.floor(p.getZ() + Math.sin(turn) * far);
                if (!level.isPositionEntityTicking(new BlockPos(x, p.getBlockY(), z))) continue;
                double y = open ? under(level, x, p.getBlockY() + HIGH, z) : level(level, x, p.getBlockY(), z);
                if (Double.isNaN(y)) continue;
                Vec3 at = new Vec3(x + 0.5, y, z + 0.5);
                AABB room = new AABB(at.x - 0.75, y + 0.01, at.z - 0.75, at.x + 0.75, y + 2.6, at.z + 0.75);
                if (!level.noCollision(room) || level.containsAnyLiquid(room)) continue;
                Vec3 head = at.add(0, 1.8, 0), way = head.subtract(eye);
                boolean seen = way.normalize().dot(look) > 0.35
                        && level.clip(new ClipContext(eye, head, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, p)).getType() == HitResult.Type.MISS;
                if (!seen) return at;
            }
        return null;
    }

    /** The first ground under a height in the open, or none if that height is inside a hill or there is a long way down. */
    private static double under(Level level, int x, int top, int z) {
        for (int y = top; y > top - 2 * HIGH; y--) {
            double floor = floor(level, x, y, z);
            if (Double.isNaN(floor)) continue;
            return y == top || floor < 0 ? Double.NaN : floor;
        }
        return Double.NaN;
    }

    /** The floor nearest to a height. */
    private static double level(Level level, int x, int y, int z) {
        for (int d = 0; d <= 6; d++)
            for (int side = -1; side <= (d == 0 ? -1 : 1); side += 2) {
                double floor = floor(level, x, y - 1 + d * side, z);
                if (!Double.isNaN(floor) && floor > 0 && Double.isNaN(floor(level, x, Mth.floor(floor) + 1, z)) && Double.isNaN(floor(level, x, Mth.floor(floor) + 2, z))) return floor;
            }
        return Double.NaN;
    }

    /** How high one stands on this block: no number if there is nothing to stand on, less than nothing if it is no place to stand. */
    private static double floor(Level level, int x, int y, int z) {
        BlockPos at = new BlockPos(x, y, z);
        if (!level.isLoaded(at)) return Double.NaN;
        var s = level.getBlockState(at);
        if (!s.getFluidState().isEmpty()) return -1;
        var shape = s.getCollisionShape(level, at);
        if (shape.isEmpty() || s.is(BlockTags.LEAVES)) return Double.NaN;
        boolean whole = shape.min(Direction.Axis.X) <= 0 && shape.max(Direction.Axis.X) >= 1 && shape.min(Direction.Axis.Z) <= 0 && shape.max(Direction.Axis.Z) >= 1;
        return !whole || s.is(Blocks.MAGMA_BLOCK) || s.is(BlockTags.CAMPFIRES) ? -1 : y + shape.max(Direction.Axis.Y);
    }
}
