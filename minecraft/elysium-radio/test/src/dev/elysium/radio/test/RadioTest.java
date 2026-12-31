package dev.elysium.radio.test;

import com.mojang.authlib.GameProfile;
import dev.elysium.radio.Airwaves;
import dev.elysium.radio.ElysiumRadio;
import dev.elysium.radio.Mast;
import dev.elysium.radio.Towers;
import dev.elysium.radio.Transmitter;
import io.netty.channel.embedded.EmbeddedChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Two towers and two players 31 km apart in a flat world, on a real server with a real client. See run.sh. */
public final class RadioTest implements ModInitializer {
    static final Logger LOG = LoggerFactory.getLogger("radiotest");
    static final Path OUT = Path.of(System.getProperty("radiotest.out", "/tmp/radiotest"));
    private static final int GROUND = -60, FAR = 30_000;

    static void check(String what, boolean good, Object seen) { LOG.info("{} {} {}", good ? "PASS" : "FAIL", what, seen); }
    private static void ask(String what) { try { Files.writeString(OUT.resolve("ask"), what); } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); } }

    private record Step(int after, Runnable what) {}
    private final ArrayDeque<Step> script = new ArrayDeque<>();
    private int wait = -1;
    private MinecraftServer server;
    private ServerLevel level;
    private ServerPlayer near, far;
    private final BlockPos one = new BlockPos(0, GROUND, 0), two = new BlockPos(FAR, GROUND, 0), old = new BlockPos(-3, GROUND, 0);

    @Override public void onInitialize() {
        script();
        ServerTickEvents.END_SERVER_TICK.register(s -> {
            if (s.getPlayerList().getPlayerByName("Camera") == null || script.isEmpty()) return;
            server = s; level = s.overworld(); near = s.getPlayerList().getPlayerByName("Camera");
            if (wait < 0) wait = script.peek().after;
            if (wait-- > 0) return;
            try { script.poll().what.run(); } catch (Throwable failure) { check("step", false, failure); LOG.error("step", failure); }
        });
    }

    private void then(int after, Runnable what) { script.add(new Step(after, what)); }
    private void run(String command) { server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command); }
    private void tubes(BlockPos at, boolean whole) { level.setBlockAndUpdate(at, level.getBlockState(at).setValue(Transmitter.TUBES, whole)); }
    private void use(ItemStack stack, BlockPos at) { level.getBlockState(at).useItemOn(stack, level, near, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at), Direction.NORTH, at, false)); }

    private void tower(BlockPos at, int mast) {
        level.setBlockAndUpdate(at, ElysiumRadio.TRANSMITTER.defaultBlockState().setValue(Transmitter.HORIZONTAL_FACING, Direction.NORTH));
        level.setBlockAndUpdate(at.south(), BuiltInRegistries.BLOCK.getValue(Identifier.parse("create:creative_motor")).defaultBlockState().setValue(BlockStateProperties.FACING, Direction.NORTH));
        level.setBlockAndUpdate(at.above(), ElysiumRadio.MAST.defaultBlockState());
        // The rest as a player would: one after another onto the lowest.
        ItemStack segments = new ItemStack(ElysiumRadio.MAST, 64);
        for (int n = 1; n < mast; n++) use(segments, at.above());
        check("a mast of " + mast + " grows from its foot", level.getBlockState(at.above(mast)).getOptionalValue(Mast.TIP).orElse(false) && !level.getBlockState(at.above(mast - 1)).getValue(Mast.TIP), segments.getCount() + " left");
    }

    private double hears() { return Airwaves.listeners(far.getUUID()).getOrDefault(near.getUUID(), 0.0); }

    private void recipe(String name, int count, String... grid) {
        List<ItemStack> items = new ArrayList<>();
        for (String id : grid) items.add(id.isEmpty() ? ItemStack.EMPTY : new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(id))));
        CraftingInput input = CraftingInput.of(3, 3, items);
        List<String> makes = new ArrayList<>();
        for (var held : server.getRecipeManager().getRecipes())
            if (held.value() instanceof CraftingRecipe recipe && recipe.matches(input, level)) makes.add(recipe.assemble(input) + " by " + held.id().identifier());
        check("only we make " + name, makes.size() == 1 && makes.getFirst().startsWith(count + " elysium_radio:" + name), makes);
    }

    private void script() {
        then(60, () -> {
            run("time set noon"); run("weather clear"); run("gamemode creative Camera"); run("forceload add " + FAR + " 0"); run("tp Camera 6 " + GROUND + " -9 33 -20");
            String tube = "create:electron_tube", copper = "create:copper_sheet", steel = "create:iron_sheet", shaft = "create:shaft";
            recipe("walkie_talkie", 2, "minecraft:lightning_rod", "", tube, copper, "minecraft:amethyst_shard", copper, copper, steel, copper);
            recipe("antenna_mast", 8, steel, "", steel, steel, shaft, steel, steel, "", steel);
            recipe("transmitter", 1, tube, tube, tube, copper, "create:andesite_casing", copper, "", shaft, "");
            var table = server.reloadableRegistries().getLootTable(ResourceKey.create(Registries.LOOT_TABLE, ElysiumRadio.id("chests/tower")));
            var found = table.getRandomItems(new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, Vec3.ZERO).create(LootContextParamSets.CHEST));
            check("old towers hold something", found.stream().anyMatch(s -> s.is(ElysiumRadio.WALKIE_TALKIE)), found);
        });
        then(40, () -> { tower(one, 12); tower(two, 60); });
        then(60, () -> {
            Towers towers = Towers.of(level);
            check("a mast of 12 reaches 12.4 km", towers.reach(one) == 12366, towers.reach(one));
            check("a mast of 60 reaches 27.7 km", towers.reach(two) == 27653, towers.reach(two));
            check("it shows that it is on", level.getBlockState(one).getValue(Transmitter.LIT), "");
            GameProfile profile = new GameProfile(UUID.nameUUIDFromBytes("Bea".getBytes()), "Bea");
            Connection wire = new Connection(PacketFlow.SERVERBOUND);
            new EmbeddedChannel(wire);
            far = new ServerPlayer(server, level, profile, net.minecraft.server.level.ClientInformation.createDefault());
            server.getPlayerList().placeNewPlayer(wire, far, CommonListenerCookie.createInitial(profile, false));
            far.teleportTo(level, FAR + 1000, GROUND, 0, java.util.Set.of(), 0, 0, true);
            far.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ElysiumRadio.WALKIE_TALKIE));
            near.getInventory().setItem(20, new ItemStack(ElysiumRadio.WALKIE_TALKIE));
        });
        then(40, () -> {
            check("nobody hears before the button is held", hears() == 0, hears());
            far.getMainHandItem().use(level, far, InteractionHand.MAIN_HAND);
            check("31 km apart they hear each other over two towers", Math.abs(hears() - 0.964) < 0.01, hears());
            VoiceTest.speak(far.getUUID(), 100);
        });
        then(130, () -> tubes(one, false));
        then(45, () -> {
            check("burnt tubes silence a tower", hears() == 0 && Towers.of(level).reach(one) == 0 && !level.getBlockState(one).getValue(Transmitter.LIT), hears());
            use(new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse("create:electron_tube")), 2), one);
        });
        then(45, () -> { check("a new tube mends it", hears() > 0.9, hears()); near.getInventory().getItem(20).set(ElysiumRadio.CHANNEL, 4); });
        then(15, () -> { check("another channel hears nothing", hears() == 0, hears()); near.getInventory().getItem(20).set(ElysiumRadio.CHANNEL, 1); run("tp Camera -11200 " + GROUND + " 0"); });
        then(40, () -> { check("at the edge the signal is weak", hears() > 0.05 && hears() < 0.15, hears()); VoiceTest.speak(far.getUUID(), 100); });
        then(120, () -> far.stopUsingItem());
        then(20, () -> {
            check("letting go ends it", hears() == 0 && !Airwaves.talking(far.getUUID()), hears());
            far.teleportTo(level, -11200 + 1500, GROUND, 0, java.util.Set.of(), 0, 0, true);
            run("forceload add 0 0"); tubes(one, false);
        });
        then(60, () -> { far.getMainHandItem().use(level, far, InteractionHand.MAIN_HAND); check("1.5 km apart they need no tower", Math.abs(hears() - 0.25) < 0.01, hears()); far.stopUsingItem(); tubes(one, true); });
        // Pictures
        then(5, () -> {
            run("tp Camera 4 " + GROUND + " -4.5 40 5"); near.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ElysiumRadio.WALKIE_TALKIE)); tower(old, 5); tubes(old, false);
            for (int n = 0; n < 4; n++) level.setBlockAndUpdate(old.offset(-3, n, 0), ElysiumRadio.RUSTED_MAST.defaultBlockState().setValue(Mast.TIP, n == 3));
        });
        then(100, () -> ask("set"));
        then(20, () -> run("tp Camera 2.2 " + GROUND + " 3 140 12"));
        then(40, () -> ask("shaft"));
        then(20, () -> run("tp Camera 1.5 " + (GROUND + 9) + " -5 17 5"));
        then(40, () -> ask("head"));
        then(20, () -> {
            run("tp Camera 14 " + GROUND + " -14 45 -12");
            near.getInventory().setItem(1, new ItemStack(ElysiumRadio.MAST, 8)); near.getInventory().setItem(2, new ItemStack(ElysiumRadio.RUSTED_MAST, 8)); near.getInventory().setItem(3, new ItemStack(ElysiumRadio.TRANSMITTER));
        });
        then(40, () -> ask("tower"));
        then(10, () -> ask("hold"));
        then(20, () -> { check("a real player holds the button", Airwaves.talking(near.getUUID()), ""); ask("button"); });
        then(10, () -> ask("talking"));
        then(10, () -> ask("third"));
        then(20, () -> ask("talking_seen"));
        then(10, () -> ask("let"));
        then(10, () -> ask("carried_seen"));
        then(10, () -> { check("a real player lets go", !Airwaves.talking(near.getUUID()), ""); ask("first"); });
        then(10, () -> ask("quit"));
        then(1, () -> { LOG.info("DONE"); server.halt(false); });
    }
}
