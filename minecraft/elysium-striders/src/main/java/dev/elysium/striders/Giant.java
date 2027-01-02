package dev.elysium.striders;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityAttachment;
import net.minecraft.world.entity.EntityAttachments;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** The measures of a strider, in blocks for one of middling build, and how it finds headroom. The mixin gives every strider this. */
public interface Giant {
    /** Less than two blocks wide at any build, so it fits wherever two blocks are open. */
    float WIDTH = 1.8f;
    /** To the top of the saddle, standing and folded right down. */
    float STAND = 6.5f, LOW = 2.6f;
    /** Its steps clear this: a bank 3 blocks above the lava it wades in. */
    float STEP = 3.6f;
    float BUILD_MIN = 0.92f, BUILD_MAX = 1.08f, CALF = 0.42f;
    /** How much room a rider needs over the saddle. */
    float RIDER = 1.3f;

    /** How high it stands now, before its build is counted. */
    float elysium$height(float partial);

    /** What the client keeps about its legs. */
    Object elysium$gait();

    void elysium$gait(Object gait);

    /** Molten as the lava made it, calmed, or calmed by the charm that it now wears. */
    int MOLTEN = 0, CALM = 1, CHARMED = 2;

    int elysium$state();

    /** What hangs from its horns. */
    Finery elysium$finery();

    /** How far it has cooled: 0 molten, 1 done. */
    float elysium$cooled(float partial);

    /** How far its rider has climbed: 0 at the foot of the chains, 1 in the saddle. */
    float elysium$climbed(float partial);

    /** Everything that differs between animals comes from this. */
    static int seed(Entity e) { return Long.hashCode(Mth.murmurHash3Mixer((int) (e.getUUID().getLeastSignificantBits() >>> 7))); }

    static float build(Entity e, boolean calf) {
        float b = BUILD_MIN + (BUILD_MAX - BUILD_MIN) * ((seed(e) & 0xFF) / 255f);
        return calf ? b * CALF : b;
    }

    static EntityDimensions size(float build, float height) {
        return EntityDimensions.scalable(WIDTH * build, height * build).withEyeHeight((height - 1.5f) * build)
                .withAttachments(EntityAttachments.builder().attach(EntityAttachment.PASSENGER, 0, (height + 0.08f) * build, -0.2f * build));
    }

    /**
     * How high it can stand where it is and over the next few blocks along way: the lowest ceiling there. What it can step up
     * on counts as floor. Ground it couldn't pass even folded is a wall, not a ceiling, and nothing to duck for.
     */
    static float room(Entity e, float width, float low, float most, Vec3 way, int ahead) {
        float room = most;
        for (int i = 0; i <= ahead; i++) {
            float here = column(e.level(), e.getX() + way.x * i, e.getY(), e.getZ() + way.z * i, width / 2, most);
            if (here < low) {
                if (i == 0) return low;
                break;
            }
            room = Math.min(room, here);
        }
        return room;
    }

    private static float column(Level level, double x, double y, double z, float half, float most) {
        half -= 0.02f;      // a wall it leans on is beside it, not over it
        int x0 = Mth.floor(x - half), x1 = Mth.floor(x + half), z0 = Mth.floor(z - half), z1 = Mth.floor(z + half);
        double floor = y;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int by = Mth.floor(y + 0.01); by < floor + most; by++) {
            boolean solid = false;
            for (int bx = x0; bx <= x1 && !solid; bx++) for (int bz = z0; bz <= z1 && !solid; bz++) {
                BlockState s = level.getBlockState(p.set(bx, by, bz));
                solid = !s.isAir() && !s.getCollisionShape(level, p).isEmpty();
            }
            if (!solid) continue;
            if (by + 1 <= y + STEP && by <= floor + 0.01) floor = by + 1;
            else return (float) (by - floor);
        }
        return most;
    }
}
