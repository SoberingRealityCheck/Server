import dev.elysium.robots.Machine;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.synth.SimplexNoise;

import java.util.*;

/** A practice ground for the ground machines: a terrace of buttons, each of which starts one fight, and a place that suits each machine, far from the others. */
public class Arena implements ModInitializer, ClientModInitializer {
    static final int FLOOR = -60, R = 50, HOME = 220;       // the grass of a flat world; the hollow's radius; how far south the terrace stands
    static final int DECK = FLOOR + 6;
    record Choice(String label, String color, String act, String... cast) {}
    /** A place away from the hollow: its middle, how far it reaches, where one starts, and what to say there. */
    record Site(int x, int z, int reach, double sx, double sz, float yaw, String hint) {}
    static final Map<String, Site> SITES = Map.of(
            "mast", new Site(-200, 0, 16, 0.5, 11.5, 180, "It leaves you alone until you climb or strike it. When it clenches and shrieks, step out on a platform: the slide leaves its core open. A copper ingot makes it a friend."),
            "lake", new Site(-200, 220, 50, 0.5, 36.5, 180, "It hears splashing and fast rowing; sneaking or keeping still gets past it. Strike its open throat, or lure its lunge into the shallows."),
            "garden", new Site(200, 0, 22, 0.5, 19.5, 180, "Offer it seeds or a sapling. Then break a flower. When it runs at you, step aside: the shears stick, and the tank on its back is its weak side."),
            "hall", new Site(200, 220, 34, -27.5, 0.5, -90, "Look up. Rings show where it will come down or swoop. Strike the lit hand it hangs by."),
            "round", new Site(0, -360, 112, 0.5, 97.5, 180, "Walk onto the lift that hangs under it. On deck: the desk by the mast takes a survey, and sneaking holds on when it shakes. The hatch in the middle calls the lift. You have a glider."));
    /** Each cast member: type, x, z, and a height if it doesn't start on the ground. The tower takes the sentinel onto its roof. */
    static final List<Choice> CHOICES = List.of(
            new Choice("Iron gear", "white", "iron"),
            new Choice("Walker", "gold", "fight", "walker 0 -26"),
            new Choice("Sentinel", "red", "fight", "sentinel tower"),
            new Choice("Walker + mites", "aqua", "fight", "walker 0 -26", "mite 4 -30", "mite -4 -30", "mite 7 -24"),
            new Choice("Those three\\nat once", "light_purple", "fight", "walker 0 -26", "sentinel tower", "mite 5 -30", "mite -5 -30"),
            new Choice("Watch: walker\\nagainst zombies", "green", "watch", "walker 0 -20", "zombie -6 12", "zombie 0 14", "zombie 6 12", "zombie 3 18"),
            new Choice("Mast climber", "yellow", "mast", "climber -198 0 16"),
            new Choice("Dredger", "dark_aqua", "lake", "dredger -200 206 3", "minecraft:oak_boat -197 252 4"),
            new Choice("Gardener", "green", "garden", "gardener 200 -3"),
            new Choice("Lineman", "gold", "hall", "lineman 210 220 1"),
            new Choice("Survey colossus", "aqua", "round", "colossus 0 -360 0"),
            new Choice("Diamond gear", "blue", "diamond"));
    private static final Map<BlockPos, Choice> BUTTONS = new HashMap<>();
    private static String gear = "iron";
    private static Choice now;
    private static int fresh;           // ticks until somebody who just joined is on the terrace
    private static long began;
    private static float hurt;
    private static BlockPos tower;
    private static final List<Runnable> LABELS = new ArrayList<>();
    private static final Set<BlockPos> BELLS = new HashSet<>();

    // ---- both sides ----

    @Override
    public void onInitialize() {
        ServerLifecycleEvents.SERVER_STARTED.register(Arena::build);
        ServerPlayConnectionEvents.JOIN.register((h, sender, server) -> fresh = 20);
        ServerPlayerEvents.AFTER_RESPAWN.register((old, p, alive) -> { clear(p.level()); home(p); gear(p); });
        ServerLivingEntityEvents.AFTER_DAMAGE.register((e, source, base, taken, blocked) -> { if (e instanceof ServerPlayer) hurt += taken; });
        UseBlockCallback.EVENT.register((p, level, hand, hit) -> {
            if (!(p instanceof ServerPlayer who)) return InteractionResult.PASS;
            if (BELLS.contains(hit.getBlockPos())) { clear(who.level()); home(who); gear(who); return InteractionResult.PASS; }
            Choice c = BUTTONS.get(hit.getBlockPos());
            if (c != null) who.level().getServer().execute(() -> choose(who, c));
            return InteractionResult.PASS;
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (fresh > 0 && --fresh == 0) for (ServerPlayer p : server.getPlayerList().getPlayers()) { clear(p.level()); home(p); gear(p); relabel(server); }
            if (now == null || server.getTickCount() % 10 != 0 || server.overworld().getGameTime() < began + 20) return;
            if (!machines(server.overworld()).isEmpty()) return;
            run(server, "title @a subtitle {text:\"" + (server.overworld().getGameTime() - began) / 20 + " seconds, " + Math.round(hurt) + " damage taken\",color:\"gray\"}");
            run(server, "title @a title {text:\"" + now.label.replace("\\n", " ") + ": done\",color:\"" + now.color + "\"}");
            run(server, "tellraw @a {text:\"Ring the bell where you came in to go back to the terrace.\",color:\"gray\"}");
            now = null;
        });
    }

    /** Signs are put up anew once somebody is in, for those of an older version are only there to be taken down when their ground has loaded. */
    static void relabel(MinecraftServer server) {
        run(server, "kill @e[type=text_display]");
        LABELS.forEach(Runnable::run);
    }

    static List<Machine> machines(ServerLevel level) {
        List<Machine> all = new ArrayList<>();
        for (Entity e : level.getAllEntities()) if (e instanceof Machine m && m.isAlive()) all.add(m);
        return all;
    }

    static void run(MinecraftServer s, String command) { s.getCommands().performPrefixedCommand(s.createCommandSourceStack().withSuppressedOutput(), command); }

    static void clear(ServerLevel level) {
        now = null;
        run(level.getServer(), "kill @e[type=!player,type=!text_display]");
        run(level.getServer(), "kill @e[type=item]");
    }

    static void home(ServerPlayer p) {
        p.setGameMode(GameType.SURVIVAL);
        run(p.level().getServer(), "tp @a 0.5 " + (DECK + 1) + " " + (HOME + 1.5) + " 180 5");
    }

    static void gear(ServerPlayer p) {
        var s = p.level().getServer();
        String m = gear, prot = gear.equals("iron") ? "" : "[enchantments={protection:3}]";
        run(s, "clear @a");
        run(s, "effect clear @a");
        run(s, "scoreboard players set @a Hearts 20");              // Matcha takes hearts for dying; not here
        run(s, "attribute @a[limit=1] minecraft:max_health base set 20");
        for (String[] a : new String[][]{{"head", "helmet"}, {"chest", "chestplate"}, {"legs", "leggings"}, {"feet", "boots"}}) run(s, "item replace entity @a armor." + a[0] + " with minecraft:" + m + "_" + a[1] + prot);
        run(s, "item replace entity @a weapon.offhand with minecraft:shield");
        for (String i : List.of(m + "_sword" + (gear.equals("iron") ? "" : "[enchantments={sharpness:3}]"), "bow[enchantments={power:" + (gear.equals("iron") ? 1 : 3) + "}]",
                "crossbow[enchantments={\"elysium_gear:emp\":1},custom_name={text:\"EMP crossbow\",italic:false}]", m + "_pickaxe", "cooked_beef 32", "golden_apple 6", "cobblestone 64", "copper_ingot 16", "arrow 64", "wheat_seeds 16", "oak_sapling 8")) run(s, "give @a minecraft:" + i);
        p.setHealth(p.getMaxHealth());
        p.getFoodData().setFoodLevel(20);
    }

    static void choose(ServerPlayer p, Choice c) {
        var level = p.level();
        if (c.cast.length == 0) {
            gear = c.act;
            gear(p);
            return;
        }
        clear(level);
        gear(p);
        for (String line : c.cast) {
            String[] a = line.split(" ");
            int x = a[1].equals("tower") ? tower.getX() : Integer.parseInt(a[1]), z = a[1].equals("tower") ? tower.getZ() : Integer.parseInt(a[2]);
            int y = a[1].equals("tower") ? tower.getY() : a.length > 3 ? FLOOR + Integer.parseInt(a[3]) : top(level, x, z);
            run(level.getServer(), String.format(Locale.ROOT, "summon %s %d.5 %d %d.5", a[0].equals("zombie") ? "minecraft:zombie" : a[0].contains(":") ? a[0] : "elysium_robots:" + a[0], x, y, z)
                    + (a[0].equals("zombie") ? " {equipment:{head:{id:\"minecraft:iron_helmet\"}},PersistenceRequired:1b}" : ""));
        }
        Site site = SITES.get(c.act);
        if (site != null) {
            double x = site.x + site.sx, z = site.z + site.sz;
            run(level.getServer(), String.format(Locale.ROOT, "tp @a %.1f %d %.1f %.0f %d", x, top(level, (int) Math.floor(x), (int) Math.floor(z)), z, site.yaw, c.act.equals("round") ? -25 : -5));
            if (c.act.equals("round")) run(level.getServer(), "give @a reliable_gliders:glider");
            run(level.getServer(), "tellraw @a {text:\"" + site.hint + " The bell takes you back.\",color:\"gray\"}");
        } else
        if (c.act.equals("watch")) { p.setGameMode(GameType.SPECTATOR); run(level.getServer(), "tp @a 26 " + (FLOOR + 14) + " 4 100 25"); run(level.getServer(), "tellraw @a {text:\"Fly round and watch. /kill brings you back to the terrace.\",color:\"gray\"}"); }
        else run(level.getServer(), "tp @a 0.5 " + top(level, 0, 41) + " 41.5 180 0");
        now = c;
        began = level.getGameTime();
        hurt = 0;
    }

    static int top(ServerLevel level, int x, int z) {
        level.getChunk(x >> 4, z >> 4);
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
    }

    // ---- the ground ----

    static void set(ServerLevel l, int x, int y, int z, BlockState s) { l.setBlock(new BlockPos(x, y, z), s, Block.UPDATE_CLIENTS); }

    static BlockState named(String id) { return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getValue(net.minecraft.resources.Identifier.withDefaultNamespace(id)).defaultBlockState(); }

    static BlockState rubble(RandomSource r) {
        return (switch (r.nextInt(7)) { case 0, 1 -> Blocks.CRACKED_STONE_BRICKS; case 2 -> Blocks.MOSSY_STONE_BRICKS; case 3 -> Blocks.ANDESITE; case 4 -> Blocks.COBBLESTONE; default -> Blocks.STONE_BRICKS; }).defaultBlockState();
    }

    /** Always the same ground, laid once; a world opened again only learns where its buttons are. */
    static void build(MinecraftServer server) {
        ServerLevel l = server.overworld();
        LABELS.clear();
        BELLS.clear();
        for (String rule : List.of("spawn_mobs false", "advance_time false", "advance_weather false", "keep_inventory true", "immediate_respawn true", "mob_griefing false")) run(server, "gamerule " + rule);
        run(server, "forceload add -64 -64 63 63");                 // so a fight left behind can be cleared
        run(server, "time set 14000");
        run(server, "weather clear");
        run(server, "setworldspawn 0 " + (DECK + 1) + " " + (HOME + 3));
        boolean laid = l.getBlockState(new BlockPos(0, DECK, HOME)).is(Blocks.SMOOTH_STONE);
        SimplexNoise n = new SimplexNoise(RandomSource.create(20));
        RandomSource r = RandomSource.create(5);
        int[][] ground = new int[2 * R + 41][2 * R + 41];
        for (int x = -R - 20; x <= R + 20; x++) for (int z = -R - 20; z <= R + 20; z++) {
            double d = Math.hypot(x, z) + 5 * n.getValue(x / 21.0, z / 21.0), rim = d < R - 8 ? 0 : d < R + 6 ? (d - R + 8) / 14 : Math.max(0, 1 - (d - R - 6) / 12);
            double roll = (n.getValue(x / 34.0 + 9, z / 34.0) + 0.4 * n.getValue(x / 11.0, z / 11.0) + 0.7) * 1.9;
            int top = FLOOR + (int) Math.round(Math.max(0, roll) * Math.min(1, Math.max(0, (R + 20 - Math.hypot(x, z)) / 12)) + 11 * rim * rim * (3 - 2 * rim));
            ground[x + R + 20][z + R + 20] = top;
            if (laid) continue;
            boolean steep = rim > 0.15 && rim < 1 && d < R + 6;
            for (int y = FLOOR; y <= top; y++) set(l, x, y, z, (steep ? (r.nextInt(4) == 0 ? Blocks.ANDESITE : Blocks.STONE) : y < top - 1 ? Blocks.STONE : y < top ? Blocks.DIRT : n.getValue(x / 7.0, z / 7.0) > 0.55 ? Blocks.COARSE_DIRT : Blocks.GRASS_BLOCK).defaultBlockState());
        }
        java.util.function.IntBinaryOperator at = (x, z) -> ground[x + R + 20][z + R + 20] + 1;
        // the sentinel's round tower, broken on one side, with a way up behind
        int tx = 17, tz = -29, roof = at.applyAsInt(tx, tz) + 8;
        tower = new BlockPos(tx, roof + 1, tz);
        BlockPos stand = new BlockPos(3, at.applyAsInt(3, 43), 43);
        BELLS.add(stand);
        if (!laid) {
            for (int x = -5; x <= 5; x++) for (int z = -5; z <= 5; z++) {
                double d = Math.hypot(x, z);
                if (d > 5.3) continue;
                boolean gap = z > 1 && Math.abs(x) < 2;
                int foot = at.applyAsInt(tx + x, tz + z);
                if (d > 4.2) for (int y = foot; y <= roof + (r.nextInt(3) == 0 && d > 4.6 ? 1 : 0); y++) if (!(gap && y < foot + 4)) set(l, tx + x, y, tz + z, rubble(r));
                if (d <= 4.2 && !(x == -3 && Math.abs(z) < 2)) set(l, tx + x, roof, tz + z, Blocks.STONE_BRICKS.defaultBlockState());
            }
            for (int y = at.applyAsInt(tx - 3, tz); y <= roof; y++) set(l, tx - 3, y, tz, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.EAST));
            // broken arcs of wall and fallen columns to hide behind
            for (int i = 0; i < 9; i++) {
                double turn = i * 2.4 + r.nextDouble(), far = 13 + r.nextInt(24), cx = Math.cos(turn) * far, cz = Math.sin(turn) * far, bend = 5 + r.nextInt(5), from = r.nextDouble() * 6.3;
                if (Math.hypot(cx - tx, cz - tz) < 13 || Math.hypot(cx, cz + 26) < 9 || Math.hypot(cx, cz - 41) < 9) continue;
                double tall = 2.5 + r.nextInt(4), wide = 0.8 + r.nextDouble() * 0.7;
                for (double t = 0; t < wide; t += 0.05) {
                    int x = (int) Math.round(cx + Math.cos(from + t) * bend), z = (int) Math.round(cz + Math.sin(from + t) * bend), up = (int) Math.round(tall * Math.sin(Math.PI * (0.15 + 0.7 * t / wide)) + n.getValue(x / 3.0, z / 3.0));
                    if (Math.hypot(x, z) > R - 8) continue;
                    for (int y = 0; y < up; y++) set(l, x, at.applyAsInt(x, z) + y, z, rubble(r));
                }
                int px = (int) cx, pz = (int) cz;
                if (Math.hypot(px, pz) < R - 10) for (int y = 0, h = 2 + r.nextInt(5); y < h; y++) set(l, px, at.applyAsInt(px, pz) + y, pz, Blocks.POLISHED_BASALT.defaultBlockState());
            }
            set(l, stand.getX(), stand.getY(), stand.getZ(), Blocks.BELL.defaultBlockState());
        }
        sites(l, server);
        // the terrace, a half circle of buttons
        if (!laid) for (int x = -12; x <= 12; x++) for (int z = -12; z <= 12; z++) {
            double d = Math.hypot(x, z);
            for (int y = FLOOR; y <= DECK; y++) if (d < 11.5 - (DECK - y) * 0.2) set(l, x, y, HOME + z, (y < DECK ? rubble(r) : d > 10 ? Blocks.STONE_BRICKS.defaultBlockState() : Blocks.SMOOTH_STONE.defaultBlockState()));
            if (d >= 10.5 && d < 11.5) set(l, x, DECK + 1, HOME + z, Blocks.STONE_BRICK_WALL.defaultBlockState());
        }
        for (int x = -9; x <= 9; x++) for (int z = -9; z <= 9; z++) if (Math.hypot(x, z) < 9.6) for (int y = 1; y < 4; y++) set(l, x, DECK + y, HOME + z, Blocks.AIR.defaultBlockState());   // an older version's buttons
        for (int i = 0; i < CHOICES.size(); i++) {
            Choice c = CHOICES.get(i);
            double turn = Math.toRadians(-90 + (i - (CHOICES.size() - 1) / 2.0) * 23);
            int x = (int) Math.round(Math.cos(turn) * 8), z = HOME + (int) Math.round(Math.sin(turn) * 8);
            BlockPos b = new BlockPos(x, DECK + 2, z);
            set(l, x, DECK + 1, z, Blocks.CHISELED_STONE_BRICKS.defaultBlockState());
            set(l, x, DECK + 2, z, Blocks.POLISHED_BLACKSTONE_BUTTON.defaultBlockState().setValue(ButtonBlock.FACE, AttachFace.FLOOR).setValue(ButtonBlock.FACING, Direction.SOUTH));
            BUTTONS.put(b, c);
            LABELS.add(() -> label(server, x + 0.5, DECK + 3.0, z + 0.5, c.label, c.color, 0.9));
        }
        LABELS.add(() -> label(server, 0.5, DECK + 5, HOME - 11, "Robot practice ground", "yellow", 1.8));
        for (BlockPos b : BELLS) LABELS.add(() -> label(server, b.getX() + 0.5, b.getY() + 1.3, b.getZ() + 0.5, "Back to the terrace", "white", 0.7));
        System.out.println("[arena] built");
    }

    // ---- places for the next five ----

    static void sites(ServerLevel l, MinecraftServer server) {
        for (var e : SITES.entrySet()) {
            Site s = e.getValue();
            for (int x = s.x - s.reach; x <= s.x + s.reach; x += 120) for (int z = s.z - s.reach; z <= s.z + s.reach; z += 120)
                run(server, "forceload add " + x + " " + z + " " + Math.min(x + 119, s.x + s.reach) + " " + Math.min(z + 119, s.z + s.reach));
            int bx = (int) Math.floor(s.x + s.sx) + (s.yaw == -90 ? 0 : 3), bz = (int) Math.floor(s.z + s.sz) + (s.yaw == -90 ? 3 : 1);
            BlockPos bell = new BlockPos(bx, top(l, bx, bz), bz);
            if (l.getBlockState(bell.below()).is(Blocks.BELL)) bell = bell.below();
            else {
                RandomSource r = RandomSource.create(e.getKey().hashCode());
                switch (e.getKey()) { case "mast" -> mast(l, s, r); case "lake" -> lake(l, s, r); case "garden" -> garden(l, s, r); case "hall" -> hall(l, s, r); default -> round(l, s, r); }
                bell = new BlockPos(bx, top(l, bx, bz), bz);
                set(l, bx, bell.getY(), bz, Blocks.BELL.defaultBlockState());
            }
            BELLS.add(bell);
        }
    }

    /** A mast of one block's width with a ladder, and half rings to stand on, out of its reach. */
    static void mast(ServerLevel l, Site s, RandomSource r) {
        int tall = 27;
        for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) if (Math.hypot(x, z) < 4.4 - r.nextDouble() * 0.6) set(l, s.x + x, FLOOR - 1, s.z + z, rubble(r));
        for (int y = 0; y < tall; y++) {
            set(l, s.x, FLOOR + y, s.z, named(y % 7 == 6 ? "waxed_exposed_copper" : "waxed_oxidized_cut_copper"));
            set(l, s.x, FLOOR + y, s.z + 1, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.SOUTH));
        }
        set(l, s.x, FLOOR + tall, s.z, Blocks.REDSTONE_LAMP.defaultBlockState());
        for (int y = 1; y < 5; y++) set(l, s.x, FLOOR + tall + y, s.z, named("lightning_rod"));
        BlockState bar = Blocks.IRON_BARS.defaultBlockState().setValue(IronBarsBlock.EAST, true).setValue(IronBarsBlock.WEST, true);
        for (int y : new int[] {5, 11, 18, 24}) {
            for (int side : new int[] {-1, 1}) set(l, s.x + side, FLOOR + y, s.z, bar);
            for (int x = -3; x <= 3; x++) for (int z = 0; z <= 3; z++) {
                double d = Math.hypot(x, z);
                if (d >= 1.9 && d < 3.5) set(l, s.x + x, FLOOR + y, s.z + z, named("waxed_weathered_copper_grate"));
            }
        }
    }

    /** A raised lake with shelves too shallow for a dredger, and drowned columns. The flat world is only three blocks thick, so it stands on a bank. */
    static void lake(ServerLevel l, Site s, RandomSource r) {
        SimplexNoise n = new SimplexNoise(r);
        int face = FLOOR + 4;                                       // the highest water
        for (int x = -50; x <= 50; x++) for (int z = -50; z <= 50; z++) {
            double d = Math.hypot(x, z) + 4 * n.getValue(x / 19.0, z / 19.0) * Math.min(1, Math.hypot(x, z) / 20);
            double shelf = Math.min(Math.hypot(x + 13, z - 9), Math.hypot(x - 15, z + 8)) + n.getValue(x / 6.0, z / 6.0);
            int top = (int) Math.round(d > 36 ? face + 1 - Math.max(0, d - 39) * 0.55 : d > 27 ? face - 1 + (d - 27) / 6 : face - 1 - Math.min(5, (27 - d) * 0.7));
            if (shelf < 6 && top < face - 1) top = shelf < 2 ? face + 1 : face - 1;
            if (top < FLOOR && d > 36) continue;
            top = Math.max(top, FLOOR - 1);
            for (int y = FLOOR - 1; y <= Math.max(top, face); y++) {
                if (y > top) { if (d <= 36) set(l, s.x + x, y, s.z + z, Blocks.WATER.defaultBlockState()); continue; }
                set(l, s.x + x, y, s.z + z, (y < top - 1 ? Blocks.STONE : top > face ? y == top ? Blocks.GRASS_BLOCK : Blocks.DIRT : r.nextInt(3) == 0 ? Blocks.GRAVEL : Blocks.SAND).defaultBlockState());
            }
        }
        for (int i = 0; i < 9; i++) {
            double a = i * 0.7 + r.nextDouble() * 0.3, far = 21 + r.nextDouble() * 3;
            int x = s.x + (int) (Math.cos(a) * far), z = s.z + (int) (Math.sin(a) * far);
            for (int y = FLOOR; y < face + 1 + r.nextInt(6); y++) set(l, x, y, z, rubble(r));
        }
    }

    /** Beds in broken rings round a pool of light, inside a low wall. */
    static void garden(ServerLevel l, Site s, RandomSource r) {
        Block[] kinds = {Blocks.POPPY, Blocks.CORNFLOWER, Blocks.AZURE_BLUET, Blocks.OXEYE_DAISY, Blocks.ALLIUM, Blocks.ORANGE_TULIP};
        for (int ring = 0; ring < 3; ring++) {
            double w = 4.5 + ring * 3, from = r.nextDouble() * 6;
            for (double a = 0; a < Math.PI * 2; a += 0.5 / w) {
                if (Math.sin(a * 3 + from) > 0.55) continue;
                int x = s.x + (int) Math.round(Math.cos(a) * w), z = s.z + (int) Math.round(Math.sin(a) * w);
                set(l, x, FLOOR - 1, z, Blocks.PODZOL.defaultBlockState());
                if (r.nextInt(5) > 0) set(l, x, FLOOR, z, kinds[(ring * 2 + (int) (a * 1.3) + r.nextInt(2)) % kinds.length].defaultBlockState());
            }
        }
        for (double a = 0; a < Math.PI * 2; a += 0.05) {
            int x = s.x + (int) Math.round(Math.cos(a) * 15.5), z = s.z + (int) Math.round(Math.sin(a) * 15.5), up = (int) Math.round(1.5 + 1.5 * Math.sin(a * 2 + 1) + r.nextDouble() * 0.8);
            if (Math.abs(x - s.x) < 3 && z > s.z) continue;
            for (int y = 0; y < up; y++) set(l, x, FLOOR + y, z, rubble(r));
        }
    }

    /** The ribs of a long vaulted hall: something to swing from, all the way along. */
    static void hall(ServerLevel l, Site s, RandomSource r) {
        BlockState iron = named("waxed_oxidized_copper"), beam = named("waxed_weathered_cut_copper");
        for (int x = -26; x <= 26; x++) {
            boolean rib = Math.floorMod(x, 6) == 0;
            for (int z = -12; z <= 12; z++) {
                int y = FLOOR + (int) Math.round(3 + 11 * Math.sqrt(Math.max(0, 1 - z * z / 146.0)));
                if (rib) {
                    set(l, s.x + x, y, s.z + z, iron);
                    int next = FLOOR + (int) Math.round(3 + 11 * Math.sqrt(Math.max(0, 1 - Math.pow(Math.abs(z) + 1, 2) / 146.0)));
                    for (int k = next + 1; k < y; k++) set(l, s.x + x, k, s.z + z, iron);
                    if (Math.abs(z) == 12) for (int k = FLOOR; k < y; k++) set(l, s.x + x, k, s.z + z, rubble(r));
                } else if (z % 3 == 0 && Math.abs(z) < 12) set(l, s.x + x, y, s.z + z, beam);
                if (r.nextInt(3) > 0) set(l, s.x + x, FLOOR - 1, s.z + z, rubble(r));
            }
        }
        for (int i = 0; i < 7; i++) {
            int x = s.x - 20 + r.nextInt(41), z = s.z - 8 + r.nextInt(17);
            for (int y = 0, h = 1 + r.nextInt(2); y < h; y++) set(l, x, FLOOR + y, z, rubble(r));
        }
    }

    /** Low hills for the colossus to walk its round on, with tall trees outside its track to measure it by. */
    static void round(ServerLevel l, Site s, RandomSource r) {
        SimplexNoise n = new SimplexNoise(r);
        for (int x = -s.reach; x <= s.reach; x++) for (int z = -s.reach; z <= s.reach; z++) {
            double d = Math.hypot(x, z);
            if (d > s.reach) continue;
            int top = (int) Math.round(4.5 * (0.5 + n.getValue(x / 48.0, z / 48.0)) * Math.min(1, (s.reach - d) / 25));
            for (int y = 0; y < top; y++) set(l, s.x + x, FLOOR + y, s.z + z, (y == top - 1 ? Blocks.GRASS_BLOCK : Blocks.DIRT).defaultBlockState());
        }
        for (int i = 0; i < 26; i++) {
            double a = i * Math.PI * 2 / 26 + r.nextDouble() * 0.12, far = 96 + r.nextDouble() * 10;
            if (Math.abs(a - Math.PI / 2) < 0.16) continue;                             // where one comes in
            int x = s.x + (int) (Math.cos(a) * far), z = s.z + (int) (Math.sin(a) * far), foot = top(l, x, z), tall = 16 + r.nextInt(14);
            for (int y = 0; y < tall; y++) for (int q = 0; q < 4; q++) set(l, x + q % 2, foot + y, z + q / 2, Blocks.OAK_LOG.defaultBlockState());
            for (int b = 0; b < 5; b++) {
                double t = r.nextDouble() * 6.28, w = b == 0 ? 0 : 3.5, cx = x + 0.5 + Math.cos(t) * w, cz = z + 0.5 + Math.sin(t) * w, cy = foot + tall - b * 2.2, size = 4.4 - b * 0.3;
                for (int dx = -6; dx <= 6; dx++) for (int dy = -4; dy <= 4; dy++) for (int dz = -6; dz <= 6; dz++) {
                    BlockPos p = BlockPos.containing(cx + dx, cy + dy, cz + dz);
                    if (Math.sqrt(dx * dx + dy * dy * 2.2 + dz * dz) < size - r.nextDouble() * 0.8 && l.getBlockState(p).isAir()) l.setBlock(p, Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true), Block.UPDATE_CLIENTS);
                }
            }
        }
    }

    static void label(MinecraftServer s, double x, double y, double z, String text, String color, double size) {
        run(s, String.format(Locale.ROOT, "summon minecraft:text_display %.2f %.2f %.2f {billboard:\"center\",background:-15198184,brightness:{sky:15,block:15},text:{text:\"%s\",color:\"%s\"},transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[0f,0f,0f],scale:[%.2ff,%.2ff,%.2ff]}}", x, y, z, text, color, size, size, size));
    }

    // ---- the client: makes the world on the first start ----

    private boolean asked;

    @Override
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (asked || !Boolean.getBoolean("arena.new") || !(mc.gui.screen() instanceof TitleScreen title)) return;
            asked = true;
            var settings = new LevelSettings("Robot practice", GameType.SURVIVAL, new LevelSettings.DifficultySettings(Difficulty.NORMAL, false, false), true, WorldDataConfiguration.DEFAULT);
            mc.createWorldOpenFlows().createFreshLevel("robots", settings, new WorldOptions(7, false, false), x -> x.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), title);
        });
    }
}
