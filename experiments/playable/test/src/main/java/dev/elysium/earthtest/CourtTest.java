package dev.elysium.earthtest;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * The hidden rooms of a sunken court: -Dearthtest.court=x,z names one (-Delysium.earth.courts=x,z,seed puts one there), and
 * every chest and barrel in it is opened by hand to see that it fills.
 */
public final class CourtTest extends GearTest {
    private static final String PLACE = System.getProperty("earthtest.court");
    private static final int REACH = 112, DEEP = 128;

    @Override boolean wanted() { return PLACE != null; }

    /** Chests and barrels in the cubes loaded round a place. */
    private List<BlockPos> boxes(BlockPos centre) {
        return on(() -> {
            List<BlockPos> found = new ArrayList<>();
            cubes().cubes().forEach(cube -> cube.blockEntities().forEach((pos, entity) -> {
                String id = id(entity.getBlockState().getBlock());
                if ((id.endsWith("chest") || id.endsWith("barrel")) && Math.abs(pos.getX() - centre.getX()) <= REACH && Math.abs(pos.getZ() - centre.getZ()) <= REACH) found.add(pos.immutable());
            }));
            return found;
        });
    }

    @Override void play() {
        String[] at = PLACE.split(",");
        int x = Integer.parseInt(at[0].trim()), z = Integer.parseInt(at[1].trim());
        player = join("Tester");
        run("gamemode spectator");
        section("a court's hidden rooms", () -> {
            java.util.Set<BlockPos> all = new java.util.LinkedHashSet<>();
            BlockPos middle = ground(x, z);
            for (int dy = 0; dy <= DEEP; dy += 48) for (int dx = -64; dx <= 64; dx += 64) for (int dz = -64; dz <= 64; dz += 64) {
                BlockPos stop = middle.offset(dx, dy - 24, dz);
                goTo(stop);
                until(400, () -> cubes().readyAround(stop));
                all.addAll(boxes(middle));
            }
            check("there are chests or barrels", !all.isEmpty(), all.size() + " round " + middle.toShortString());
            Map<String, int[]> kinds = new TreeMap<>();
            for (BlockPos box : all) {
                goTo(box);
                until(400, () -> cubes().readyAround(box) && level().isPositionEntityTicking(box));
                String table = on(() -> { BlockEntity entity = level().getBlockEntity(box); return entity == null ? "nothing" : entity.saveWithoutMetadata(level().registryAccess()).toString().replaceAll(".*chests/court/([a-z_]+).*", "$1"); });
                String kind = id(at(box).getBlock()) + " " + (table.length() > 20 ? "without a court table" : table);
                run("gamemode survival");
                useOn(box);
                ticks(3);
                int items = on(() -> player.containerMenu == player.inventoryMenu ? -1 : (int) player.containerMenu.slots.stream().limit(27).filter(s -> s.hasItem()).count());
                on(() -> { player.closeContainer(); return null; });
                run("gamemode spectator");
                int[] sum = kinds.computeIfAbsent(kind, k -> new int[4]);
                sum[0]++;
                if (items < 0) sum[1]++; else if (items == 0) sum[2]++; else sum[3] += items;
            }
            kinds.forEach((kind, n) -> check(kind + " opens filled", n[1] == 0 && n[2] < n[0], n[0] + " of them: " + n[1] + " did not open, " + n[2] + " empty, " + n[3] + " stacks in the others"));
        });
    }
}
