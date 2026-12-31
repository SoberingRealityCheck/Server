package dev.elysium.earthtest;

import dev.elysium.atlas.flora.Ground;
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
 * Buried houses: -Dearthtest.dig=x,z names one that -Delysium.earth.digs puts there. Every find is uncovered and brushed
 * with a real brush, by one player and then by a second, and the first player's sherds must make the house's pot.
 */
public final class DigTest extends SurvivalTest {
    private static final String PLACE = System.getProperty("earthtest.dig");

    @Override boolean wanted() { return PLACE != null; }

    private String name(BlockPos p) { return on(() -> BuiltInRegistries.BLOCK.getKey(level().getBlockState(p).getBlock()).toString()); }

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

    @Override void play() {
        String[] at = PLACE.split(",");
        int x = Integer.parseInt(at[0].trim()), z = Integer.parseInt(at[1].trim());
        player = join("Digger");
        run("gamemode creative");
        section("a buried house", () -> {
            List<String> finds = new ArrayList<>();
            for (int tries = 0; tries < 90 && finds.isEmpty(); tries++) {
                try { finds.addAll(((EarthGenerator) Ground.LEVELS.get(level())).digs().finds(x, z, 4)); } catch (RuntimeException later) { ticks(20); }
            }
            check("there are finds", !finds.isEmpty(), finds.size() + "");
            ServerPlayer first = player;
            List<String> got = new ArrayList<>(), again = new ArrayList<>(), kinds = new ArrayList<>();
            TreeSet<String> sherds = new TreeSet<>(), wanted = new TreeSet<>();
            for (String find : finds) {
                String[] f = find.split(" ");
                BlockPos p = new BlockPos(Integer.parseInt(f[0]), Integer.parseInt(f[1]), Integer.parseInt(f[2]));
                goTo(p.above(12));
                until(400, () -> cubes().readyAround(p) && level().isPositionEntityTicking(p));
                ticks(40);
                kinds.add(name(p));
                on(() -> { for (BlockPos q : BlockPos.betweenClosed(p.offset(-1, 1, -1), p.offset(1, 3, 1))) level().setBlock(q, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2); return null; });
                if (f[3].startsWith("sherd/")) wanted.add("minecraft:" + f[3].substring(6) + "_pottery_sherd");
                String one = brush(first, p);
                got.add(f[3] + "=" + one);
                if (one.endsWith("_sherd")) sherds.add(one);
            }
            // The pump answers for one player at a time, so the second comes once the first is done.
            player = null;
            player = join("Friend");
            for (String find : finds) {
                String[] f = find.split(" ");
                BlockPos p = new BlockPos(Integer.parseInt(f[0]), Integer.parseInt(f[1]), Integer.parseInt(f[2]));
                goTo(p.above(1));
                until(400, () -> level().isPositionEntityTicking(p));
                again.add(name(p) + "=" + brush(player, p));
            }
            check("every find is brushable in the world", kinds.stream().allMatch(k -> k.endsWith(":suspicious_gravel")), new TreeSet<>(kinds).toString());
            check("every find comes out", got.stream().noneMatch(g -> g.endsWith("=nothing")), got.toString());
            check("the sherds make the pot", wanted.size() == 4 && sherds.equals(wanted), sherds.toString());
            check("a second player finds their own", again.stream().noneMatch(g -> g.endsWith("=nothing")), again.toString());
        });
    }
}
