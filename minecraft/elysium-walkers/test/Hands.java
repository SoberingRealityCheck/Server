import dev.elysium.walkers.*;
import dev.ryanhcode.sable.api.sublevel.*;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import java.util.*;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.*;
import org.joml.*;

/** With SAVE=1 the server also stops while the walker is parked with its arm posed, and both must still be so afterwards. Limbs moved by hand and posed, and parking, on a four-legged walker with an arm at its front. */
public final class Hands implements ModInitializer {
    int tick; boolean good = true; ServerSubLevel body; ConnectorEntity core; UUID arm; double z;

    @Override public void onInitialize() {
        ServerTickEvents.END_SERVER_TICK.register(s -> { try { run(s.overworld()); } catch (Throwable t) { t.printStackTrace(); System.out.println("[trial] RESULT FAIL " + t); s.halt(false); } });
    }
    void check(String what, boolean ok, String detail) { good &= ok; System.out.println("[trial] " + (ok ? "ok   " : "FAIL ") + what + " (" + detail + ")"); }
    void order(double ahead, boolean up, boolean down, int limb, Vector3f aim) { core.gait().steer(new Gait.Drive(ahead, 0, false, false, new PilotPayload(3, false, up, down, 0, 0, limb, aim, 0))); }
    /** Which way the arm points. */
    Vector3d points(ServerLevel w) { return ((ServerSubLevel) SubLevelContainer.getContainer(w).getSubLevel(arm)).logicalPose().orientation().transform(new Vector3d(0, -1, 0)); }
    double tilt() { return java.lang.Math.toDegrees(java.lang.Math.acos(java.lang.Math.min(1, body.logicalPose().orientation().transform(new Vector3d(0, 1, 0)).y))); }

    static final int SAVE = Integer.getInteger("trial.save", 0);
    static final java.nio.file.Path KEPT = java.nio.file.Path.of("kept.txt");
    ConnectorEntity biped; ServerSubLevel two;
    static double lean(ServerSubLevel b) { return java.lang.Math.toDegrees(java.lang.Math.acos(java.lang.Math.min(1, b.logicalPose().orientation().transform(new Vector3d(0, 1, 0)).y))); }

    void again(ServerLevel w) throws java.io.IOException {
        if (tick < 80) return;
        String[] k = java.nio.file.Files.readString(KEPT).split(" ");
        arm = UUID.fromString(k[0]);
        body = (ServerSubLevel) SubLevelContainer.getContainer(w).getSubLevel(UUID.fromString(k[1]));
        core = (ConnectorEntity) w.getBlockEntity(body.getPlot().getCenterBlock());
        double same = points(w).dot(new Vector3d(Double.parseDouble(k[2]), Double.parseDouble(k[3]), Double.parseDouble(k[4])));
        check("parked after the restart", core.gait().parked() && tilt() < 8, "tilt " + tilt());
        check("the arm keeps its pose after the restart", same > 0.95, same + "");
        System.out.println("[trial] RESULT " + (good ? "PASS" : "FAIL")); w.getServer().halt(false);
    }

    void run(ServerLevel w) throws java.io.IOException {
        tick++;
        if (SAVE == 2) { again(w); return; }
        Vector3f up = new Vector3f(0.3F, 0.3F, 1).normalize();
        if (tick == 1) { w.getServer().tickRateManager().requestGameToSprint(700); for (int x = -1; x <= 1; x++) for (int c = -1; c <= 5; c++) w.setChunkForced(x, c, true); }
        if (tick == 20) {
            BlockPos at = new BlockPos(0, -60, 2), at1 = Trial.build(w, at, 4), hand = at.offset(0, 5, 4);
            w.setBlock(hand, ElysiumWalkers.JOINT.defaultBlockState(), 3);
            for (int i = 1; i <= 3; i++) w.setBlock(hand.below(i), Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState(), 3);
            Trial.use(w, at1);
            for (ServerSubLevel s : SubLevelContainer.getContainer(w).getAllSubLevels()) {
                BlockPos c = s.getPlot().getCenterBlock();
                if (w.getBlockEntity(c) instanceof ConnectorEntity e) { body = s; core = e; }
                else if (w.getBlockState(c.below(3)).is(Blocks.STRIPPED_SPRUCE_LOG)) arm = s.getUniqueId();
            }
        }
        if (tick == 25) {
            BlockPos at = Trial.build(w, new BlockPos(0, -60, 40), 2);
            Trial.use(w, at);
            for (ServerSubLevel s : SubLevelContainer.getContainer(w).getAllSubLevels()) if (s != body && w.getBlockEntity(s.getPlot().getCenterBlock()) instanceof ConnectorEntity e) { two = s; biped = e; }
        }
        if (tick < 60) return;
        if (tick >= 100 && tick < 160) biped.gait().steer(new Gait.Drive(0, 0, false, false, new PilotPayload(3, false, false, false, 0, 0, 1, new Vector3f(0, -0.3F, 1).normalize(), 0)));
        if (tick == 160) check("on two legs one leg lifts by hand", biped.gait().planted() == 1 && lean(two) < 25, biped.gait().planted() + " feet down, tilt " + lean(two));
        if (tick == 300) check("and it stands on both again, quietly", biped.gait().planted() == 2 && lean(two) < 12, biped.gait().planted() + " feet down, tilt " + lean(two));
        if (tick == 60) check("the arm hangs", points(w).y < -0.8, points(w) + ", tilt " + tilt());
        if (tick >= 60 && tick < 110) order(0, false, false, 1, up);
        if (tick == 110) {
            check("the arm goes where the pilot looks", points(w).dot(new Vector3d(up)) > 0.93, points(w).dot(new Vector3d(up)) + ", tilt " + tilt());
            BlockPos on = ((ServerSubLevel) SubLevelContainer.getContainer(w).getSubLevel(arm)).getPlot().getCenterBlock().below();
            check("the positioner fixes it", core.position(on, 0.26).equals("arm_holds"), "");
        }
        if (tick == 160) {
            check("and it stays", points(w).dot(new Vector3d(up)) > 0.9, points(w).dot(new Vector3d(up)) + "");
            BlockPos joint = ((ServerSubLevel) SubLevelContainer.getContainer(w).getSubLevel(arm)).getPlot().getCenterBlock();
            Vector3d was = points(w); String said = core.position(joint, 0.52);
            z = was.dot(points(w)); check("a joint bends a step", said.equals("bent"), said);
            this.was = was;
        }
        if (tick == 190) { double turned = java.lang.Math.toDegrees(java.lang.Math.acos(java.lang.Math.min(1, was.dot(points(w))))); check("by about that much", turned > 18 && turned < 42, turned + " degrees"); }
        if (tick >= 200 && tick < 250) order(0, false, false, 2, up);
        if (tick == 250) check("a leg lifts by hand", core.gait().planted() == 3 && tilt() < 25, core.gait().planted() + " feet down, tilt " + tilt());
        if (tick > 255 && tick < 300 && core.gait().planted() == 4) down = true; // it may still shift a foot or two
        if (tick == 299) check("and steps back down", down && tilt() < 12, down + ", tilt " + tilt());
        if (tick >= 300 && tick < 380) order(0, false, true, 0, new Vector3f());
        if (tick == 380) { check("parks", core.gait().parked() && body.logicalPose().position().y + 60 < 4.8, body.logicalPose().position().y + 60 + " high"); z = body.logicalPose().position().z;
            if (SAVE == 1) { Vector3d p = points(w); java.nio.file.Files.writeString(KEPT, arm + " " + body.getUniqueId() + " " + p.x + " " + p.y + " " + p.z); System.out.println("[trial] RESULT " + (good ? "PASS" : "FAIL")); w.getServer().halt(false); return; }
        }
        if (tick >= 380 && tick < 430) order(1, false, false, 0, new Vector3f());
        if (tick > 380 && tick < 432 && tick % 10 == 0 && Boolean.getBoolean("talk")) System.out.println("[trial] parked tilt " + tilt() + core.gait().say(body.logicalPose().position()));
        if (tick == 430) check("stays parked when told to walk", java.lang.Math.abs(body.logicalPose().position().z - z) < 0.3 && tilt() < 8, body.logicalPose().position().z - z + ", tilt " + tilt());
        if (tick >= 430 && tick < 540) order(tick < 480 ? 0 : 1, tick < 480, false, 0, new Vector3f());
        if (tick == 540) { check("walks again once raised", body.logicalPose().position().z - z > 4, body.logicalPose().position().z - z + ""); System.out.println("[trial] RESULT " + (good ? "PASS" : "FAIL")); w.getServer().halt(false); }
    }
    Vector3d was;
    boolean down;
}
