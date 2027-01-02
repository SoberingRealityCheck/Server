import dev.elysium.netherlife.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/** The living roots, here made of resin, which is in their tag too: what each does, and how the great roots' creatures meet by way of them. */
public class Living extends Regions {
    private static final BlockState ROOT = Blocks.RESIN_BLOCK.defaultBlockState();
    private void bed(int z) { fill(-16, 99, z - 16, 16, 99, z + 16, ROOT); }
    private <T extends Mob> T add(EntityType<T> type, double x, double y, int z) {
        T m = type.create(level, EntitySpawnReason.COMMAND);
        m.snapTo(x, y, z + 0.5, 0, 0);
        m.setPersistenceRequired();
        level.addFreshEntity(m);
        acts.put(m, new StringBuilder());
        return m;
    }
    private <T extends Mob> T asleep(String name, double x, int z) { T m = put(name, x, 100, z); ((Acting) m).go(name.equals("guard") ? Roots.Guard.SLEEP : Roots.Rootling.LUMP); return m; }
    private Dummy walker(double x, int z) { Dummy p = player(x, z); p.setOnGround(true); return p; }
    private void bottle(Dummy p) { p.setItemInHand(InteractionHand.MAIN_HAND, PotionContents.createItemStack(Items.POTION, Potions.WATER)); }
    /** Uses what it holds on a block, as a click would. */
    private void click(Dummy p, int x, int y, int z) { p.gameMode.useItemOn(p, level, p.getMainHandItem(), InteractionHand.MAIN_HAND, new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(new BlockPos(x, y, z)), net.minecraft.core.Direction.UP, new BlockPos(x, y, z), false)); }
    private int reach(int z) { int n = 0; for (BlockPos p : BlockPos.betweenClosed(-31, 90, z - 31, 31, 104, z + 31)) if (level.getBlockState(p).getBlock() instanceof Reach) n++; return n; }
    private int lava(int z) { int n = 0; for (BlockPos p : BlockPos.betweenClosed(-31, 90, z - 31, 31, 104, z + 31)) if (level.getBlockState(p).getFluidState().isSource()) n++; return n; }

    @Override protected int end() { return 3800; }

    @Override
    protected void pens() {
        {
            Mob[] m = new Mob[1]; Dummy[] d = new Dummy[1];
            pen("feeler uncurls for a step, not for a sneaking one", q -> { bed(q.z()); m[0] = put("feeler", 4, 100, q.z()); d[0] = walker(0.5, q.z()); d[0].setShiftKeyDown(true); d[0].setPose(Pose.CROUCHING); },
                    n -> { if (n < 60 && n % 10 == 0) d[0].setPos(0.5 + n / 20, 100, q(0) + 0.5); if (n == 60) { saw.put("sneak", did(m[0])); d[0].setPose(Pose.STANDING); d[0].setShiftKeyDown(false); } if (n > 60 && n < 100 && n % 10 == 0) d[0].setPos(0.5 + (n - 60) / 10, 100, q(0) + 0.5); if (n == 100) { saw.put("step", did(m[0])); d[0].discard(); } },
                    () -> "sneaking " + saw.get("sneak") + ", walking " + saw.get("step"), () -> "0".equals(saw.get("sneak")) && "01".equals(saw.get("step")));
        }
        {
            Mob[] m = new Mob[1]; Dummy[] d = new Dummy[1];
            pen("rootling gets up for one who stands, leads, and points", q -> { bed(q.z()); m[0] = asleep("rootling", 3, q.z()); d[0] = walker(0.5, q.z()); for (int i = 0; i < 3; i++) level.setBlockAndUpdate(new BlockPos(-10, 99 + i, q.z() + 11), i == 2 ? Blocks.SHROOMLIGHT.defaultBlockState() : Blocks.STONE.defaultBlockState()); fill(-16, 99, q(1) - 16, 16, 99, q(1) + 16, Blocks.STONE.defaultBlockState()); },
                    n -> { if (n == 80) { saw.put("up", did(m[0])); give(m[0], d[0], Items.BONE_MEAL); saw.put("meal", d[0].getMainHandItem().getCount()); } if (n > 80 && n % 10 == 0 && m[0].distanceTo(d[0]) > 4) d[0].setPos(d[0].position().add(m[0].position().subtract(d[0].position()).normalize().scale(1.5)));
                        if (((Acting) m[0]).doing() == 2) saw.putIfAbsent("at", m[0].position().distanceTo(new Vec3(-9.5, 101, q(1) + 11.5))); },
                    () -> "up " + saw.get("up") + ", meal left " + saw.get("meal") + ", " + did(m[0]) + ", pointed from " + saw.get("at"), () -> "10".equals(saw.get("up")) && (int) saw.get("meal") == 15 && saw.containsKey("at") && (double) saw.get("at") < 6);
        }
        {
            Mob[] m = new Mob[2]; Dummy[] d = new Dummy[1];
            pen("guard sleeps through steps, wakes to a cut and strikes; the rootling hides", q -> { bed(q.z()); m[0] = asleep("guard", 9, q.z()); m[1] = put("rootling", -6, 100, q.z()); d[0] = walker(0.5, q.z()); },
                    n -> { if (n < 200 && n % 5 == 0) d[0].setPos(0.5 + n / 5 % 2, 100, q(2) + 0.5); if (n == 200) { saw.put("slept", did(m[0]) + " " + d[0].least); d[0].gameMode.destroyBlock(new BlockPos(2, 99, q(2))); } if (n == 230) { saw.put("cut", ((Acting) m[0]).doing() != 2 && m[0].getTarget() == d[0]); saw.put("hid", ((Acting) m[1]).doing() == 1); } },
                    () -> "before " + saw.get("slept") + ", woke " + saw.get("cut") + ", rootling hid " + saw.get("hid") + ", strikes to " + d[0].least, () -> "2 20.0".equals(saw.get("slept")) && Boolean.TRUE.equals(saw.get("cut")) && Boolean.TRUE.equals(saw.get("hid")) && d[0].least < 10);
        }
        {
            // a shore of root, lava, and a wall across it: eight ways in turn, then all of it gone again
            Dummy[] d = new Dummy[1]; int[] most = new int[1];
            pen("roots drink and grow eight ways, and the lava is whole after", q -> { int z = q.z(); fill(-31, 90, z - 31, 31, 99, z + 31, Blocks.STONE.defaultBlockState()); fill(-30, 96, z - 30, 30, 99, z + 30, Blocks.LAVA.defaultBlockState()); fill(-1, 90, z - 1, 1, 99, z + 1, ROOT); fill(10, 96, z - 30, 10, 99, z + 30, Blocks.STONE.defaultBlockState()); d[0] = walker(0.5, z); },
                    n -> { int z = q(3);
                        if (n == 1) saw.put("lava", lava(z));
                        if (n >= 5 && n < 85 && n % 10 == 5) { d[0].setYRot(-45 * (n / 10)); bottle(d[0]); click(d[0], 0, 99, z); if (d[0].getMainHandItem().is(Items.GLASS_BOTTLE)) saw.merge("bottles", 1, (a, b) -> (int) a + (int) b); }
                        most[0] = Math.max(most[0], n % 20 == 0 ? reach(z) : 0);
                        if (n == 300) { int ways = 0; for (int i = 0; i < 8; i++) { int x = (int) Math.round(2 * Math.sin(i * Math.PI / 4)), y = (int) Math.round(2 * Math.cos(i * Math.PI / 4)); if (!level.getEntitiesOfClass(Entity.class, new AABB(0, 0, 0, 1, 1, 1)).isEmpty()) continue; if (near(x, z + y)) ways++; } saw.put("ways", ways); saw.put("wall", level.getBlockState(new BlockPos(9, 99, z)).getBlock() instanceof Reach && !(level.getBlockState(new BlockPos(11, 99, z)).getBlock() instanceof Reach));
                            level.destroyBlock(new BlockPos(0, 99, z + 5), false); d[0].setPos(0.5, 101.5, z + 0.5); } },
                    () -> "bottles " + saw.get("bottles") + ", ways " + saw.get("ways") + ", stops at the wall " + saw.get("wall") + ", most blocks " + most[0] + ", left over " + reach(q(3)) + ", lava " + saw.get("lava") + " then " + lava(q(3)), () -> saw.get("bottles").equals(8) && saw.get("ways").equals(8) && Boolean.TRUE.equals(saw.get("wall")) && most[0] > 80 && (reach(q(3)) == 0 && saw.get("lava").equals(lava(q(3))) || t < 3800));
        }
        {
            Mosquito[] m = new Mosquito[1]; Dummy[] d = new Dummy[1];
            pen("a full mosquito killed over a root feeds it", q -> { int z = q.z(); fill(-16, 99, z - 16, 16, 99, z + 16, Blocks.AIR.defaultBlockState()); fill(-2, 99, z - 2, 2, 99, z + 2, ROOT); m[0] = add(Netherlife.MOSQUITO, 5, 103, z); d[0] = walker(0.5, z); d[0].setYRot(0); d[0].setYHeadRot(0); },
                    n -> { if (m[0].isAlive() && m[0].blood() == 4 && m[0].host() == null) { m[0].setPos(0.5, 101, q(4) + 1.5); m[0].invulnerableTime = 0; m[0].hurtServer(level, level.damageSources().playerAttack(d[0]), 50); saw.put("fed", n); } if (saw.containsKey("fed") && n == (int) saw.get("fed") + 60) saw.put("grew", reach(q(4))); },
                    () -> "grew " + saw.get("grew"), () -> saw.containsKey("grew") && (int) saw.get("grew") >= 4);
        }
        {
            DropBear[] m = new DropBear[1]; Dummy[] d = new Dummy[1]; Mob[] e = new Mob[3];
            pen("light draws moths, moths draw toads", q -> { bed(q.z()); for (int i = 0; i < 2; i++) e[i] = add(Netherlife.MOTH, 10 + i, 103, q.z()); e[2] = add(Netherlife.TOAD, 15, 100, q.z()); d[0] = walker(0.5, q.z()); },
                    n -> { if (n == 900) saw.put("gather", new double[]{Math.min(e[0].distanceTo(d[0]), e[1].distanceTo(d[0])), e[2].distanceTo(d[0])}); },
                    () -> Arrays.toString((double[]) saw.get("gather")) + " blocks off after standing still", () -> ((double[]) saw.get("gather"))[0] < 7 && ((double[]) saw.get("gather"))[1] < 10);
        }
        {
            DropBear[] m = new DropBear[1]; Mob[] e = new Mob[2];
            pen("a dropbear falls on a rootling, and the guard goes for the dropbear", q -> { bed(q.z()); fill(-14, 112, q.z() - 14, 14, 112, q.z() + 14, Blocks.NETHERRACK.defaultBlockState()); m[0] = add(Netherlife.DROPBEAR, 2, 112 - 1.31, q.z()); m[0].finalizeSpawn(level, level.getCurrentDifficultyAt(m[0].blockPosition()), EntitySpawnReason.COMMAND, null); e[0] = put("rootling", 0, 100, q.z()); e[1] = asleep("guard", 7, q.z()); },
                    n -> { // a dropbear only minds what moves, and misses at times: keep the one walking and hang the other up again
                        if (!saw.containsKey("hurt")) { if (n % 40 == 0) { ((Acting) e[0]).go(0); e[0].getNavigation().moveTo(n % 80 == 0 ? 3 : -3, 100, q(6) + 0.5, 1); }
                            if (m[0].doing() == DropBear.WALK && n > 20) { m[0].snapTo(e[0].getX(), 112 - 1.31, e[0].getZ(), 0, 0); m[0].finalizeSpawn(level, level.getCurrentDifficultyAt(m[0].blockPosition()), EntitySpawnReason.COMMAND, null); } }
                        if (e[0].getHealth() < e[0].getMaxHealth()) saw.putIfAbsent("hurt", n); if (e[1].getTarget() == m[0]) saw.putIfAbsent("avenged", n); if (m[0].getHealth() < 20) saw.putIfAbsent("struck", n); },
                    () -> "rootling hurt at " + saw.get("hurt") + ", guard after it at " + saw.get("avenged") + ", struck it at " + saw.get("struck"), () -> saw.containsKey("hurt") && saw.containsKey("avenged") && saw.containsKey("struck"));
        }
        {
            DropBear[] m = new DropBear[1]; Dummy[] d = new Dummy[1]; Mob[] e = new Mob[1]; int[] heard = new int[2];
            pen("a stamp makes a dropbear and a guard stir", q -> { bed(q.z()); fill(-14, 130, q.z() - 14, 14, 130, q.z() + 14, Blocks.NETHERRACK.defaultBlockState()); m[0] = new DropBear(Netherlife.DROPBEAR, level) { @Override public void feel(net.minecraft.server.level.ServerLevel l, Pulse p, BlockPos at) { super.feel(l, p, at); if (p.kind == Pulse.Kind.STAMP) heard[0]++; else heard[1]++; } };
                        m[0].snapTo(9, 130 - 1.31, q.z() + 0.5, 0, 0); m[0].setPersistenceRequired(); level.addFreshEntity(m[0]); m[0].finalizeSpawn(level, level.getCurrentDifficultyAt(m[0].blockPosition()), EntitySpawnReason.COMMAND, null); d[0] = walker(0.5, q.z()); d[0].setGameMode(net.minecraft.world.level.GameType.CREATIVE); },
                    n -> { if (n == 30) { d[0].setOnGround(false); d[0].setPos(0.5, 101.2, q(7) + 0.5); } if (n == 33) { d[0].setOnGround(true); d[0].setPos(0.5, 100, q(7) + 0.5); } if (n == 60) saw.put("stamp", heard[0]); },
                    () -> "stamps felt " + saw.get("stamp"), () -> saw.get("stamp").equals(1));
        }
    }
    private boolean near(int x, int z) { for (int y = 99; y < 100; y++) for (int dx = -1; dx < 2; dx++) for (int dz = -1; dz < 2; dz++) if (level.getBlockState(new BlockPos(x + dx, y, z + dz)).getBlock() instanceof Reach) return true; return false; }
}
