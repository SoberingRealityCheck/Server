package dev.elysium.heat;

import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

/**
 * In a world that look.py opens: hangs the player over open lava near -Dheattest.at=x,z with and without gear, beside the
 * shore, and logs how hot they get. Pictures at three heats. Lines start with [earthtest], which look.py prints.
 */
public final class HeatTest implements ClientModInitializer {
    /** Keeps look.py's own camera from moving the player about. */
    public static final class Alone implements net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint {
        @Override public void onPreLaunch() { System.clearProperty("earthtest.look"); }
    }

    private record Step(String name, String setup, boolean far, int ticks, float from, float to) {}

    private static final String BARE = "clear @a;effect clear @a;gamemode survival @a", GOLD = "item replace entity @a armor.head with golden_helmet;item replace entity @a armor.chest with golden_chestplate";
    /** What the heat must come to after each, starting from where the last one left it. */
    private static final List<Step> STEPS = List.of(
            new Step("no gear, half way", BARE, true, 200, 0.42f, 0.55f),
            new Step("no gear, full heat", BARE, true, 260, 1, 1),
            new Step("beside the shore", BARE, false, 180, 0, 0),
            new Step("two gold pieces", BARE + ";" + GOLD, true, 200, 0.2f, 0.29f),
            new Step("full gold", GOLD + ";item replace entity @a armor.legs with golden_leggings;item replace entity @a armor.feet with golden_boots", true, 200, 0, 0),
            new Step("fire resistance", BARE + ";effect give @a fire_resistance 60 0 true", true, 100, 0, 0),
            new Step("creative", "clear @a;effect clear @a;gamemode creative @a", true, 100, 0, 0));

    private int at = -1, ticks, hurt;
    private float health;
    private BlockPos far, near;
    private volatile String picture;
    private boolean failed, done;

    @Override
    public void onInitializeClient() {
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
        ClientTickEvents.END_CLIENT_TICK.register(game -> {
            String name = picture;
            if (name == null || game.player == null) return;
            picture = null;
            if (name.isEmpty()) { game.stop(); return; }
            Screenshot.grab(game.gameDirectory, name + ".png", game.gameRenderer.mainRenderTarget(), 1, saved -> {});
        });
    }

    private void tick(MinecraftServer server) {
        if (done || server.getPlayerList().getPlayers().isEmpty()) return;
        ServerPlayer p = server.getPlayerList().getPlayers().getFirst();
        if (++ticks < 100 && at < 0) return;
        ServerLevel level = server.getLevel(Level.NETHER);
        if (at < 0) {
            find(level);
            if (far == null || near == null) { log("FAIL no place: far " + far + ", near " + near); finish(); return; }
            run(server, "execute as @a run attribute @s minecraft:gravity base set 0;gamerule minecraft:spawn_mobs false;gamerule minecraft:keep_inventory true;gamemode creative @a");
            move(server, far);
            log("looking done"); log("far " + far.toShortString() + ", near " + near.toShortString());
            at = 0; ticks = -200; // the client draws the land first
            return;
        }
        Step s = STEPS.get(at);
        if (ticks < 0) return;
        if (ticks == 1) { run(server, s.setup); move(server, s.far ? far : near); hurt = 0; health = p.getHealth(); }
        if (ticks % 20 == 0) move(server, s.far ? far : near);
        if (p.getHealth() < health && hurt++ % 4 == 0) log("     hurt by " + (p.getLastDamageSource() == null ? "?" : p.getLastDamageSource().getMsgId()) + " from " + health + " to " + p.getHealth() + " at " + p.position() + " fall " + p.fallDistance + " max " + p.getMaxHealth());
        health = p.getHealth();
        if (p.getHealth() < 8) p.setHealth(health = p.getMaxHealth());
        if (ticks < s.ticks) return;
        float heat = ElysiumHeat.heat(p);
        boolean ok = heat >= s.from && heat <= s.to && hurt > 0 == s.name.endsWith("full heat");
        failed |= !ok;
        log((ok ? "ok   " : "FAIL ") + s.name + ": heat " + heat + " after " + s.ticks / 20 + " s, hurt " + hurt + " times");
        if (at < 4) picture = s.name.replaceAll("[^a-z]+", "_");
        ticks = 0;
        if (++at == STEPS.size()) { log(failed ? "RESULT FAIL" : "RESULT PASS"); finish(); }
    }

    private void find(ServerLevel level) {
        String[] c = System.getProperty("heattest.at").split(",");
        int x0 = Integer.parseInt(c[0]), z0 = Integer.parseInt(c[1]);
        for (int cx = -5; cx <= 5; cx++) for (int cz = -5; cz <= 5; cz++) level.getChunk((x0 >> 4) + cx, (z0 >> 4) + cz);
        for (int r = 0; r < 78; r += 3) for (int dx = -r; dx <= r; dx += 3) for (int dz = -r; dz <= r; dz += 3) {
            BlockPos b = new BlockPos(x0 + dx, 44, z0 + dz);
            boolean clear = true;
            for (int y = -3; y <= 3; y++) clear &= level.getBlockState(b.above(y)).isAir();
            if (!clear) continue;
            double e = OpenLava.exposure(level, b);
            if (far == null && e >= 1 && r > 0) far = b;
            // chunks nobody stands in yet count as cool, so look for the ground itself
            BlockPos.MutableBlockPos low = b.mutable();
            while (low.getY() > 1 && level.getBlockState(low).isAir()) low.move(0, -1, 0);
            if (near == null && level.getBlockState(low).blocksMotion()) near = b;
        }
    }

    private static void move(MinecraftServer server, BlockPos to) {
        run(server, "execute in minecraft:the_nether run tp @a " + to.getX() + ".5 " + to.getY() + " " + to.getZ() + ".5 -45 12");
    }

    private static void run(MinecraftServer server, String commands) {
        for (String c : commands.split(";")) server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), c);
    }

    private void finish() { done = true; picture = ""; }

    private static void log(String line) { System.out.println("[earthtest] " + line); }
}
