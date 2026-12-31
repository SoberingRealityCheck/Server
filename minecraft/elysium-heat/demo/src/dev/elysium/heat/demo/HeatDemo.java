package dev.elysium.heat.demo;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * A practice shore for the lava heat, never in the pack. In a new world it looks near -Dheatdemo.at=x,z for a shore with a
 * wide lava crossing, puts a chest, a ladder tower and a light on the far side there, and remembers it in heat_demo.txt.
 * Everyone who joins starts there, and a saddled strider is always waiting.
 */
public final class HeatDemo implements ModInitializer {
    private static final int LIGHT = 9;
    private BlockPos start, lava, over;
    private float yaw;
    private int ticks;

    @Override
    public void onInitialize() {
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
        ServerPlayerEvents.AFTER_RESPAWN.register((old, p, alive) -> { if (!alive) say(p, "You're back at the shore, with everything you had."); });
    }

    private void tick(MinecraftServer server) {
        if (server.getPlayerList().getPlayers().isEmpty() || ++ticks < 60 || ticks % 20 != 0) return;
        ServerLevel level = server.getLevel(Level.NETHER);
        Path note = server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).resolve("heat_demo.txt");
        try {
            if (start == null && Files.exists(note)) {
                String[] n = Files.readString(note).trim().split(" ");
                start = at(n, 0); lava = at(n, 3); over = at(n, 6); yaw = Float.parseFloat(n[9]);
            } else if (start == null) {
                if (!build(server, level)) { log("FAIL no shore here"); ticks = Integer.MIN_VALUE; return; }
                Files.writeString(note, text(start) + " " + text(lava) + " " + text(over) + " " + yaw);
            }
        } catch (IOException e) { throw new java.io.UncheckedIOException(e); }
        for (ServerPlayer p : List.copyOf(server.getPlayerList().getPlayers())) {
            if (!p.entityTags().contains("heat_demo")) welcome(server, p);
            // a strider wanders off or is left on the far side: send a new one when somebody stands at the shore without one
            if (p.level() == level && !p.isPassenger() && p.blockPosition().closerThan(start, 12)
                    && level.getEntities(EntityTypes.STRIDER, new AABB(start).inflate(20), s -> s.isAlive() && s.isSaddled()).isEmpty())
                run(server, "execute in minecraft:the_nether run summon strider " + text(lava.above()) + " {PersistenceRequired:1b,equipment:{saddle:{id:\"minecraft:saddle\",count:1}},drop_chances:{saddle:0f}}");
        }
    }

    private void welcome(MinecraftServer server, ServerPlayer p) {
        String who = p.getScoreboardName();
        run(server, "gamemode survival " + who + ";execute in minecraft:the_nether run tp " + who + " " + start.getX() + ".5 " + start.getY() + " " + start.getZ() + ".5 " + yaw + " 5"
                + ";execute in minecraft:the_nether run spawnpoint " + who + " " + text(start) + ";tag " + who + " add heat_demo");
        say(p, "Lava heat practice. The light far across the lava is " + Math.round(Math.sqrt(start.distSqr(over))) + " blocks away.");
        say(p, "In the chest: gold armor, a warped fungus on a stick for the strider, a glider for the tower, and melon sorbet.");
        say(p, "Try it bare first. You keep your things if you die.");
    }

    private boolean build(MinecraftServer server, ServerLevel level) {
        String[] c = System.getProperty("heatdemo.at", "10235,-4609").split(",");
        int x0 = Integer.parseInt(c[0]), z0 = Integer.parseInt(c[1]);
        double best = 0;
        for (int dx = -120; dx <= 120; dx += 3) for (int dz = -120; dz <= 120; dz += 3) {
            BlockPos s = ground(level, x0 + dx, z0 + dz);
            if (s == null || !roomy(level, s)) continue;
            for (int k = 0; k < 16; k++) {
                double a = Math.PI * k / 8, cos = Math.cos(a), sin = Math.sin(a);
                int near = 0, far = 0, open = 0;
                for (int r = 2; r <= 260; r++) {
                    int x = s.getX() + (int) Math.round(r * cos), z = s.getZ() + (int) Math.round(r * sin);
                    boolean hot = hot(level, x, s.getY() + 1, z);
                    if (hot && near == 0) { near = r; if (r > 6) break; }
                    else if (!hot && near > 0) { far = r; break; }
                    // open lava on both sides too, or the ride stays cool
                    if (hot && hot(level, x + (int) (22 * sin), s.getY() + 1, z - (int) (22 * cos)) && hot(level, x - (int) (22 * sin), s.getY() + 1, z + (int) (22 * cos))) open++;
                }
                // a crossing that takes a while, but not all evening: 120 blocks of it properly hot is enough
                double score = far == 0 ? 0 : 1 + Math.min(open, 120) - Math.max(0, far - near - 200);
                if (far - near < 60 || score <= best) continue;
                BlockPos end = ground(level, s.getX() + (int) Math.round((far + 3) * cos), s.getZ() + (int) Math.round((far + 3) * sin));
                if (end == null) continue;
                int lx = s.getX() + (int) Math.round((near + 1) * cos), lz = s.getZ() + (int) Math.round((near + 1) * sin), ly = s.getY() + 1;
                while (level.getBlockState(new BlockPos(lx, ly, lz)).isAir()) ly--;
                score -= 12 * Math.max(0, s.getY() - ly - 2); // a shore, not a cliff
                if (score <= best) continue;
                best = score; start = s; over = end; lava = new BlockPos(lx, ly, lz);
                yaw = (float) Math.toDegrees(Math.atan2(-cos, sin));
            }
        }
        if (best == 0) return false;
        log("start " + text(start) + ", lava " + text(lava) + ", far side " + text(over) + ", " + Math.round(Math.sqrt(start.distSqr(over))) + " blocks");
        // the chest beside the start and the tower behind it, as seen by somebody who looks across
        double back = Math.toRadians(yaw);
        BlockPos chest = spot(level, start, -2, back, 2), tower = tower(level);
        run(server, "gamerule minecraft:keep_inventory true;gamerule minecraft:spawn_mobs false;difficulty normal");
        in(server, "setblock " + text(chest) + " chest");
        fill(server, level, chest);
        int height = 0;
        while (height < 26 && level.getBlockState(tower.above(height + 5)).isAir()) height++;
        for (int y = 0; y < height; y++) { in(server, "setblock " + text(tower.above(y)) + " polished_basalt"); in(server, "setblock " + text(tower.above(y).north()) + " ladder[facing=north]"); }
        for (int y = -1; y > -8 && !level.getBlockState(tower.above(y)).blocksMotion(); y--) in(server, "setblock " + text(tower.above(y)) + " polished_basalt");
        for (int[] d : new int[][] {{0, 0}, {1, 0}, {-1, 0}, {0, 1}}) in(server, "setblock " + text(tower.offset(d[0], height, d[1])) + " crimson_planks");
        for (int y = 0; y < LIGHT; y++) in(server, "setblock " + text(over.above(y)) + (y < LIGHT - 3 ? " polished_basalt" : " shroomlight"));
        log("tower " + height + " high at " + text(tower) + ", chest " + text(chest));
        return true;
    }

    /** Where a ladder can go highest, not in the way. */
    private BlockPos tower(ServerLevel level) {
        BlockPos best = start; int high = -1;
        for (int dx = -14; dx <= 14; dx++) for (int dz = -14; dz <= 14; dz++) {
            BlockPos g = ground(level, start.getX() + dx, start.getZ() + dz);
            if (g == null || Math.abs(g.getY() - start.getY()) > 6 || dx * dx + dz * dz < 16) continue;
            int h = 0;
            while (h < 26 && level.getBlockState(g.above(h + 5)).isAir()) h++;
            if (h > high) { high = h; best = g; }
        }
        return best;
    }

    private static BlockPos spot(ServerLevel level, BlockPos from, int ahead, double yaw, int side) {
        int x = from.getX() + (int) Math.round(-Math.sin(yaw) * ahead + Math.cos(yaw) * side), z = from.getZ() + (int) Math.round(Math.cos(yaw) * ahead + Math.sin(yaw) * side);
        BlockPos g = ground(level, x, z);
        return g != null && Math.abs(g.getY() - from.getY()) < 6 ? g : new BlockPos(x, from.getY(), z);
    }

    private void fill(MinecraftServer server, ServerLevel level, BlockPos chest) {
        Container box = (Container) level.getBlockEntity(chest);
        int slot = 0;
        for (String piece : List.of("helmet", "chestplate", "leggings", "boots")) box.setItem(slot++, matcha(server, "golden_" + piece));
        in(server, "item replace block " + text(chest) + " container.5 with warped_fungus_on_a_stick");
        in(server, "item replace block " + text(chest) + " container.6 with reliable_gliders:glider");
        for (int i = 0; i < 3; i++) in(server, "loot insert " + text(chest) + " loot matcha:food/matcha/melon_sorbet");
        StringBuilder held = new StringBuilder();
        for (int i = 0; i < box.getContainerSize(); i++) if (!box.getItem(i).isEmpty()) held.append(box.getItem(i).getCount()).append(' ').append(box.getItem(i).getHoverName().getString()).append(", ");
        log("chest holds " + held);
    }

    /** The gold armor as Matcha's own recipe makes it. */
    private static ItemStack matcha(MinecraftServer server, String item) {
        try (var in = server.getResourceManager().getResourceOrThrow(Identifier.fromNamespaceAndPath("matcha", "recipe/crafting/" + item + ".json")).openAsReader()) {
            return ItemStackTemplate.CODEC.parse(server.registryAccess().createSerializationContext(JsonOps.INSTANCE), JsonParser.parseReader(in).getAsJsonObject().get("result")).getOrThrow().create();
        } catch (IOException e) { throw new java.io.UncheckedIOException(e); }
    }

    /** The lowest place to stand on, up to 30 blocks above the lava. */
    private static BlockPos ground(ServerLevel level, int x, int z) {
        level.getChunk(x >> 4, z >> 4);
        for (int y = 28; y < 62; y++) {
            BlockPos p = new BlockPos(x, y, z);
            if (level.getBlockState(p.below()).isFaceSturdy(level, p.below(), net.minecraft.core.Direction.UP) && level.getBlockState(p).isAir() && level.getBlockState(p.above()).isAir() && level.getBlockState(p.above(2)).isAir()) return p;
        }
        return null;
    }

    private static boolean roomy(ServerLevel level, BlockPos s) {
        for (int y = 3; y < 14; y++) if (!level.getBlockState(s.above(y)).isAir()) return false;
        int solid = 0;
        for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) {
            BlockPos g = ground(level, s.getX() + dx, s.getZ() + dz);
            if (g != null && Math.abs(g.getY() - s.getY()) <= 1) solid++;
        }
        return solid >= 18;
    }

    private static boolean hot(ServerLevel level, int x, int y, int z) {
        level.getChunk(x >> 4, z >> 4);
        for (BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, y, z); p.getY() > level.getMinY(); p.move(0, -1, 0)) {
            BlockState b = level.getBlockState(p);
            if (!b.getFluidState().isEmpty()) return b.getFluidState().is(FluidTags.LAVA);
            if (b.blocksMotion()) return false;
        }
        return false;
    }

    private static BlockPos at(String[] n, int i) { return new BlockPos(Integer.parseInt(n[i]), Integer.parseInt(n[i + 1]), Integer.parseInt(n[i + 2])); }
    private static String text(BlockPos p) { return p.getX() + " " + p.getY() + " " + p.getZ(); }
    private static void say(ServerPlayer p, String line) { p.sendSystemMessage(Component.literal(line).withStyle(ChatFormatting.GOLD)); }
    private static void in(MinecraftServer server, String command) { run(server, "execute in minecraft:the_nether run " + command); }

    private static void run(MinecraftServer server, String commands) {
        for (String c : commands.split(";")) server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), c);
    }

    private static void log(String line) { System.out.println("[heatdemo] " + line); }
}
