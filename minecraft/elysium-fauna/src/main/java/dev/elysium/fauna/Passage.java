package dev.elysium.fauna;

import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/**
 * Birds on migration, as a single entity: a flock that flies over, or one bird that rises from where it stood and goes. The server keeps
 * what they are, where and when they began and which way they fly; every player's game draws them from that (client.PassageRenderer).
 */
public final class Passage extends Entity {
    /** Blocks from the middle of a flock's way to either end, and blocks a second. */
    static final double REACH = 190, PACE = 10;
    private static final double LEAVES = 32;                               // seconds until a bird that has left is out of sight

    private static final EntityDataAccessor<Integer> SEED = SynchedEntityData.defineId(Passage.class, EntityDataSerializers.INT);
    /** 0 for a single bird that leaves. */
    private static final EntityDataAccessor<Integer> COUNT = SynchedEntityData.defineId(Passage.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<String> KIND = SynchedEntityData.defineId(Passage.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Boolean> LINE = SynchedEntityData.defineId(Passage.class, EntityDataSerializers.BOOLEAN);
    /** The middle of a flock's way, or the place a bird leaves, to a sixteenth of a block. */
    private static final EntityDataAccessor<BlockPos> PLACE = SynchedEntityData.defineId(Passage.class, EntityDataSerializers.BLOCK_POS);
    private static final EntityDataAccessor<Integer> WITHIN = SynchedEntityData.defineId(Passage.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Long> BEGAN = SynchedEntityData.defineId(Passage.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Float> WAY = SynchedEntityData.defineId(Passage.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> TURNED = SynchedEntityData.defineId(Passage.class, EntityDataSerializers.FLOAT);

    /** How much higher a flock flies at the start and the end of its way than in the middle, where the land is higher there. */
    private static final EntityDataAccessor<Float> FIRST = SynchedEntityData.defineId(Passage.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> LAST = SynchedEntityData.defineId(Passage.class, EntityDataSerializers.FLOAT);

    /** For the client's renderer: the birds it draws. */
    public Object drawn;

    public Passage(EntityType<? extends Passage> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        b.define(SEED, 0);
        b.define(COUNT, 0);
        b.define(KIND, "");
        b.define(LINE, false);
        b.define(PLACE, BlockPos.ZERO);
        b.define(WITHIN, 0);
        b.define(BEGAN, 0L);
        b.define(WAY, 0f);
        b.define(TURNED, 0f);
        b.define(FIRST, 0f);
        b.define(LAST, 0f);
    }

    private static Passage make(ServerLevel level, Forms.Form form, String kind, Vec3 at, double way) {
        Passage p = new Passage(ElysiumFauna.PASSAGE, level);
        BlockPos block = BlockPos.containing(at);
        p.entityData.set(SEED, level.getRandom().nextInt());
        p.entityData.set(KIND, kind);
        p.entityData.set(PLACE, block);
        p.entityData.set(WITHIN, (int) ((at.x - block.getX()) * 16) | (int) ((at.y - block.getY()) * 16) << 4 | (int) ((at.z - block.getZ()) * 16) << 8);
        p.entityData.set(BEGAN, level.getGameTime());
        p.entityData.set(WAY, (float) way);
        ((AttachmentTarget) (Entity) p).setAttached(ElysiumFauna.FORM, form.id());
        return p;
    }

    /** A flock that will fly over a place at its height. line: one behind the other in a wedge, as geese do. */
    static Passage over(ServerLevel level, Forms.Form form, String kind, Vec3 middle, double near, double way, double first, double last, int count, boolean line) {
        Passage p = make(level, form, kind, middle, way);
        p.entityData.set(COUNT, count);
        p.entityData.set(LINE, line);
        p.entityData.set(FIRST, (float) first);
        p.entityData.set(LAST, (float) last);
        p.near = near;
        p.follow();
        return level.addFreshEntity(p) ? p : null;
    }

    /** One bird goes, from where it is. The caller takes the animal itself away. */
    static boolean leave(ServerLevel level, Forms.Form form, Entity bird, double way) {
        Passage p = make(level, form, Forms.type(bird), bird.position(), way);
        p.entityData.set(TURNED, bird.getYRot());
        p.setPos(bird.position());
        return level.addFreshEntity(p);
    }

    public String kind() { return entityData.get(KIND); }
    public int birds() { return Math.max(1, entityData.get(COUNT)); }
    public boolean leaving() { return entityData.get(COUNT) == 0; }
    public int seed() { return entityData.get(SEED); }
    /** Which way a bird looked before it left, in degrees. */
    public float turned() { return entityData.get(TURNED); }
    public double seconds(float partial) { return (level().getGameTime() - entityData.get(BEGAN) + partial) / 20.0; }
    private double unit(int bird, int purpose) { return Calendar.unit(seed() * 31L + purpose, bird); }

    private Vec3 place() {
        int in = entityData.get(WITHIN);
        return Vec3.atLowerCornerOf(entityData.get(PLACE)).add((in & 15) / 16.0, (in >> 4 & 15) / 16.0, (in >> 8 & 15) / 16.0);
    }

    /** Where a bird is some seconds after the beginning. */
    public Vec3 at(int bird, double s) {
        double along, across, high, way = entityData.get(WAY);
        if (leaving()) {
            s = Math.max(0, s);
            way += Math.sin(s * 0.35 + unit(0, 1) * 6) * 0.16;
            along = (8 + unit(0, 2) * 2) * (s - 1.8 * (1 - Math.exp(-s / 1.8)));
            across = Math.sin(s * 0.9) * 0.7 * Math.min(1, s / 3);
            high = (40 + unit(0, 3) * 18) * (1 - Math.exp(-s / 9)) * Mth.clamp(s / 1.2, 0.2, 1);
        } else {
            along = PACE * s - REACH;
            across = Math.sin(s * (0.13 + unit(-1, 4) * 0.1) + unit(-1, 5) * 6) * 5;
            high = Math.sin(s * 0.11 + unit(-1, 6) * 6) * 2.5 + entityData.get(along < 0 ? FIRST : LAST) * Mth.smoothstep(Mth.clamp(Math.abs(along) / 130, 0, 1));
            double own = s * (0.5 + unit(bird, 7) * 0.5) + unit(bird, 8) * 6;
            if (entityData.get(LINE)) {                                     // behind and to one side of the first, one arm longer than the other
                int longer = 1 + (int) (unit(-1, 9) * 3), k = bird - 1, pairs = k / (longer + 1);
                boolean other = k % (longer + 1) == longer;
                int arm = bird == 0 ? 0 : 1 + (other ? pairs : k - pairs);
                double side = other ? -1 : 1;
                along += -arm * 1.7 + Math.sin(own) * 0.35;
                across += side * arm * (1.0 + unit(-1, 10) * 0.5) + Math.sin(own * 0.8) * 0.3;
                high += Math.sin(own * 0.7) * 0.3;
            } else {
                double turn = unit(bird, 11) * Math.PI * 2, far = Math.sqrt(-2 * Math.log(1 - unit(bird, 12) * 0.96)) * (1.5 + Math.sqrt(birds()) * 0.75);
                along += Math.cos(turn) * far * 1.5 + Math.sin(own) * 1.8;
                across += Math.sin(turn) * far + Math.sin(own * 1.3) * 1.5;
                high += (unit(bird, 13) - 0.5) * (3 + Math.sqrt(birds()) * 0.7) + Math.sin(own * 0.9) * 0.9;
            }
        }
        double cos = Math.cos(way), sin = Math.sin(way);
        return place().add(along * cos - across * sin, high, along * sin + across * cos);
    }

    /** The height of whoever a flock was sent over. */
    private double near;

    /** Keeps the entity where its birds are, but near enough to the player, up and sideways, that the world around it still runs. */
    private void follow() {
        Vec3 from = place(), to = at(0, seconds(0)).subtract(from);
        double far = to.horizontalDistance();
        Vec3 at = from.add(far > 70 ? to.multiply(70 / far, 1, 70 / far) : to);
        setPos(at.x, leaving() ? at.y : Mth.clamp(at.y, near - 60, near + 60), at.z);
    }

    /** Whether the last of it is out of sight. */
    boolean over() { return seconds(0) > (leaving() ? LEAVES : 2 * REACH / PACE + 4); }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel)) return;
        if (over()) discard();
        else follow();
    }

    @Override public boolean hurtServer(ServerLevel level, DamageSource source, float damage) { return false; }
    @Override public boolean isPickable() { return false; }
    @Override public boolean isPushable() { return false; }
    @Override public boolean shouldRenderAtSqrDistance(double distance) { return distance < 300 * 300; }
    @Override protected void readAdditionalSaveData(ValueInput in) {}
    @Override protected void addAdditionalSaveData(ValueOutput out) {}
}
