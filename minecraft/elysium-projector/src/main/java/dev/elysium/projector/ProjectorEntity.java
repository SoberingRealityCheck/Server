package dev.elysium.projector;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Holds nothing. On the client it keeps the picture ({@link Picture}) and where each dot of it lands ({@link Screen}). */
public final class ProjectorEntity extends BlockEntity {
    /** Players further off than this see nothing, and nothing is worked out. */
    public static final int SIGHT = 72;

    private Screen screen;
    private Picture picture;
    private int age;
    /** What the renderer has worked out from the screen: its own business. */
    public Object drawn;
    private float power;
    /** What is drawn: per dot, its number in the screen; and how bright; and how strong the plain light behind it is. Swapped whole, never changed after. */
    public record Frame(Screen screen, int[] dots, float[] light, float power) {}
    public volatile Frame frame;

    public ProjectorEntity(BlockPos pos, BlockState state) { super(ElysiumProjector.TYPE, pos, state); }

    void clientTick() {
        Vec3 middle = Vec3.atCenterOf(worldPosition);
        Player near = level.getNearestPlayer(middle.x, middle.y, middle.z, SIGHT, null);
        if (near == null) {
            frame = null;
            screen = null;                                          // the room may have changed by the time one comes back
            return;
        }
        Direction way = getBlockState().getValue(ProjectorBlock.FACING);
        if (screen == null || screen.way != way) {
            screen = new Screen(worldPosition, way);
            power = 0;
            if (picture == null) picture = new Picture(worldPosition.asLong() * 0x9E3779B97F4A7C15L);
        }
        screen.feel(level);
        if (++age % 2 != 0) return;
        // It turns toward whoever is in front of it.
        double[] at = near.isSpectator() ? null : screen.spot(near.getEyePosition());
        boolean seen = at != null && near.distanceToSqr(middle) < 40 * 40;
        picture.step(seen ? at[0] : Double.NaN, seen ? at[1] : Double.NaN);
        List<LivingEntity> inTheWay = level.getEntitiesOfClass(LivingEntity.class, new AABB(worldPosition).inflate(14), e -> !e.isSpectator() && !e.isInvisible());
        // The lamp behind the picture warms up slowly, and sags when the picture drops out.
        power += ((screen.passes == 0 ? 0 : picture.off ? 0.35f : 1) - power) * (picture.off ? 0.6f : 0.15f);
        frame = screen.catches(picture, power, inTheWay.stream().map(Entity::getBoundingBox).toList());
    }
}
