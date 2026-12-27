package dev.elysium.earthtest;

import dev.elysium.earth.EarthSpawn;
import dev.elysium.earth.Land;
import java.util.List;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import dev.elysium.atlas.travel.Passage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;

/**
 * A real client on a dedicated server, beside a stand-in player: -Dearthtest.join=x,z;x,z;... on the server names places to
 * take the client to. The server asks {@link JoinClient} by system message what it sees and compares that with the truth.
 */
public final class JoinTest extends SurvivalTest {
    static final String ASK = "earthtest? ", ANSWER = "earthtest! ";
    private static final String PLACES = System.getProperty("earthtest.join");

    private final BlockingQueue<String> answers = new LinkedBlockingQueue<>();
    private ServerPlayer guest;
    private int asked;
    private final List<String> expected = new java.util.ArrayList<>();

    @Override public void onInitialize() {
        if (System.getProperty("earthtest") == null || PLACES == null) return;
        ServerMessageEvents.CHAT_MESSAGE.register((message, sender, type) -> { if (message.signedContent().startsWith(ANSWER)) answers.add(message.signedContent().substring(ANSWER.length())); });
        start(this::play);
    }

    /** What the client says to a question, or a note that it said nothing. */
    private String ask(String question) {
        String number = ++asked + " ";
        on(() -> { guest.sendSystemMessage(Component.literal(ASK + number + question)); return null; });
        try {
            // Software rendering can take minutes over a picture. A late answer to an earlier question is passed over.
            for (String answer; (answer = answers.poll(question.startsWith("shot") ? 900 : 120, TimeUnit.SECONDS)) != null; )
                if (answer.startsWith(number)) return answer.substring(number.length());
            return "no answer";
        } catch (InterruptedException stop) { throw new RuntimeException(stop); }
    }

    private boolean asks(int seconds, String question, String wanted) {
        for (int i = 0; i < seconds; i++) { if (ask(question).equals(wanted)) return true; ticks(20); }
        return false;
    }

    private String id(BlockPos pos) { return BuiltInRegistries.BLOCK.getKey(at(pos).getBlock()).toString(); }
    private static String number(String place) { return place.substring(place.indexOf(' ') + 1); }
    private static String text(BlockPos pos) { return pos.getX() + " " + pos.getY() + " " + pos.getZ(); }

    /** The client's blocks against the server's, around a place. */
    private void compare(String name, BlockPos middle) {
        // In one question, because each answer costs the client a frame, which takes a second when drawn in software.
        StringBuilder blocks = new StringBuilder("blocks");
        int all = 0;
        for (int dx = -24; dx <= 24; dx += 12) for (int dz = -24; dz <= 24; dz += 12) for (int dy = -6; dy <= 3; dy += 3) {
            BlockPos pos = middle.offset(dx, dy, dz);
            blocks.append(' ').append(text(pos)).append(' ').append(id(pos));
            all++;
        }
        String answer = ask(blocks.toString());
        check(name + ": the client sees the server's blocks", answer.equals(all + " same"), answer + ", of " + all);
    }

    private String viewer() {
        ask("inventory");
        ticks(200);
        String state = ask("jei");
        ask("close");
        ticks(5);
        return state;
    }

    /** The recipe viewer is for operators; others learn from the vanilla book, also what no advancement teaches. */
    private void recipes() {
        String name = guest.getScoreboardName();
        run0("gamemode survival " + name);
        run0("clear " + name);
        String state = viewer();
        check("a player has no recipe viewer", state.equals("off"), state);
        run0("op " + name);
        ticks(20);
        state = viewer();
        check("an operator has it", state.equals("on"), state);
        run0("deop " + name);
        ticks(20);
        state = viewer();
        check("and loses it with the rank", state.equals("off"), state);
        String before = ask("book");
        for (String[] taught : new String[][]{{"minecraft:andesite_slab", "matcha:crafting/andesite_from_andesite_slabs"}, {"minecraft:feather", "elysium_guide:guidebook"},
                {"minecraft:iron_ingot", "matcha:crafting/bucket_from_iron"}, {"minecraft:prismarine_crystals", "create:crafting/materials/electron_tube"}, {"create:andesite_alloy", "create:crafting/kinetics/shaft"}}) {
            if (taught[1].startsWith("create:") && !BuiltInRegistries.ITEM.containsKey(net.minecraft.resources.Identifier.parse("create:shaft"))) continue;
            var recipe = net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.RECIPE, net.minecraft.resources.Identifier.parse(taught[1]));
            if (on(() -> server.getRecipeManager().byKey(recipe).isEmpty())) { check(taught[1] + " exists", false, ""); continue; }
            boolean knew = on(() -> guest.getRecipeBook().contains(recipe));
            run0("give " + name + " " + taught[0]);
            check("holding " + taught[0] + " teaches " + taught[1], until(100, () -> guest.getRecipeBook().contains(recipe)) && !knew, "known before: " + knew);
        }
        ticks(20);
        log("     recipes in the client's book: " + before + ", then " + ask("book"));
        run0("clear " + name);
        run0("gamemode creative " + name);
    }

    /** Each ecoregion is announced to a player once, and never again on coming back. */
    private void title(String where) {
        if (!net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("elysium_guide")) return;
        BlockPos at = on(guest::blockPosition);
        String place = "elysium:eco/" + Land.await(cubes().generator(), () -> dev.elysium.atlas.flora.Ground.of((net.minecraft.world.level.Level) level()).ecoregion(at.getX(), at.getZ()));
        if (!expected.contains(place)) expected.add(place);
        String want = String.join(",", expected);
        boolean right = asks(60, "titles", want);
        ticks(200);
        String seen = ask("titles");
        check(where + ": each ecoregion has had its title once", right && seen.equals(want), "seen " + seen + ", expected " + want);
    }

    private boolean held() { return on(() -> Passage.holds(guest)); }

    /** Kept behind the loading screen on the way to land that isn't made: give the server an empty tile folder and a slow tile service. */
    private void kept() {
        long since = System.nanoTime();
        check("the screen is down after joining", asks(60, "screen", "none"), (System.nanoTime() - since) / 1_000_000 + " ms");
        var nether = server.getLevel(net.minecraft.world.level.Level.NETHER);
        run0("gamemode survival " + guest.getScoreboardName());
        net.minecraft.world.phys.Vec3 home = on(guest::position);

        on(() -> Passage.hold(guest, nether, () -> Passage.Look.LATER));
        ticks(60);
        check("the Nether's screen is up", ask("snap kept-nether").equals("KeptScreen"), ask("screen"));
        ticks(220);
        ask("snap kept-long");
        check("turning back is offered", asks(30, "press", "pressed"), "");
        check("and lets go", until(100, () -> !Passage.holds(guest)) && on(guest::position).distanceTo(home) < 1, on(guest::position));
        check("with the screen down", asks(20, "screen", "none"), ask("screen"));

        BlockPos there = new BlockPos(700, 90, 5207);
        on(() -> { nether.getChunkSource().addTicketWithRadius(net.minecraft.server.level.TicketType.PORTAL, net.minecraft.world.level.ChunkPos.containing(there), 2);
            return Passage.go(guest, nether, () -> Passage.ready(nether, there) ? Passage.Look.open(new net.minecraft.world.level.portal.TeleportTransition(nether, net.minecraft.world.phys.Vec3.atBottomCenterOf(there),
                    net.minecraft.world.phys.Vec3.ZERO, 0, 0, net.minecraft.world.level.portal.TeleportTransition.DO_NOTHING)) : Passage.Look.LATER); });
        check("on to the Nether", until(1200, () -> guest.level() == nether), "");
        run0("gamemode creative " + guest.getScoreboardName());
        check("which the client says it has", until(1200, () -> !Passage.holds(guest)), "");
        check("no screen there", asks(30, "screen", "none"), ask("screen"));

        int number = 0;
        for (String place : PLACES.split(";")) {
            String name = "far-" + ++number;
            int x = Integer.parseInt(place.split(",")[0].trim()), z = Integer.parseInt(place.split(",")[1].trim());
            int y = Land.await(cubes().generator(), () -> cubes().generator().surfaceY(x, z)) + 20;
            long start = System.nanoTime();
            run0("tp " + guest.getScoreboardName() + " 0 90 5207");
            until(1200, () -> guest.getX() < 10 && !Passage.holds(guest));
            asks(30, "screen", "none");
            start = System.nanoTime();
            worst = 0;
            run0("execute in minecraft:overworld run tp " + guest.getScoreboardName() + " " + x + " " + y + " " + z);
            check(name + ": kept", held(), "");
            ticks(20);
            log("     seen on the way: " + ask("snap " + name + "-way"));
            boolean came = until(2400, () -> guest.level() == level() && !Passage.holds(guest));
            check(name + ": arrives and is let go once drawn", came, (System.nanoTime() - start) / 1_000_000 + " ms, longest tick " + worst + " ms");
            log("     seen on arrival: " + ask("snap " + name + "-there"));
            check(name + ": the land is there", ask("near").equals("yes") || ask("ready").equals("yes"), "");
        }
        BlockPos hop = on(guest::blockPosition).offset(900, 300, 0);
        run0("tp " + guest.getScoreboardName() + " " + text(hop));
        ticks(20);
        log("     within a world, seen on the way: " + ask("snap hop-way"));
        check("a jump within a world lets go too", until(2400, () -> guest.getX() > hop.getX() - 2 && !Passage.holds(guest)), "");
        check("with the screen down", asks(20, "screen", "none"), ask("snap hop-there"));
    }

    @Override void play() {
        section("spawn", () -> {
            run0("difficulty peaceful");
            log("waiting for a client");
            if (!until(24_000, () -> !server.getPlayerList().getPlayers().isEmpty())) throw new IllegalStateException("nobody came");
            guest = on(() -> server.getPlayerList().getPlayers().getFirst());
            check("a client joins", true, guest.getScoreboardName() + " at " + on(guest::blockPosition).toShortString());
            check("it stands on the ground", until(1200, () -> guest.onGround() && !guest.isInWall()), on(guest::blockPosition).toShortString());
            check("it answers", asks(300, "ready", "yes"), ask("ready"));
        });
        section("behind the loading screen", this::kept);
        section("title", () -> title("at the start"));
        section("recipes", this::recipes);
        section("together", () -> {
            player = join("Neighbor");
            run("gamemode creative");
            run0("gamemode creative " + guest.getScoreboardName());
            BlockPos beside = on(guest::blockPosition).offset(6, 0, 0);
            pad(beside, 10, 8);
            on(() -> { guest.teleportTo(level(), beside.getX() - 4.5, beside.getY(), beside.getZ() + 0.5, Set.of(), -90, 10, true); return player.teleportTo(level(), beside.getX() + 0.5, beside.getY(), beside.getZ() + 0.5, Set.of(), 90, 0, true); });
            ticks(40);
            check("the client sees the other player", asks(30, "players", "2"), ask("players"));
            BlockPos gold = beside.offset(-1, 0, 2);
            set(gold, Blocks.GOLD_BLOCK);
            check("it sees a block the other places", asks(20, "block " + text(gold), "minecraft:gold_block"), ask("block " + text(gold)));
            log("     it breaks that block: " + ask("break " + text(gold)));
            check("the server has it broken", until(200, () -> level().getBlockState(gold).isAir()), id(gold));
            run0("item replace entity " + guest.getScoreboardName() + " weapon.mainhand with minecraft:emerald_block 5");
            ticks(20);
            BlockPos floor = beside.offset(-2, -1, 1);
            log("     it places a block: " + ask("place " + text(floor)));
            check("the server has it placed", until(200, () -> level().getBlockState(floor.above()).is(Blocks.EMERALD_BLOCK)), id(floor.above()));
            run0("item replace entity " + guest.getScoreboardName() + " weapon.mainhand with minecraft:torch 5");
            midnight();
            ticks(40);
            BlockPos under = beside.offset(-2, -1, -2);
            String glow = ask("torch " + text(under));
            check("the client sees its torch glow within a second or three frames", glow.matches("1[34] after (\\d{1,3} .*|\\d+ in [0-3] frames.*)"), glow);
            long lit = System.nanoTime();
            check("and the server counts it", until(1200, () -> level().getBrightness(net.minecraft.world.level.LightLayer.BLOCK, under.above(2)) >= 13), (System.nanoTime() - lit) / 1_000_000 + " ms later");
            noon();
            // Drawn apart from the blocks round them, by a way Sodium once cut off: look for all four in the picture.
            String[] drawn = {"minecraft:chest[facing=west]", "minecraft:oak_sign[rotation=4]", "minecraft:decorated_pot", "minecraft:air", "minecraft:red_bed[facing=east,part=foot]"};
            for (int i = 0; i < drawn.length; i++) run0("setblock " + text(beside.offset(-1, 0, i - 2)) + " " + drawn[i]);
            run0("setblock " + text(beside.offset(0, 0, 2)) + " minecraft:red_bed[facing=east,part=head]");
            ticks(40);
            log("     picture: " + ask("shot together"));
            if (BuiltInRegistries.BLOCK.containsKey(net.minecraft.resources.Identifier.parse("create:cogwheel"))) {
                // Create's casings in Matcha's metals, and parts that Create draws by itself.
                run0("setblock " + text(beside.offset(0, 0, 2)) + " minecraft:air");
                String[] machines = {"create:andesite_casing", "create:brass_casing", "create:large_cogwheel[axis=x]", "create:water_wheel[facing=east]", "create:creative_motor[facing=up]"};
                for (int i = 0; i < machines.length; i++) run0("setblock " + text(beside.offset(-1, 0, i - 2)) + " " + machines[i]);
                run0("setblock " + text(beside.offset(-1, 1, 2)) + " create:cogwheel[axis=y]");
                run0("setblock " + text(beside.offset(-1, 2, 0)) + " create:mechanical_press[facing=north]");
                ticks(60);
                log("     picture: " + ask("shot machines"));
            }
            compare("at spawn", beside.offset(0, 0, 40));
        });
        int number = 0;
        for (String place : PLACES.split(";")) {
            String[] at = place.split(",");
            String name = "place " + ++number;
            section(name, () -> {
                BlockPos column = new BlockPos(Integer.parseInt(at[0].trim()), 0, Integer.parseInt(at[1].trim()));
                var land = cubes().generator();
                BlockPos to = Land.await(land, () -> column.atY(Math.max(land.surfaceY(column.getX(), column.getZ()), land.waterY(column.getX(), column.getZ())) + 1));
                log("     " + land.describe(to));
                long start = System.nanoTime();
                on(() -> { guest.getAbilities().flying = true; guest.onUpdateAbilities(); return guest.teleportTo(level(), to.getX() + 0.5, to.getY() + 25, to.getZ() + 0.5, Set.of(), 100, 15, true); });
                boolean there = asks(240, "near", "yes");
                check("the client has the land round it", there, (System.nanoTime() - start) / 1_000_000 + " ms");
                title(name);
                compare(name, to);
                log("     picture: " + ask("shot place" + number(name)) + ", from " + on(() -> guest.blockPosition().toShortString() + " in " + level().getBlockState(guest.blockPosition()).getBlock()));
            });
        }
        section("things after", () -> log("     the client leaves: " + ask("bye")));
    }

    private void run0(String command) {
        on(() -> { server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command); return null; });
    }
}
