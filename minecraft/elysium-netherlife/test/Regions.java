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
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.*;
import java.util.function.*;

/** The other regions' creatures, each in its own pen, mostly with a stand-in player: what each does, and what it gives. */
public class Regions implements ModInitializer {
    protected static final class Dummy extends FakePlayer {
        float least = 20, keep = 20;
        Dummy(ServerLevel level, String name) { super(level, new GameProfile(UUID.nameUUIDFromBytes(name.getBytes()), name)); }
        /** A stand-in refuses to ride; a player doesn't. */
        @Override
        public boolean startRiding(Entity on, boolean force, boolean tell) {
            try {
                var type = java.lang.invoke.MethodType.methodType(boolean.class, Entity.class, boolean.class, boolean.class);
                return (boolean) java.lang.invoke.MethodHandles.privateLookupIn(FakePlayer.class, java.lang.invoke.MethodHandles.lookup()).findSpecial(net.minecraft.server.level.ServerPlayer.class, "startRiding", type, FakePlayer.class).invoke((FakePlayer) this, on, force, tell);
            } catch (Throwable e) { throw new RuntimeException(e); }
        }
        @Override public boolean isInvulnerableTo(ServerLevel level, DamageSource source) { return false; }
    }
    /** One pen: what to set up, what to do each tick after, and what should have happened by the end. */
    protected record Pen(String name, Consumer<Pen> setUp, IntConsumer each, Supplier<Object> seen, BooleanSupplier good, int z) {}

    private static final int END = 1300;
    protected ServerLevel level;
    protected int t;
    protected final List<Pen> pens = new ArrayList<>();
    protected final List<Dummy> players = new ArrayList<>();
    protected final Map<Mob, StringBuilder> acts = new LinkedHashMap<>();
    protected final Map<String, Object> saw = new HashMap<>();

    @SuppressWarnings("unchecked")
    protected <T extends Mob> T put(String name, double x, double y, int z) {
        T m = (T) Netherlife.KINDS.get(name).create(level, EntitySpawnReason.COMMAND);
        m.snapTo(x, y, z + 0.5, 0, 0);
        m.setPersistenceRequired();
        level.addFreshEntity(m);
        acts.put(m, new StringBuilder());
        return m;
    }
    protected Dummy player(double x, int z) {
        Dummy p = new Dummy(level, "p" + z + "_" + players.size());
        p.setGameMode(GameType.SURVIVAL);
        p.snapTo(x, 100, z + 0.5, 0, 0);
        level.addNewPlayer(p);
        players.add(p);
        return p;
    }
    protected int count(int z, Item item) { return level.getEntitiesOfClass(ItemEntity.class, new AABB(-22, 60, z - 22, 22, 130, z + 22), e -> e.getItem().is(item)).stream().mapToInt(e -> e.getItem().getCount()).sum(); }
    protected void give(Mob m, Dummy p, Item item) { p.setItemInHand(InteractionHand.MAIN_HAND, item == null ? ItemStack.EMPTY : new ItemStack(item, 16)); m.interact(p, InteractionHand.MAIN_HAND, m.position()); }
    protected String did(Mob m) { return acts.get(m).toString(); }
    protected void fill(int x0, int y0, int z0, int x1, int y1, int z1, BlockState s) { for (BlockPos p : BlockPos.betweenClosed(x0, y0, z0, x1, y1, z1)) level.setBlock(p, s, 2); }

    protected void pen(String name, Consumer<Pen> setUp, IntConsumer each, Supplier<Object> seen, BooleanSupplier good) { pens.add(new Pen(name, setUp, each, seen, good, pens.size() * 64)); }


    protected void pens() {
        {
            Foe[] m = new Foe[1]; Dummy[] d = new Dummy[1];
            pen("vulture leaves the healthy be, dives at the wounded, and drinks", q -> { m[0] = put("vulture", 6, 108, q.z); d[0] = player(0.5, q.z); },
                    n -> { if (n == 300) { saw.put("early", did(m[0])); d[0].setHealth(10); d[0].least = d[0].keep = 10; } },
                    () -> "before " + saw.get("early") + ", after " + did(m[0]) + ", health " + d[0].least + ", heart " + m[0].mark(), () -> "0".equals(saw.get("early")) && did(m[0]).contains("12") && d[0].least < 10 && m[0].mark() > 0);
        }
        {
            Foe[] m = new Foe[3]; Dummy[] d = new Dummy[3];
            pen("vessel: sword and pickaxe, and its own blow", q -> { m[0] = put("vessel", 10, 100, q.z); m[1] = put("vessel", -10, 100, q.z); m[2] = put("vessel", 3.5, 100, q.z); d[0] = player(0.5, q.z); },
                    n -> { if (n == 1) { for (int i = 0; i < 2; i++) { d[0].setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(i == 0 ? Items.IRON_SWORD : Items.IRON_PICKAXE)); m[i].hurtServer(level, level.damageSources().playerAttack(d[0]), 8); saw.put("v" + i, m[i].getMaxHealth() - m[i].getHealth()); m[i].discard(); } } },
                    () -> "sword " + saw.get("v0") + ", pickaxe " + saw.get("v1") + ", its blow leaves " + d[0].least, () -> (float) saw.get("v0") < 4 && (float) saw.get("v1") > 12 && d[0].least < 12);
        }
        {
            Foe[] m = new Foe[1]; Dummy[] d = new Dummy[1];
            pen("voline turns from a player to gold, eats, sleeps", q -> { m[0] = put("voline", 7, 100, q.z); d[0] = player(0.5, q.z); },
                    n -> { if (n == 160) { saw.put("bit", d[0].least); level.addFreshEntity(new ItemEntity(level, -5, 100.2, q(2), new ItemStack(Items.GOLD_NUGGET))); } },
                    () -> did(m[0]) + ", bitten to " + saw.get("bit") + ", nuggets left " + count(q(2), Items.GOLD_NUGGET), () -> did(m[0]).contains("23") && (float) saw.get("bit") < 20 && count(q(2), Items.GOLD_NUGGET) == 0);
        }
        {
            Beast[] m = new Beast[2]; Dummy[] d = new Dummy[1];
            pen("pyrno smelts, and tosses whoever strikes it", q -> { m[0] = put("pyrno", 3, 100, q.z); m[1] = put("pyrno", -6, 100, q.z); d[0] = player(0.5, q.z); },
                    n -> { if (n == 20) give(m[0], d[0], Items.RAW_IRON); if (n == 200) { saw.put("calm", d[0].least); m[1].hurtServer(level, level.damageSources().playerAttack(d[0]), 1); } },
                    () -> "ingots " + count(q(3), Items.IRON_INGOT) + ", health before " + saw.get("calm") + " after " + d[0].least, () -> count(q(3), Items.IRON_INGOT) >= 1 && (float) saw.get("calm") == 20 && d[0].least < 13);
        }
        {
            Foe[] m = new Foe[2]; Dummy[] d = new Dummy[2];
            pen("dwarf strikes one who stands, misses one who steps behind it", q -> { m[0] = put("dwarf", 10, 100, q.z - 10); d[0] = player(5, q.z - 10); m[1] = put("dwarf", -6, 100, q.z + 10); d[1] = player(-11, q.z + 10); },
                    n -> { if (m[1].doing() == 1 && m[1].act().age == 17) { Vec3 v = m[1].ahead(-2.2); d[1].setPos(v.x, 100, v.z); } },
                    () -> "stood " + d[0].least + ", stepped " + d[1].least + " " + did(m[1]), () -> d[0].least < 12 && d[1].least == 20 && did(m[1]).contains("01"));
        }
        {
            Foe[] m = new Foe[1]; Dummy[] d = new Dummy[1];
            pen("giant minds nobody until struck", q -> { m[0] = put("giant", 4, 100, q.z); d[0] = player(0.5, q.z); },
                    n -> { if (n == 300) { saw.put("g", d[0].least); m[0].hurtServer(level, level.damageSources().playerAttack(d[0]), 1); } },
                    () -> "before " + saw.get("g") + ", after " + d[0].least, () -> (float) saw.get("g") == 20 && d[0].least < 12);
        }
        {
            Beast[] m = new Beast[1]; Dummy[] d = new Dummy[1];
            pen("cerobeetle digs something up", q -> { m[0] = put("cerobeetle", 3, 100, q.z); d[0] = player(0.5, q.z); },
                    n -> { if (n == 30 || n == 200) give(m[0], d[0], Items.CRIMSON_FUNGUS); },
                    () -> { int z = q(6); return did(m[0]) + ", items " + level.getEntitiesOfClass(ItemEntity.class, new AABB(-22, 90, z - 22, 22, 120, z + 22)).stream().map(e -> e.getItem().toString()).toList() + ", fungi left " + d[0].getMainHandItem().getCount(); },
                    () -> did(m[0]).startsWith("010") && !did(m[0]).startsWith("0101") && level.getEntitiesOfClass(ItemEntity.class, new AABB(-22, 90, q(6) - 22, 22, 120, q(6) + 22)).size() == 1);
        }
        {
            Beast[] m = new Beast[1]; Dummy[] d = new Dummy[1]; net.minecraft.world.entity.monster.EnderMan[] e = new net.minecraft.world.entity.monster.EnderMan[1];
            pen("warpbeetle follows and calms an enderman", q -> { m[0] = put("warpbeetle", 3, 100, q.z); d[0] = player(0.5, q.z); },
                    n -> { if (n == 10) give(m[0], d[0], Items.WARPED_FUNGUS); if (n == 20) d[0].setPos(-9, 100, q(7) + 0.5);
                        if (n == 200) { saw.put("far", m[0].distanceTo(d[0])); e[0] = EntityTypes.ENDERMAN.create(level, EntitySpawnReason.COMMAND); e[0].snapTo(-4, 100, q(7), 0, 0); level.addFreshEntity(e[0]); e[0].setTarget(d[0]); }
                        if (n == 205) saw.put("angry", e[0].getTarget() != null); },
                    () -> "follows to " + saw.get("far") + ", enderman angry " + saw.get("angry"), () -> (float) saw.get("far") < 6 && !(boolean) saw.get("angry"));
        }
        {
            Foe[] m = new Foe[1]; Dummy[] d = new Dummy[1];
            pen("whisperer's vine holds one who stands", q -> { m[0] = put("whisperer", 8, 100, q.z); d[0] = player(0.5, q.z); },
                    n -> { if (d[0].hasEffect(MobEffects.SLOWNESS)) saw.put("held", true); },
                    () -> did(m[0]) + ", held " + saw.get("held") + ", health " + d[0].least, () -> saw.containsKey("held") && d[0].least < 20 && d[0].least > 10);
        }
        {
            Beast[] m = new Beast[1]; Dummy[] d = new Dummy[1];
            pen("shroomloin sheds what it was given (within three minutes)", q -> { m[0] = put("shroomloin", 2, 100, q.z); d[0] = player(0.5, q.z); },
                    n -> { if (n == 10) give(m[0], d[0], Items.BROWN_MUSHROOM); },
                    () -> "kind " + m[0].mark() + ", mushrooms " + count(q(9), Items.BROWN_MUSHROOM), () -> m[0].mark() == 3 && (count(q(9), Items.BROWN_MUSHROOM) >= 2 || t < 3700));
        }
        {
            Foe[] m = new Foe[1]; Dummy[] d = new Dummy[1];
            pen("glowsquito marks whoever it stings", q -> { m[0] = put("glowsquito", 6, 102, q.z); d[0] = player(0.5, q.z); }, n -> { if (d[0].hasEffect(MobEffects.GLOWING)) saw.put("glow", true); },
                    () -> did(m[0]) + ", glowing " + saw.get("glow") + ", health " + d[0].least, () -> saw.containsKey("glow") && did(m[0]).contains("12"));
        }
        {
            Foe[] m = new Foe[1]; Dummy[] d = new Dummy[1];
            pen("blindsight: still, then walking", q -> { m[0] = put("blindsight", 8, 100, q.z); d[0] = player(0.5, q.z); m[0].setYRot(0); },
                    n -> { if (n == 300) saw.put("still", d[0].least); if (n < 300) { if (m[0].distanceTo(d[0]) < 5) m[0].setPos(8, 100, q(11) + 0.5); } else d[0].setKnownMovement(new Vec3(0.2, 0, 0)); },
                    () -> "still " + saw.get("still") + ", walking " + d[0].least + " " + did(m[0]), () -> (float) saw.get("still") == 20 && d[0].least < 20);
        }
        {
            Foe[] m = new Foe[3]; Dummy[] d = new Dummy[1]; int[] most = new int[1];
            pen("froststalkers come one at a time, and not near a torch", q -> { for (int i = 0; i < 3; i++) m[i] = put("froststalker", 8 + i * 1.5, 100, q.z + i * 2); d[0] = player(0.5, q.z); d[0].setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.TORCH)); },
                    n -> { int k = 0; for (Foe f : m) if (f.doing() != 0) k++; most[0] = Math.max(most[0], k); if (n == 400) { saw.put("torch", d[0].least); d[0].setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY); } },
                    () -> "torch " + saw.get("torch") + ", dark " + d[0].least + ", most at once " + most[0], () -> (float) saw.get("torch") == 20 && d[0].least < 20 && most[0] == 1);
        }
        {
            Foe[] m = new Foe[2]; Dummy[] d = new Dummy[2];
            pen("banshee screams; struck while winding up, it doesn't", q -> { m[0] = put("banshee", 6, 103, q.z - 14); d[0] = player(0.5, q.z - 14); m[1] = put("banshee", 6, 103, q.z + 14); d[1] = player(0.5, q.z + 14); fill(-14, 100, q.z, 14, 111, q.z, Blocks.STONE.defaultBlockState()); },
                    n -> { if (m[1].doing() == 1 && m[1].act().age == 20) { m[1].setHealth(m[1].getMaxHealth()); m[1].invulnerableTime = 0; m[1].hurtServer(level, level.damageSources().playerAttack(d[1]), 2); } },
                    () -> "left alone " + d[0].least + " " + did(m[0]) + ", struck " + d[1].least + " " + did(m[1]), () -> d[0].least < 20 && d[1].least == 20 && did(m[1]).contains("13"));
        }
        {
            Foe[] m = new Foe[2];
            pen("carcass gets up once; its heap can be finished", q -> { m[0] = put("carcass", 5, 100, q.z); m[1] = put("carcass", -5, 100, q.z); },
                    n -> { if (n == 10) for (Foe f : m) f.hurtServer(level, level.damageSources().generic(), 100);
                        if (n == 30) { saw.put("heaps", m[0].isAlive() && m[0].doing() == 3 && m[1].doing() == 3); m[1].invulnerableTime = 0; m[1].hurtServer(level, level.damageSources().generic(), 3); saw.put("finished", !m[1].isAlive()); }
                        if (n == 130) { saw.put("up", m[0].isAlive() && m[0].mark() == 1 && m[0].doing() == 0); m[0].invulnerableTime = 0; m[0].hurtServer(level, level.damageSources().generic(), 100); saw.put("dead", !m[0].isAlive()); } },
                    () -> "heaps " + saw.get("heaps") + ", finished " + saw.get("finished") + ", up " + saw.get("up") + ", then dead " + saw.get("dead"), () -> List.of("heaps", "finished", "up", "dead").stream().allMatch(k -> Boolean.TRUE.equals(saw.get(k))));
        }
        {
            Foe[] m = new Foe[1]; Dummy[] d = new Dummy[1];
            pen("embody sinks and comes up behind", q -> { m[0] = put("embody", 0.5, 100, q.z + 9); d[0] = player(0.5, q.z); },
                    n -> { if (m[0].doing() == 3 && m[0].act().age < 4) saw.putIfAbsent("behind", m[0].getZ() < d[0].getZ()); if (m[0].doing() == 0 && m[0].tickCount % 60 == 0) m[0].setPos(0.5, 100, q(15) + 9); },
                    () -> did(m[0]) + ", behind " + saw.get("behind") + ", health " + d[0].least, () -> Boolean.TRUE.equals(saw.get("behind")) && d[0].least < 20);
        }
        {
            Foe[] m = new Foe[1]; Dummy[] d = new Dummy[1]; Entity[] s = new Entity[1]; double[] top = {-999};
            pen("serpent leaves a strider's friend be, then leaps", q -> { fill(-26, 93, q.z - 26, 26, 99, q.z + 26, Blocks.STONE.defaultBlockState()); fill(-25, 94, q.z - 25, 25, 99, q.z + 25, Blocks.LAVA.defaultBlockState()); fill(0, 94, q.z, 0, 99, q.z, Blocks.STONE.defaultBlockState());
                        m[0] = put("serpent", 12, 97, q.z); d[0] = player(0.5, q.z); s[0] = EntityTypes.STRIDER.create(level, EntitySpawnReason.COMMAND); s[0].snapTo(3, 100, q.z, 0, 0); ((Mob) s[0]).setNoAi(true); level.addFreshEntity(s[0]); },
                    n -> { top[0] = Math.max(top[0], m[0].getY()); if (n == 400) { saw.put("friend", did(m[0])); s[0].discard(); } },
                    () -> "by a strider " + saw.get("friend") + ", then " + did(m[0]) + ", highest " + top[0] + ", health " + d[0].least + ", alive " + m[0].isAlive(), () -> "0".equals(saw.get("friend")) && did(m[0]).contains("12") && top[0] > 99 && d[0].least < 20 && m[0].isAlive());
        }
        {
            Beast[] m = new Beast[2]; Dummy[] d = new Dummy[1];
            pen("stampede runs where its rider looks and stops at the edge", q -> { m[0] = put("stampede", 0.5, 100, q.z - 12); m[1] = put("stampede", 4, 100, q.z - 12); d[0] = player(0.5, q.z - 12); },
                    n -> { if (n == 10) { give(m[0], d[0], null); saw.put("on", d[0].getVehicle() == m[0]); d[0].setYRot(0); d[0].setYHeadRot(0); } if (n == 200) { saw.put("went", m[0].getZ() - q(17) + 12); saw.put("herd", m[1].getZ() - q(17) + 12); saw.put("y", m[0].getY()); d[0].stopRiding(); d[0].setPos(0.5, 100, q(17)); } },
                    () -> "on " + saw.get("on") + ", went " + saw.get("went") + ", the other " + saw.get("herd") + ", at y " + saw.get("y"), () -> Boolean.TRUE.equals(saw.get("on")) && (double) saw.get("went") > 15 && (double) saw.get("y") > 99);
        }
        {
            Beast[] m = new Beast[2]; Dummy[] d = new Dummy[1]; Mob[] z = new Mob[1];
            pen("roller's spikes, and a friend that bowls", q -> { m[0] = put("roller", 3, 100, q.z); m[1] = put("roller", -8, 100, q.z); d[0] = player(0.5, q.z); },
                    n -> { if (n == 10) { for (int i = 0; i < 2; i++) { d[0].invulnerableTime = m[1].invulnerableTime = 0; m[1].hurtServer(level, level.damageSources().playerAttack(d[0]), 2); } saw.put("spikes", d[0].getHealth()); m[1].discard(); for (int i = 0; i < 40 && !m[0].isTame(); i++) give(m[0], d[0], Items.POINTED_DRIPSTONE); }
                        if (n == 40) { z[0] = EntityTypes.HUSK.create(level, EntitySpawnReason.COMMAND); z[0].snapTo(8, 100, q(18) + 0.5, 0, 0); z[0].setNoAi(true); level.addFreshEntity(z[0]); d[0].setLastHurtMob(z[0]); d[0].tickCount = 50; } },
                    () -> "spiked to " + saw.get("spikes") + ", tame " + m[0].isTame() + ", " + did(m[0]) + ", husk " + z[0].getHealth(), () -> (float) saw.get("spikes") < 20 && m[0].isTame() && z[0].getHealth() < 20);
        }
        {
            Beast[] m = new Beast[1]; Dummy[] d = new Dummy[1]; double[] top = {0};
            pen("warphopper shares its spring", q -> { m[0] = put("warphopper", 3, 100, q.z); d[0] = player(0.5, q.z); }, n -> { if (n == 20) give(m[0], d[0], Items.RED_MUSHROOM); top[0] = Math.max(top[0], m[0].getY()); },
                    () -> "jump " + d[0].hasEffect(MobEffects.JUMP_BOOST) + ", soft fall " + d[0].hasEffect(MobEffects.SLOW_FALLING) + ", sprang to " + top[0], () -> d[0].hasEffect(MobEffects.JUMP_BOOST) && d[0].hasEffect(MobEffects.SLOW_FALLING) && top[0] > 103);
        }
        {
            Beast[] m = new Beast[1]; Dummy[] d = new Dummy[1];
            pen("spectre tows, and the lead comes back", q -> { m[0] = put("spectre", 2, 103, q.z); d[0] = player(0.5, q.z); },
                    n -> { if (n == 5) { give(m[0], d[0], Items.LEAD); saw.put("left", d[0].getMainHandItem().getCount()); saw.put("from", m[0].position()); d[0].setYHeadRot(-90); } if (n == 12) { saw.put("tow", d[0].getVehicle() == m[0]); } if (n == 40) { saw.put("flew", m[0].position().distanceTo((Vec3) saw.get("from"))); d[0].stopRiding(); saw.put("back", d[0].getMainHandItem().getCount() + count(q(20), Items.LEAD)); } },
                    () -> "towed " + saw.get("tow") + ", went " + saw.get("flew") + ", leads " + saw.get("left") + " then " + saw.get("back"), () -> Boolean.TRUE.equals(saw.get("tow")) && (double) saw.get("flew") > 3 && (int) saw.get("left") == 15 && (int) saw.get("back") == 16);
        }
        {
            // a strider with its rider comes into the path of a serpent already in the air
            Foe[] m = new Foe[1]; Dummy[] d = new Dummy[2]; Mob[] s = new Mob[1];
            pen("serpent in the air spares a strider and its rider", q -> { fill(-26, 93, q.z - 26, 26, 99, q.z + 26, Blocks.STONE.defaultBlockState()); fill(-25, 94, q.z - 25, 25, 99, q.z + 25, Blocks.LAVA.defaultBlockState()); fill(0, 94, q.z, 0, 99, q.z, Blocks.STONE.defaultBlockState());
                        m[0] = put("serpent", 12, 97, q.z); d[0] = player(0.5, q.z); d[1] = player(20, q.z + 20); d[1].setGameMode(GameType.CREATIVE); },
                    n -> { if (s[0] == null && m[0].doing() == 2) { s[0] = EntityTypes.STRIDER.create(level, EntitySpawnReason.COMMAND); s[0].snapTo(0.5, 100, q(21) + 0.5, 0, 0); s[0].setNoAi(true); level.addFreshEntity(s[0]); d[1].setGameMode(GameType.SURVIVAL); saw.put("rides", d[1].startRiding(s[0], true, true)); saw.put("air", n); d[0].discard(); }
                        if (s[0] != null) saw.merge("close", (double) m[0].distanceTo(s[0]), (x, y) -> Math.min((double) x, (double) y)); },
                    () -> "rides " + saw.get("rides") + ", passed within " + saw.get("close") + ", rider " + d[1].least + ", strider " + s[0].getHealth() + " of " + s[0].getMaxHealth(), () -> Boolean.TRUE.equals(saw.get("rides")) && (double) saw.get("close") < 2 && d[1].least == 20 && s[0].getHealth() == s[0].getMaxHealth());
        }
        {
            DropBear[] m = new DropBear[1]; Dummy[] d = new Dummy[1]; Mob[] s = new Mob[1];
            pen("dropbear leaves a strider's rider be, then falls on one who got off", q -> { fill(-14, 112, q.z - 14, 14, 112, q.z + 14, Blocks.NETHERRACK.defaultBlockState()); m[0] = new DropBear(Netherlife.DROPBEAR, level); m[0].snapTo(3, 112 - 1.31, q.z + 0.5, 0, 0); m[0].setPersistenceRequired(); level.addFreshEntity(m[0]); m[0].finalizeSpawn(level, level.getCurrentDifficultyAt(m[0].blockPosition()), EntitySpawnReason.COMMAND, null);
                        s[0] = EntityTypes.STRIDER.create(level, EntitySpawnReason.COMMAND); s[0].snapTo(0.5, 100, q.z + 0.5, 0, 0); s[0].setNoAi(true); level.addFreshEntity(s[0]); d[0] = player(0.5, q.z); d[0].startRiding(s[0], true, true); },
                    n -> { if (n == 500) { saw.put("up", m[0].doing() == DropBear.HANG); saw.put("rider", d[0].least); d[0].stopRiding(); d[0].setPos(1.5, 100, q(22) + 0.5); } },
                    () -> "still up " + saw.get("up") + ", rider " + saw.get("rider") + ", on foot " + d[0].least + ", strider " + s[0].getHealth() + " of " + s[0].getMaxHealth(), () -> Boolean.TRUE.equals(saw.get("up")) && (float) saw.get("rider") == 20 && d[0].least < 20 && s[0].getHealth() == s[0].getMaxHealth());
        }
    }
    protected int end() { return END; }
    protected static int q(int pen) { return pen * 64; }

    @Override
    public void onInitialize() {
        pens();
        int end = Integer.getInteger("regions.end", end());
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            // -Dregions.nether=true: in the Nether, on ground cleared for it. For the whole pack, whose overworld is the real Earth and never flat
            boolean nether = Boolean.getBoolean("regions.nether");
            level = nether ? server.getLevel(net.minecraft.world.level.Level.NETHER) : server.overworld();
            t++;
            if (t == 5) {
                server.setDifficulty(Difficulty.NORMAL, true);
                List<String> c = new ArrayList<>(List.of("gamerule spawn_mobs false", "tick rate 400"));
                for (Pen p : pens) c.add((nether ? "execute in the_nether run " : "") + "forceload add -32 " + (p.z - 32) + " 32 " + (p.z + 31));
                for (String s : c) server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), s);
            }
            if (t == 59 && nether) for (Pen p : pens) fill(-32, 84, p.z - 32, 32, 131, p.z + 31, Blocks.AIR.defaultBlockState());
            if (t == 60) for (Pen p : pens) { if (!p.name.startsWith("serpent")) fill(-16, 99, p.z - 16, 16, 99, p.z + 16, Blocks.STONE.defaultBlockState()); p.setUp.accept(p); }
            if (t <= 60) return;
            for (Dummy p : players) { p.invulnerableTime = 0; p.least = Math.min(p.least, p.getHealth()); p.setHealth(p.keep); }
            acts.forEach((m, s) -> { if (!(m instanceof Acting a)) return; String d = "" + a.doing(); if (!s.toString().endsWith(d)) s.append(d); });
            for (Pen p : pens) p.each.accept(t - 60);
            if (t < end + 60) return;
            boolean all = true;
            for (Pen p : pens) { boolean good = false; Object seen; try { seen = p.seen.get(); good = p.good.getAsBoolean(); } catch (RuntimeException e) { seen = e; } all &= good; System.out.println("[trial] " + p.name + ": " + seen + (good ? " ok" : " WRONG")); }
            System.out.println("[trial] RESULT " + (all ? "PASS" : "FAIL"));
            server.halt(false);
        });
    }
}
