import dev.elysium.robots.*;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.loot.LootTable;

import java.util.*;

/** Pens on a dedicated server with no player: each machine against villagers that can't move, and against blows from set sides. */
public class Trial implements ModInitializer {
    private final Map<String, Mob> mobs = new LinkedHashMap<>();
    private final Map<String, Set<Integer>> acts = new TreeMap<>();
    private int t;
    private boolean passed = true;

    @Override
    public void onInitialize() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            ServerLevel level = server.overworld();
            t++;
            if (t == 5) {
                server.setDifficulty(Difficulty.NORMAL, true);
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "forceload add -16 -16 80 220");
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "gamerule spawn_mobs false");
            }
            if (t == 60) build(level);
            if (t < 60) return;
            mobs.forEach((name, m) -> {
                if (m instanceof Machine k) acts.computeIfAbsent(name, n -> new TreeSet<>()).add(k.act());
            });
            if (t == 62) blows(level);
            if (t == 63) server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "tick sprint 640");
            if (t == 700) report(server, level);
        });
    }

    private void floor(ServerLevel level, int z, int length) {
        for (int x = -8; x <= length; x++) for (int dz = -8; dz <= 8; dz++) {
            level.setBlock(new BlockPos(x, 99, z + dz), Blocks.STONE.defaultBlockState(), 2);
        }
    }

    private void wall(ServerLevel level, int x, int z) {
        for (int dz = -8; dz <= 8; dz++) for (int y = 100; y < 106; y++) level.setBlock(new BlockPos(x, y, z + dz), Blocks.STONE.defaultBlockState(), 2);
    }

    private Mob put(ServerLevel level, String name, EntityType<? extends Mob> type, double x, double y, double z, float yaw) {
        Mob m = type.create(level, EntitySpawnReason.COMMAND);
        m.snapTo(x, y, z, yaw, 0);
        m.setPersistenceRequired();
        if (type == EntityTypes.VILLAGER) {
            m.setNoAi(true);
            m.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
            m.setHealth(1000);
        }
        level.addFreshEntity(m);
        mobs.put(name, m);
        return m;
    }

    private void build(ServerLevel level) {
        for (int z : new int[] {15, 45, 75, 105}) for (int x = -8; x <= 70; x++) for (int y = 95; y < 115; y++) {       // or a sentinel shoots into the next pen
            level.setBlock(new BlockPos(x, y, z), Blocks.STONE.defaultBlockState(), 2);
        }
        floor(level, 0, 40);                                        // a walker with somebody 20 off, and steps between
        for (int dz = -8; dz <= 8; dz++) level.setBlock(new BlockPos(8, 100, dz), Blocks.STONE.defaultBlockState(), 2);
        put(level, "walker", ElysiumRobots.WALKER, 0.5, 100, 0.5, -90);
        put(level, "its target", EntityTypes.VILLAGER, 28.5, 100, 0.5, 0);
        floor(level, 30, 60);                                       // a sentinel at long range
        put(level, "sentinel", ElysiumRobots.SENTINEL, 0.5, 100, 30.5, -90);
        put(level, "far target", EntityTypes.VILLAGER, 50.5, 100, 30.5, 0);
        floor(level, 60, 40);                                       // one behind a wall
        put(level, "blind sentinel", ElysiumRobots.SENTINEL, 0.5, 100, 60.5, -90);
        put(level, "hidden target", EntityTypes.VILLAGER, 20.5, 100, 60.5, 0);
        wall(level, 12, 60);
        floor(level, 90, 20);                                       // a hurt walker with mites to mend it, and one without
        put(level, "mended", ElysiumRobots.WALKER, 0.5, 100, 90.5, 0).setHealth(30);
        for (int i = 0; i < 4; i++) put(level, "mite " + i, ElysiumRobots.MITE, 8.5 + i, 100, 92.5, 0);
        floor(level, 120, 20);
        put(level, "unmended", ElysiumRobots.WALKER, 0.5, 100, 120.5, 0).setHealth(30);
        floor(level, 150, 20);                                      // somebody on its back
        put(level, "ridden", ElysiumRobots.WALKER, 0.5, 100, 150.5, 0);
        put(level, "rider", EntityTypes.VILLAGER, 0.5, 103.3, 150.5, 0).setNoAi(false);
        floor(level, 180, 20);                                      // for the blows
        put(level, "struck", ElysiumRobots.WALKER, 0.5, 100, 180.5, 0).setNoAi(true);
        put(level, "struck sentinel", ElysiumRobots.SENTINEL, 10.5, 100, 180.5, 0).setNoAi(true);
    }

    private float blow(ServerLevel level, String on, double dx, double dy, double dz) {
        Mob m = mobs.get(on);
        m.setHealth(m.getMaxHealth());
        m.invulnerableTime = 0;
        Mob by = EntityTypes.VILLAGER.create(level, EntitySpawnReason.COMMAND);
        by.setPos(m.getX() + dx, m.getY() + dy, m.getZ() + dz);
        m.hurtServer(level, new DamageSource(level.damageSources().mobAttack(by).typeHolder(), by), 20);
        return m.getMaxHealth() - m.getHealth();
    }

    private void blows(ServerLevel level) {
        float front = blow(level, "struck", 0, 0, 3), side = blow(level, "struck", 3, 0, 0), back = blow(level, "struck", 0, 0, -3), top = blow(level, "struck", 0, 3.3, 0);
        check("walker struck with 20: front " + front + ", side " + side + ", back " + back + ", from above " + top, front < side * 0.5 && side == back && top > side * 1.6);
        check("sentinel struck with 20 while shut: " + blow(level, "struck sentinel", 3, 0, 0), blow(level, "struck sentinel", 3, 0, 0) < 12);
    }

    private void check(String what, boolean good) {
        passed &= good;
        System.out.println("[trial] " + (good ? "ok    " : "WRONG ") + what);
    }

    private float lost(String name) { return mobs.get(name).getMaxHealth() - mobs.get(name).getHealth(); }

    private void report(net.minecraft.server.MinecraftServer server, ServerLevel level) {
        Mob w = mobs.get("walker");
        check("walker went from x 0 to " + w.getX() + " over a step, target lost " + lost("its target") + ", acts " + acts.get("walker"), w.getX() > 9 && lost("its target") > 10);
        check("sentinel at 50 blocks took " + lost("far target") + ", acts " + acts.get("sentinel"), lost("far target") >= 17 && acts.get("sentinel").containsAll(List.of(1, 2, 3, 4)));
        check("behind a wall it took " + lost("hidden target") + ", acts " + acts.get("blind sentinel"), lost("hidden target") == 0 && !acts.get("blind sentinel").contains(3));
        check("four mites brought a walker from 30 to " + mobs.get("mended").getHealth() + "; alone it stayed at " + mobs.get("unmended").getHealth(),
                mobs.get("mended").getHealth() > 45 && mobs.get("unmended").getHealth() == 30);
        Mob rider = mobs.get("rider");
        check("rider ended " + rider.position() + ", acts " + acts.get("ridden"), acts.get("ridden").contains(Walker.BUCK));
        for (String name : new String[] {"walker", "sentinel", "mite"}) {
            LootTable table = server.reloadableRegistries().getLootTable(ResourceKey.create(Registries.LOOT_TABLE, ElysiumRobots.id("entities/" + name)));
            check(name + " has a loot table", table != LootTable.EMPTY);
        }
        System.out.println("[trial] RESULT " + (passed ? "PASS" : "FAIL"));
        server.halt(false);
    }
}
