import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** For Stage's `call Ship ...`: holds every ship level at a speed, as balloons and propellers would, and tells where horse and rider are on it. */
public final class Ship {
    private static Vector3d want;
    private static final Vector3d now = new Vector3d();

    public static Object run(ServerPlayer p, String what) {
        switch (what.trim()) {
            case "rise": return hold(0, 3);
            case "hover": return hold(0, 0);
            case "fly": return hold(5, 0);
        }
        var mc = Minecraft.getInstance();
        var there = SubLevelContainer.getContainer(p.level()).getAllSubLevels().iterator().next().logicalPose().position();
        var here = SubLevelContainer.getContainer(mc.level).getAllSubLevels().iterator().next().logicalPose().position();
        Entity mount = mc.player.getVehicle() != null ? mc.player.getVehicle() : mc.player;
        return String.format("%s on the ship: client %s server %s | ship at y %.1f | riding %b hearts %.0f", mount.getType().toShortString(), at(mount, here), at(p.level().getEntity(mount.getId()), there), there.y(), mc.player.isPassenger(), p.getHealth());
    }

    private static String at(Entity e, Vector3dc o) { return e == null ? "none" : String.format("(%.2f %.2f %.2f)", e.getX() - o.x(), e.getY() - o.y(), e.getZ() - o.z()); }

    private static String hold(double along, double up) {
        if (want == null) net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(server -> {
            now.add(new Vector3d(want).sub(now).min(new Vector3d(.06)).max(new Vector3d(-.06)));
            for (var level : server.getAllLevels()) {
                var ships = SubLevelContainer.getContainer(level);
                if (ships != null) for (var s : ships.getAllSubLevels()) {
                    var body = RigidBodyHandle.of((ServerSubLevel) s);
                    if (body != null && body.isValid()) body.addLinearAndAngularVelocity(new Vector3d(now).sub(body.getLinearVelocity(new Vector3d())), body.getAngularVelocity(new Vector3d()).negate());
                }
            }
        });
        want = new Vector3d(along, up, 0);
        return "going " + along + " along, " + up + " up";
    }
}
