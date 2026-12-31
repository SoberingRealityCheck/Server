package dev.elysium.earthtest;

import dev.elysium.atlas.flora.Ground;
import dev.elysium.earth.gen.Buried;
import dev.elysium.earth.gen.EarthGenerator;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;

/**
 * What lies in the ground to be brushed out: -Dearthtest.dig=x,z,reach[,most];... goes to places, uncovers up to so many
 * finds of each kind there (all of them if not said) and brushes them with a real brush. At a place with one whole buried
 * house a second player then does the same, and the first player's sherds must make the house's pot.
 */
public final class DigTest extends SurvivalTest {
    private static final String PLACE = System.getProperty("earthtest.dig");

    @Override boolean wanted() { return PLACE != null; }

    /** Stands over a block, looks down and brushes until something comes out: what it was, or nothing after 8 seconds. */
    private String brush(ServerPlayer who, BlockPos p) {
        ItemStack brush = new ItemStack(Items.BRUSH);
        on(() -> {
            for (ItemEntity e : level().getEntitiesOfClass(ItemEntity.class, new AABB(p).inflate(6))) e.discard();
            who.teleportTo(level(), p.getX() + 0.5, p.getY() + 1, p.getZ() + 0.5, java.util.Set.of(), 0, 90, true);
            who.getInventory().clearContent();      // a find lands at the feet and is picked up at once
            who.setItemInHand(InteractionHand.MAIN_HAND, brush);
            return null;
        });
        ticks(2);
        for (int t = 0; t < 160; t++) {
            int left = 200 - t % 200;
            String out = on(() -> {
                who.setXRot(90);
                who.startUsingItem(InteractionHand.MAIN_HAND);
                brush.getItem().onUseTick(level(), who, brush, left);
                for (ItemEntity e : level().getEntitiesOfClass(ItemEntity.class, new AABB(p).inflate(4))) e.playerTouch(who);
                for (int i = 0; i < who.getInventory().getContainerSize(); i++) {
                    ItemStack s = who.getInventory().getItem(i);
                    if (!s.isEmpty() && !s.is(Items.BRUSH)) return BuiltInRegistries.ITEM.getKey(s.getItem()).toString();
                }
                return null;
            });
            if (out != null) return out;
            ticks(1);
        }
        return "nothing";
    }

    /** Gravel, as vanilla or Lootr has it, on something firm. */
    private String lies(BlockPos p) {
        return on(() -> BuiltInRegistries.BLOCK.getKey(level().getBlockState(p).getBlock()) + (level().getBlockState(p.below()).isSolidRender() ? "" : " over nothing"));
    }

    private void uncover(BlockPos p) {
        goTo(p.above(12));
        until(400, () -> cubes().readyAround(p) && level().isPositionEntityTicking(p));
        ticks(10);
        on(() -> { for (BlockPos q : BlockPos.betweenClosed(p.offset(-1, 1, -1), p.offset(1, 3, 1))) level().setBlock(q, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2); return null; });
    }

    @Override void play() {
        player = join("Digger");
        run("gamemode creative");
        for (String place : PLACE.split(";")) place(place.trim().split(","));
    }

    private void place(String[] at) {
        int x = Integer.parseInt(at[0]), z = Integer.parseInt(at[1]), reach = at.length > 2 ? Integer.parseInt(at[2]) : 4, most = at.length > 3 ? Integer.parseInt(at[3]) : 99;
        section("what lies buried about " + x + " " + z, () -> {
            List<Buried> finds = new ArrayList<>();
            for (int tries = 0; tries < 300 && finds.isEmpty(); tries++) {
                try { finds.addAll(((EarthGenerator) Ground.LEVELS.get(level())).buried(x, z, reach)); if (finds.isEmpty()) break; } catch (RuntimeException later) { ticks(20); }
            }
            java.util.Map<String, Integer> kinds = new java.util.TreeMap<>(), tried = new java.util.HashMap<>();
            for (Buried f : finds) kinds.merge(kind(f), 1, Integer::sum);
            check("there are finds", !finds.isEmpty(), kinds.toString());
            finds.removeIf(f -> tried.merge(kind(f), 1, Integer::sum) > most);
            List<String> got = new ArrayList<>(), again = new ArrayList<>(), lie = new ArrayList<>();
            TreeSet<String> sherds = new TreeSet<>(), wanted = new TreeSet<>();
            for (Buried f : finds) {
                BlockPos p = new BlockPos(f.x(), f.y(), f.z());
                uncover(p);
                lie.add(lies(p));
                if (f.table().startsWith("sherd/")) wanted.add("minecraft:" + f.table().substring(6) + "_pottery_sherd");
                String one = brush(player, p);
                got.add(f.table() + " " + p.toShortString() + "=" + one);
                if (one.endsWith("_sherd")) sherds.add(one);
            }
            check("every find lies in the world as loose gravel on firm ground", lie.stream().allMatch(k -> k.endsWith(":suspicious_gravel")), new TreeSet<>(lie).toString());
            check("every find comes out", got.stream().noneMatch(g -> g.endsWith("=nothing")), got.toString());
            if (most < 99 || !kinds.keySet().equals(java.util.Set.of("house"))) return;
            check("the sherds make the pot", wanted.size() == 4 && sherds.equals(wanted), sherds.toString());
            // The pump answers for one player at a time, so the second comes once the first is done.
            player = null;
            player = join("Friend");
            for (Buried f : finds) {
                BlockPos p = new BlockPos(f.x(), f.y(), f.z());
                uncover(p);
                again.add(brush(player, p));
            }
            check("a second player finds their own", again.stream().noneMatch("nothing"::equals), again.toString());
        });
    }

    /** What sort of place a find lies in. */
    private static String kind(Buried f) {
        String of = f.table().contains("/") ? f.table().substring(0, f.table().indexOf('/')) : f.table();
        return switch (of) { case "sherd", "burnt", "left", "stayed", "old_world", "grave" -> "house"; case "town", "castle" -> of + f.table().substring(f.table().lastIndexOf('/')); default -> of; };
    }
}
