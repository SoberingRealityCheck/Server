import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.function.BooleanSupplier;

/** A real client on a dedicated server goes through thorny plants on foot and on several mounts (server.py). */
public final class ThornsTest implements ModInitializer {
    private static final String TELL = "thorns! ";
    private final Deque<BooleanSupplier> steps = new ArrayDeque<>();
    private MinecraftServer server;
    private ServerPlayer p;
    private int ticks, waited;
    private double x, y, z;
    private float mine, its;

    static void log(String s) { System.out.println("[thorns] " + s); }
    private void run(String c) { server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput().withPosition(new net.minecraft.world.phys.Vec3(x, y, z)), c); }
    private void tell(String s) { p.sendSystemMessage(Component.literal(TELL + s)); }
    private void then(Runnable r) { steps.add(() -> { r.run(); return true; }); }
    private void pause(int n) { steps.add(() -> ++waited > n); }
    private LivingEntity mount() { return p.getVehicle() instanceof LivingEntity v ? v : null; }

    @Override public void onInitialize() {
        if (FabricLoader.getInstance().getEnvironmentType() != net.fabricmc.api.EnvType.SERVER) return;
        ServerTickEvents.END_SERVER_TICK.register(s -> {
            server = s;
            if (p == null) {
                if (s.getPlayerList().getPlayers().isEmpty()) return;
                p = s.getPlayerList().getPlayers().getFirst();
                plan();
            }
            if (++ticks < 300) return;                            // the client settles
            while (!steps.isEmpty() && steps.peek().getAsBoolean()) { steps.poll(); waited = 0; }
        });
    }

    private void plan() {
        then(() -> {
            x = p.getBlockX() + 0.5; y = p.getBlockY() + 40; z = p.getBlockZ() + 0.5;
            run("gamerule natural_health_regeneration false"); run("difficulty normal"); run("time set 24000");
            run("fill ~-6 ~-2 ~-4 ~6 ~-2 ~70 dirt"); run("fill ~-6 ~-1 ~-4 ~6 ~-1 ~70 grass_block");
            run("gamemode survival @a");
            run("tp @a ~ ~ ~ 0 10");
        });
        pause(60);
        for (String plant : System.getProperty("thorns.plants", "wilderwild:prickly_pear,minecraft:sweet_berry_bush").split(",")) {
            then(() -> { log("-- " + plant); run("fill ~-5 ~ ~4 ~5 ~ ~40 air"); run("fill ~-5 ~ ~4 ~5 ~ ~40 " + plant + (plant.equals("air") ? "" : "[age=3]")); run("kill @e[type=item]"); });
            pause(20);
            pass("on foot", null, "");
            pass("horse", "horse", "");
            pass("horse in iron", "horse", ",body:{id:\"iron_horse_armor\"}");
            pass("elk", "elysium_mounts:elk", "");
            pass("donkey", "donkey", "");
            pass("camel with a villager behind", "camel", "");
            if (!plant.equals("air")) walk("minecraft:cow");
        }
        then(() -> { log("RESULT PASS"); tell("quit"); });
        pause(40);
        then(() -> server.halt(false));
    }

    private void pass(String name, String kind, String more) {
        then(() -> {
            run("tp @a ~ ~ ~ 0 10");
            if (kind != null) run("summon " + kind + " ~ ~ ~ {Tags:[\"m\"],Bull:1b,Rotation:[0f,0f],Tame:1b,equipment:{saddle:{id:\"saddle\"}" + more + "},attributes:[{id:\"movement_speed\",base:0.2},{id:\"max_health\",base:24}],Health:24f}");
            if (name.contains("villager")) run("summon villager ~ ~ ~ {Tags:[\"b\"]}");
        });
        pause(20);
        then(() -> { if (kind != null) run("ride @p mount @e[tag=m,limit=1]"); if (name.contains("villager")) run("ride @e[tag=b,limit=1] mount @e[tag=m,limit=1]"); });
        pause(20);
        then(() -> {
            p.setHealth(p.getMaxHealth()); mine = p.getHealth();
            if (mount() != null) { mount().setHealth(mount().getMaxHealth()); its = mount().getHealth(); }
            tell("go " + name);
        });
        int[] took = {0};
        steps.add(() -> ++took[0] > 400 || p.getZ() > z + 44);
        then(() -> {
            tell("stop");
            StringBuilder s = new StringBuilder(String.format("%s: %.1f blocks in %d server ticks; rider lost %.2f", name, p.getZ() - z, took[0], mine - p.getHealth()));
            if (mount() != null) {
                s.append(String.format(", mount %.2f", its - mount().getHealth()));
                for (Entity e : mount().getPassengers()) if (e != p && e instanceof LivingEntity l) s.append(String.format(", %s %.2f", e.getType().toShortString(), l.getMaxHealth() - l.getHealth()));
            } else if (kind != null) s.append(" NOT MOUNTED");
            log(s.toString());
            p.stopRiding();
            p.setDeltaMovement(0, 0, 0);
            run("kill @e[tag=m]"); run("kill @e[tag=b]");
        });
        pause(20);
        then(() -> run("kill @e[type=item]"));
    }

    /** Four animals that are made to walk through by themselves: how far each got in 200 ticks (they turn back in a panic when hurt), and at what cost. */
    private void walk(String kind) {
        then(() -> { for (int i = -3; i <= 3; i += 2) run("summon " + kind + " ~" + i + " ~ ~2 {Tags:[\"w\"]}"); });
        pause(5);
        List<Mob> herd = new ArrayList<>();
        int[] t = {0};
        double[] far = new double[4];
        steps.add(() -> {
            if (t[0] == 0) for (Entity e : p.level().getEntities(p, p.getBoundingBox().inflate(90), e -> e.entityTags().contains("w"))) herd.add((Mob) e);
            for (int i = 0; i < herd.size(); i++) {
                Mob m = herd.get(i);
                m.getMoveControl().setWantedPosition(m.getX(), m.getY(), m.getZ() + 5, 1.2);
                far[i] = Math.max(far[i], m.getZ() - z - 4);
            }
            if (++t[0] < 200) return false;
            StringBuilder s = new StringBuilder(kind + " by itself, blocks into the plants and harm:");
            for (int i = 0; i < herd.size(); i++) { s.append(String.format(" %.1f (%.1f)", far[i], herd.get(i).getMaxHealth() - herd.get(i).getHealth())); herd.get(i).discard(); }
            log(s.toString());
            return true;
        });
    }

    /** The player's side: holds the key, and notes how far it goes each tick. */
    public static final class Client implements ClientModInitializer {
        private final List<Double> steps = new ArrayList<>();
        private String name;
        private double last = Double.NaN;
        private int heard;

        @Override public void onInitializeClient() {
            net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents.CLIENT_STARTED.register(mc -> log("client up"));
            ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlay) -> {
                String s = message.getString();
                if (!s.startsWith(TELL)) return true;
                var mc = net.minecraft.client.Minecraft.getInstance();
                s = s.substring(TELL.length());
                if (s.equals("quit")) mc.stop();
                else if (s.startsWith("go ")) { name = s.substring(3); steps.clear(); last = Double.NaN; mc.player.setYRot(0); mc.player.setXRot(10); mc.options.keyUp.setDown(true); }
                else { mc.options.keyUp.setDown(false); tellAll(); name = null; }
                return false;
            });
            ClientTickEvents.END_CLIENT_TICK.register(mc -> {
                if (name == null || mc.player == null) return;
                Entity e = mc.player.getRootVehicle();
                if (!Double.isNaN(last)) steps.add(e.getZ() - last);
                last = e.getZ();
            });
        }

        /** Mean speed once it is in its stride, and the ticks in which it lost over half its pace at once. */
        private void tellAll() {
            int from = Math.min(20, steps.size() / 2), jolts = 0;
            double sum = 0;
            for (int i = from; i < steps.size(); i++) { sum += steps.get(i); if (steps.get(i - 1) > 0.05 && steps.get(i) < steps.get(i - 1) * 0.5) jolts++; }
            log(String.format("   %s: %.1f blocks a second, %d jolts in %d ticks", name, sum * 20 / Math.max(1, steps.size() - from), jolts, steps.size() - from));
        }
    }
}
