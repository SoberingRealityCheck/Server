import dev.elysium.walkers.*;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.sublevel.*;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.*;
import java.util.*;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.*;

/** Places a player will take a walker sooner or later. Each walks south for twelve seconds; what it should manage is in {@code WANT}. -Dodd.only=REGEX on "situation kind". */
public final class Odd implements ModInitializer {
    record Lane(String what, String kind, int base, ConnectorEntity core, ServerSubLevel body, double[] n, List<Entity> riders) { String name() { return what + " " + kind; } }
    static final int GAP = 32;
    static final String[] KINDS = {"biped", "turret", "insect", "hopper"};
    /** Blocks it must get at least; negative: at most, as it must stop there. */
    static final Map<String, Integer> WANT = new LinkedHashMap<>();
    private static String sense(Gait g) { try { return (String) Gait.class.getMethod("sense").invoke(g); } catch (ReflectiveOperationException e) { return ""; } }
    static { Object[] all = {"plain", 25, "water2", 15, "water4", 12, "deep", -22, "lava2", 15, "snow", 20, "powder", 20, "ice", 20, "mud", 20, "web", 8, "portal", 20, "animals", 20, "lostleg", 0, "ship", 20, "ferry", 12, "unloaded", -60};
        for (int i = 0; i < all.length; i += 2) WANT.put((String) all[i], (Integer) all[i + 1]); }
    /** The moving decks: they hover, and go east and south. */
    final Map<Lane, ServerSubLevel> ferries = new HashMap<>();
    final List<Lane> lanes = new ArrayList<>(); final Set<UUID> seen = new HashSet<>(); int tick;

    @Override public void onInitialize() {
        ServerTickEvents.END_SERVER_TICK.register(s -> { try { run(s.overworld()); } catch (Throwable t) { t.printStackTrace(); System.out.println("[trial] RESULT FAIL " + t); s.halt(false); } });
    }

    static void fill(ServerLevel w, int x0, int x1, int y0, int y1, int z0, int z1, BlockState s) { for (BlockPos p : BlockPos.betweenClosed(x0, y0, z0, x1, y1, z1)) w.setBlock(p, s, 2); }

    static int land(ServerLevel w, String what, int x) {
        int a = x - 12, b = x + 12, g = -60;
        switch (what) {
            case "water2" -> fill(w, a, b, g - 2, g - 1, 14, 70, Blocks.WATER.defaultBlockState());
            case "lava2" -> fill(w, a, b, g - 2, g - 1, 14, 70, Blocks.LAVA.defaultBlockState());
            case "water4", "deep" -> {
                int deep = what.equals("deep") ? 12 : 4;
                fill(w, a, b, g, g + deep - 1, -8, 60, Zoo.b("stone"));
                fill(w, a + 1, b - 1, g, g + deep - 1, 14, 50, Blocks.WATER.defaultBlockState());
                return deep;
            }
            case "snow" -> fill(w, a, b, g, g, 14, 70, Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 6));
            case "powder" -> fill(w, a, b, g - 2, g - 1, 14, 70, Blocks.POWDER_SNOW.defaultBlockState());
            case "ice" -> fill(w, a, b, g - 1, g - 1, 14, 70, Blocks.BLUE_ICE.defaultBlockState());
            case "mud" -> fill(w, a, b, g - 1, g - 1, 14, 70, Blocks.SOUL_SAND.defaultBlockState());
            case "ferry" -> { fill(w, a + 2, b - 2, g, g + 1, -6, 50, Zoo.PLANK); return 2; }
            case "web" -> fill(w, a, b, g, g + 2, 20, 24, Blocks.COBWEB.defaultBlockState());
            case "portal" -> fill(w, a, b, g, g + 14, 24, 24, Blocks.NETHER_PORTAL.defaultBlockState());
            default -> { }
        }
        return 0;
    }

    /** Those that leave the loaded land stand apart, or the others would keep it loaded. */
    static int place(List<String[]> all, int i) { return (i + (all.get(i)[0].equals("unloaded") ? 40 : 30)) * GAP; }

    static boolean on(Entity e, ServerSubLevel body) { return Sable.HELPER.getTrackingOrVehicleSubLevel(e) == body; }

    void run(ServerLevel w) {
        tick++;
        List<String[]> all = new ArrayList<>();
        for (String what : WANT.keySet()) for (String k : KINDS) if ((what + " " + k).matches(System.getProperty("odd.only", ".*"))) all.add(new String[]{what, k});
        if (tick == 1) {
            w.getServer().tickRateManager().requestGameToSprint(700);
            for (int i = 0; i < all.size(); i++) for (int x = place(all, i) / 16 - 1; x <= place(all, i) / 16 + 1; x++) for (int c = -1; c <= (all.get(i)[0].equals("unloaded") ? 2 : 6); c++) w.setChunkForced(x, c, true);
        }
        if (tick == 20) for (int i = 0; i < all.size(); i++) {
            String what = all.get(i)[0], k = all.get(i)[1];
            int base = land(w, what, place(all, i));
            String said = Trial.use(w, Zoo.build(w, new BlockPos(place(all, i), -60 + base, 4), k, k.hashCode()));
            if (!said.contains("standing")) System.out.println("[trial] FAIL " + k + " " + said);
            for (ServerSubLevel s : SubLevelContainer.getContainer(w).getAllSubLevels()) if (seen.add(s.getUniqueId()) && w.getBlockEntity(s.getPlot().getCenterBlock()) instanceof ConnectorEntity e) lanes.add(new Lane(what, k, base, e, s, new double[7], new ArrayList<>()));
            if (what.equals("ship")) {
                Set<BlockPos> deck = new HashSet<>();
                for (BlockPos p : BlockPos.betweenClosed(place(all, i) - 9, -60, 16, place(all, i) + 9, -59, 46)) { w.setBlock(p, p.getY() == -60 ? Zoo.IRON : Zoo.PLANK, 2); deck.add(p.immutable()); }
                BlockPos middle = new BlockPos(place(all, i), -60, 31);
                seen.add(SubLevelAssemblyHelper.assembleBlocks(w, middle, deck, new BoundingBox3i(place(all, i) - 9, -60, 16, place(all, i) + 9, -59, 46)).getUniqueId());
            }
        }
        if (tick == 40) for (Lane l : lanes) if (l.what.equals("ferry")) {
            int x = (int) java.lang.Math.round(l.body.logicalPose().position().x() / GAP) * GAP;
            Set<BlockPos> deck = new HashSet<>();
            for (BlockPos p : BlockPos.betweenClosed(x - 10, -60, -6, x + 10, -59, 50)) deck.add(p.immutable());
            ferries.put(l, SubLevelAssemblyHelper.assembleBlocks(w, new BlockPos(x, -60, 20), deck, new BoundingBox3i(x - 10, -60, -6, x + 10, -59, 50)));
        }
        ferries.forEach((l, d) -> {
            var h = dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle.of(d); Vector3d v = h.getLinearVelocity(new Vector3d()), spin = h.getAngularVelocity(new Vector3d()), up = d.logicalPose().orientation().transform(new Vector3d(0, 1, 0));
            double high = -58.5 - d.logicalPose().position().y();
            h.addLinearAndAngularVelocity(new Vector3d(-v.x, high * 3 + 0.5 - v.y, (tick < 70 ? 0 : 3) - v.z), new Vector3d(up.z * -2, 0, up.x * 2).sub(spin));
        });
        if (tick < 60) return;
        for (Lane l : lanes) {
            var at = l.body.logicalPose().position();
            ServerSubLevel ferry = ferries.get(l); double along = ferry == null ? at.z() : at.z() - ferry.logicalPose().position().z();
            if (ferry != null && tick == 180) { l.n[4] = along - l.n[0]; l.n[0] = along; }
            if (tick == 60) {
                l.n[0] = along; l.n[5] = at.x();
                if (l.what.equals("animals")) for (EntityType<?> t : l.kind.equals("insect") ? List.of(EntityTypes.HORSE) : List.of(EntityTypes.COW, EntityTypes.HORSE, EntityTypes.SHEEP)) {
                    Entity e = t.create(w, EntitySpawnReason.COMMAND);
                    e.snapTo(at.x() - (l.kind.equals("insect") ? 0 : 1) + l.riders.size(), at.y() + 3, at.z());
                    ((Mob) e).removeAllGoals(g -> true); w.addFreshEntity(e); l.riders.add(e);
                }
            }
            if (l.body.isRemoved()) { l.n[3] = 1; continue; }
            if (l.core.gait() != null && tick > (ferry == null ? 90 : 180)) l.core.gait().steer(new Gait.Drive(1, 0, false, false, new PilotPayload(l.what.equals("unloaded") ? 5 : 3, false, false, false, 0, 0, 0, new Vector3f(), 0)));
            if (tick == 150 && l.what.equals("lostleg")) {
                ServerSubLevel shin = null; double near = 99; BlockPos foot = null;
                for (ServerSubLevel s : SubLevelContainer.getContainer(w).getAllSubLevels()) { BlockPos c = s.getPlot().getCenterBlock(); double d = s.logicalPose().position().distance(at);
                    if (d < near) for (BlockPos b : BlockPos.betweenClosed(c.offset(-4, -7, -4), c.offset(4, 2, 4))) if (w.getBlockState(b).getBlock() instanceof FootBlock) { near = d; shin = s; foot = c; } }
                if (shin != null) for (BlockPos b : BlockPos.betweenClosed(foot.offset(-4, -7, -4), foot.offset(4, 2, 4))) w.setBlock(b, Blocks.AIR.defaultBlockState(), 3);
                l.n[0] = at.z();
            }
            l.n[1] = java.lang.Math.max(l.n[1], java.lang.Math.toDegrees(java.lang.Math.acos(java.lang.Math.clamp(l.body.logicalPose().orientation().transform(new Vector3d(0, 1, 0)).y, -1, 1))));
            if (tick == 330) l.n[2] = along - l.n[0];
            if (tick % 20 == 0 && Boolean.getBoolean("talk") && l.core.gait() != null) System.out.printf("[trial] %d %s x=%.1f y=%.1f z=%.1f up %s tilt so far %.0f%s%n", tick, l.name(), at.x() - l.n[5], at.y() + 60, at.z(), l.body.logicalPose().orientation().transform(new Vector3d(0, 1, 0)).toString(new java.text.DecimalFormat("0.00")), l.n[1], l.core.gait().say(at) + sense(l.core.gait()));
        }
        // Whoever walked off the loaded land is stored with it; when that loads again they must be there, whole and on their feet.
        if (tick == 330) for (Lane l : lanes) if (l.what.equals("unloaded")) for (int x = (int) l.n[5] / 16 - 1; x <= (int) l.n[5] / 16 + 1; x++) for (int c = -1; c <= 8; c++) w.setChunkForced(x, c, true);
        if (tick < 430) return;
        for (Lane l : lanes) if (l.what.equals("unloaded")) {
            SubLevel back = SubLevelContainer.getContainer(w).getSubLevel(l.body.getUniqueId());
            boolean stood = back instanceof ServerSubLevel b && !b.isRemoved() && w.getBlockEntity(b.getPlot().getCenterBlock()) instanceof ConnectorEntity e && e.gait() != null && (e.gait().planted() > 0 || l.kind.equals("hopper")) && b.logicalPose().orientation().transform(new Vector3d(0, 1, 0)).y > 0.85;
            System.out.printf("[trial] %s was %s, and is back %s%n", l.name(), l.n[3] == 1 ? "stored" : "never stored", stood ? "on its feet" : "broken: " + back + (back instanceof ServerSubLevel b && w.getBlockEntity(b.getPlot().getCenterBlock()) instanceof ConnectorEntity e && e.gait() != null ? " up " + b.logicalPose().orientation().transform(new Vector3d(0, 1, 0)).y + " at " + b.logicalPose().position() + e.gait().say(b.logicalPose().position()) : ""));
            l.n[2] = l.n[3] == 1 && stood ? 0 : 99; l.n[3] = 0; l.n[1] = 0;
        }
        boolean good = true;
        for (Lane l : lanes) {
            int want = WANT.get(l.what); long left = l.riders.stream().filter(e -> !e.isRemoved() && on(e, l.body)).count();
            double low = l.what.equals("unloaded") ? 9 : l.body.logicalPose().position().y() + 60 - l.base;
            // At deep water it may stop or go along the dry rim, as long as it stays out.
            boolean ok = (want < 0 ? (l.what.equals("deep") ? low > 3 : l.n[2] < -want && low > 1) : l.n[2] >= want * (l.kind.equals("hopper") ? 0.5 : 1)) && l.n[3] == 0 && java.lang.Math.abs(l.n[4]) < (l.kind.equals("hopper") ? 5 : 2) && (l.n[1] < (l.name().equals("lostleg hopper") ? 180 : l.kind.equals("hopper") ? 50 : 35)) && (l.riders.isEmpty() || left == l.riders.size());
            good &= ok;
            System.out.printf("[trial] %s %-16s went %.1f of %d, most tilt %.0f, ends %.1f high, %d of %d still aboard%s%n", ok ? "ok  " : "FAIL", l.name(), l.n[2], want, l.n[1], low, left, l.riders.size(), l.riders.stream().filter(e -> e.isRemoved() || !on(e, l.body)).map(e -> String.format(" (%s is at %.1f %.1f %.1f from the hull)", e.getType().toShortString(), e.getX() - l.body.logicalPose().position().x(), e.getY() - l.body.logicalPose().position().y(), e.getZ() - l.body.logicalPose().position().z())).collect(java.util.stream.Collectors.joining()) + (l.what.equals("ferry") ? String.format(", slid %.1f", l.n[4]) : ""));
        }
        System.out.println("[trial] RESULT " + (good ? "PASS" : "FAIL")); w.getServer().halt(false);
    }
}
