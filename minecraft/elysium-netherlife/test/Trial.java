import com.mojang.authlib.GameProfile;
import dev.elysium.netherlife.*;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.cubemob.MagmaCube;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

import java.util.*;

/** Each creature in its own pen on a dedicated server, some with a stand-in player: what it does and what it gives. */
public class Trial implements ModInitializer {
    private static final class Dummy extends FakePlayer {
        Dummy(ServerLevel level, String name) { super(level, new GameProfile(UUID.nameUUIDFromBytes(name.getBytes()), name)); }
        @Override public boolean isInvulnerableTo(ServerLevel level, DamageSource source) { return false; }
    }

    private int t;
    private boolean passed = true;
    private final List<Dummy> players = new ArrayList<>();
    private Toad eater, cuber, friend;
    private Mosquito snack, biter;
    private MagmaCube cube;
    private Moth moth, brushed;
    private DropBear dropper, misser, shot, climber, high;
    private Dummy under, dodger, bitten, keeper, far;
    private final Map<DropBear, StringBuilder> acts = new LinkedHashMap<>();
    private float after = -1, full, landed = -1, missed = -1, deep = -1;
    private int warned = -1, hit = -1;

    private void check(String what, boolean good, Object seen) { passed &= good; System.out.println("[trial] " + what + ": " + seen + (good ? " ok" : " WRONG")); }
    private static int z(int pen) { return pen * 64; }

    private <T extends Mob> T put(ServerLevel level, EntityType<T> type, double x, double y, int pen) {
        T m = type.create(level, EntitySpawnReason.COMMAND);
        m.snapTo(x, y, z(pen) + 0.5, 0, 0);
        m.setPersistenceRequired();
        level.addFreshEntity(m);
        return m;
    }

    private DropBear bear(ServerLevel level, double x, int pen) { return bear(level, x, pen, 112); }
    private DropBear bear(ServerLevel level, double x, int pen, int roof) {
        DropBear b = put(level, Netherlife.DROPBEAR, x, roof - 1.31, pen);
        b.finalizeSpawn(level, level.getCurrentDifficultyAt(b.blockPosition()), EntitySpawnReason.COMMAND, null);
        acts.put(b, new StringBuilder());
        return b;
    }

    private Dummy player(ServerLevel level, String name, double x, int pen) {
        Dummy p = new Dummy(level, name);
        p.setGameMode(GameType.SURVIVAL);
        p.snapTo(x, 100, z(pen) + 0.5, 0, 0);
        level.addNewPlayer(p);
        players.add(p);
        return p;
    }

    private static int count(ServerLevel level, int pen, Item item) {
        return level.getEntitiesOfClass(ItemEntity.class, new AABB(-20, 90, z(pen) - 20, 20, 130, z(pen) + 20), e -> e.getItem().is(item)).stream().mapToInt(e -> e.getItem().getCount()).sum();
    }

    @Override
    public void onInitialize() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            ServerLevel level = server.overworld();
            t++;
            if (t == 5) {
                server.setDifficulty(Difficulty.NORMAL, true);
                for (String c : new String[]{"forceload add -24 -24 24 300", "forceload add -24 301 24 600", "gamerule spawn_mobs false"}) server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), c);
            }
            if (t == 60) {
                for (int pen = 0; pen < 10; pen++) for (int x = -14; x <= 14; x++) for (int dz = -14; dz <= 14; dz++) {
                    level.setBlockAndUpdate(new BlockPos(x, 99, z(pen) + dz), Blocks.STONE.defaultBlockState());
                    if (pen >= 3 && pen != 6 && pen != 7) level.setBlockAndUpdate(new BlockPos(x, pen == 9 ? 200 : 112, z(pen) + dz), Blocks.NETHERRACK.defaultBlockState());
                }
                eater = put(level, Netherlife.TOAD, 0.5, 100, 0);
                snack = put(level, Netherlife.MOSQUITO, 4.5, 102, 0);
                cuber = put(level, Netherlife.TOAD, 0.5, 100, 1);
                cube = put(level, EntityTypes.MAGMA_CUBE, 4.5, 100, 1);
                cube.setSize(1, true);
                level.setBlockAndUpdate(new BlockPos(0, 104, z(2)), Blocks.SHROOMLIGHT.defaultBlockState());
                moth = put(level, Netherlife.MOTH, 7.5, 104, 2);
                for (int dz = -14; dz <= 14; dz++) level.setBlockAndUpdate(new BlockPos(4, 111, z(3) + dz), Blocks.NETHERRACK.defaultBlockState());     // a ridge it must get under
                dropper = bear(level, 8.5, 3); under = player(level, "under", 0.5, 3);
                misser = bear(level, 5.5, 4); dodger = player(level, "dodger", 0.5, 4);
                shot = bear(level, 0.5, 5);
                biter = put(level, Netherlife.MOSQUITO, 8.5, 104, 6); bitten = player(level, "bitten", 0.5, 6);
                friend = put(level, Netherlife.TOAD, 1.5, 100, 7); keeper = player(level, "keeper", 0.5, 7);
                high = bear(level, 3.5, 9, 200); far = player(level, "far", 0.5, 9);
                climber = put(level, Netherlife.DROPBEAR, 0.5, 100, 8); acts.put(climber, new StringBuilder());
                check("hangs when made under a ceiling", dropper.doing() == DropBear.HANG, dropper.doing());
            }
            if (t <= 60) return;
            for (Dummy p : players) p.invulnerableTime = 0;
            acts.forEach((b, s) -> { String d = "" + b.doing(); if (s.isEmpty() || !s.toString().endsWith(d)) s.append(d); });
            if (misser.doing() == DropBear.GROWL && misser.getTarget() == null && dodger.getX() < 5) dodger.setPos(dodger.getX() + 0.22, 100, dodger.getZ());     // walks off at the first growl
            if (landed < 0 && dropper.doing() == DropBear.DAZED) landed = under.getHealth();
            if (missed < 0 && misser.doing() == DropBear.DAZED) missed = dodger.getHealth();
            if (warned < 0 && high.doing() == DropBear.GROWL) warned = t;
            if (hit < 0 && high.doing() == DropBear.DAZED) { hit = t; deep = far.getHealth(); }
            if (t == 100) shot.hurtServer(level, level.damageSources().generic(), 5);
            if (t == 180) {
                check("shot off its perch: health of 30", shot.getHealth() < 20 && shot.doing() == DropBear.DAZED, shot.getHealth() + " doing " + shot.doing());
                keeper.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.MAGMA_CREAM, 64));
                int n = 0;
                while (!friend.isTame() && n++ < 60) friend.mobInteract(keeper, InteractionHand.MAIN_HAND);
                check("toad befriended after helpings", friend.isTame(), n);
                brushed = put(level, Netherlife.MOTH, 1.5, 102, 7);        // only now: a wild toad would have had it
                keeper.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BRUSH));
                for (int i = 0; i < 3; i++) brushed.interact(keeper, InteractionHand.MAIN_HAND, brushed.position());
            }
            if (t == 200) { int dust = count(level, 7, Items.GLOWSTONE_DUST); check("dust from brushing a moth three times at once", dust >= 1 && dust <= 2, dust); }
            if (biter.blood() == 4 && after < 0) {
                full = bitten.getHealth();
                biter.hurtServer(level, level.damageSources().playerAttack(bitten), 50);
                after = bitten.getHealth();
            }
            if (t == 700) {
                check("toad ate the mosquito", !snack.isAlive(), !snack.isAlive());
                check("toad ate the cube, shroomlights", !cube.isAlive() && count(level, 1, Items.SHROOMLIGHT) == 1, count(level, 1, Items.SHROOMLIGHT));
                double d = moth.position().distanceTo(new net.minecraft.world.phys.Vec3(0.5, 104.5, z(2) + 0.5));
                check("moth's distance to the lamp", d < 5, d);
                check("dropbear over someone standing still: what it did", acts.get(dropper).toString().startsWith("1234") && landed < 20 && landed > 8, acts.get(dropper) + ", health at the landing " + landed);
                check("dropbear over someone who walks off", acts.get(misser).toString().startsWith("1234") && missed == 20, acts.get(misser) + ", health at the landing " + missed);
                check("dropbear a hundred blocks up: ticks from growl to landing", hit - warned > 50 && deep == 13, hit - warned + ", health " + deep);
                check("mosquito drank and was swatted", after > full && full < 20, "health " + full + " then " + after);
                check("dropbear on the ground climbs back", acts.get(climber).toString().startsWith("051"), acts.get(climber));
                System.out.println("[trial] RESULT " + (passed ? "PASS" : "FAIL"));
                server.halt(false);
            }
        });
    }
}
