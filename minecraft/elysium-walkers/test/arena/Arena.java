import dev.elysium.walkers.*;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import java.util.*;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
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
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.synth.SimplexNoise;

/** A practice ground for walkers: a round terrace of buttons, each of which seats the player in a mech, and rolling land with a stepped mesa to the south. */
public class Arena implements ModInitializer, ClientModInitializer {
    static final int G = -60, DECK = G + 2;     // the first air over a flat world's grass; the terrace's floor
    record Choice(String label, String color, String kind) {}
    static final List<Choice> CHOICES = List.of(new Choice("Hopper", "gold", "hopper"), new Choice("Two legs\\nand arms", "gold", "biped"), new Choice("Three legs\\nand a turret", "aqua", "turret"),
            new Choice("Four legs\\nand an arm", "aqua", "quad"), new Choice("Insect", "green", "insect"), new Choice("Ball of legs,\\nnew each time", "green", "ball"), new Choice("One arm", "yellow", "arm"),
            new Choice("Blocks of\\na mech", "white", "blocks"), new Choice("Clear\\nmechs", "red", "clear"));
    static final Map<BlockPos, Choice> BUTTONS = new HashMap<>();
    static final BlockPos START = new BlockPos(0, G, 26);
    private static int seat;                    // ticks until the pilot is put in the seat
    private static int fresh;                   // ticks until somebody who just joined gets their things

    @Override
    public void onInitialize() {
        ServerLifecycleEvents.SERVER_STARTED.register(Arena::build);
        ServerPlayConnectionEvents.JOIN.register((h, sender, server) -> fresh = 10);
        UseBlockCallback.EVENT.register((p, level, hand, hit) -> {
            Choice c = BUTTONS.get(hit.getBlockPos());
            if (c != null && p instanceof ServerPlayer who) who.level().getServer().execute(() -> choose(who, c));
            return InteractionResult.PASS;
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (fresh > 0 && --fresh == 0) for (ServerPlayer p : server.getPlayerList().getPlayers()) if (p.getInventory().isEmpty()) kit(p);
            if (seat == 0 || --seat > 0) return;
            ServerLevel l = server.overworld();
            for (ServerSubLevel s : SubLevelContainer.getContainer(l).getAllSubLevels()) {
                BlockPos c = s.getPlot().getCenterBlock();
                if (!(l.getBlockEntity(c) instanceof ConnectorEntity)) continue;
                for (BlockPos b : BlockPos.betweenClosed(c.offset(-8, -8, -8), c.offset(8, 8, 8))) if (l.getBlockState(b).is(ElysiumWalkers.CONTROLS)) {
                    for (ServerPlayer p : server.getPlayerList().getPlayers()) if (!p.isPassenger()) { sit(l, b.immutable(), p); return; }
                    seat = 5; // still getting off the last one
                    return;
                }
            }
        });
    }

    static void sit(ServerLevel l, BlockPos at, ServerPlayer p) {
        l.getBlockState(at).useWithoutItem(l, p, new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(at), Direction.UP, at, false));
    }

    static void run(MinecraftServer s, String command) { s.getCommands().performPrefixedCommand(s.createCommandSourceStack().withSuppressedOutput(), command); }

    static void kit(ServerPlayer p) {
        for (String i : List.of("remote_controller", "limb_positioner", "connector_block 4", "leg_joint 32", "large_foot 8", "claw_foot 8", "pilot_controls 4", "cord 16", "wire_mount 16")) run(p.level().getServer(), "give @a elysium_walkers:" + i);
        run(p.level().getServer(), "tp @a 0.5 " + (DECK + 1) + " 1.5 0 8");
    }

    static void choose(ServerPlayer p, Choice c) {
        ServerLevel l = p.level();
        var all = SubLevelContainer.getContainer(l);
        for (ServerSubLevel s : List.copyOf(all.getAllSubLevels())) all.removeSubLevel(s, SubLevelRemovalReason.REMOVED);
        for (BlockPos b : BlockPos.betweenClosed(START.offset(-9, 0, -9), START.offset(9, 16, 9))) if (!l.getBlockState(b).isAir()) l.setBlock(b, Blocks.AIR.defaultBlockState(), 2 | 16);
        if (c.kind.equals("clear")) return;
        boolean blocks = c.kind.equals("blocks");
        BlockPos core = blocks ? Film.mech(l, START) : c.kind.equals("quad") ? Trial.build(l, START, 4) : Zoo.build(l, START, c.kind, l.getRandom().nextLong());
        if (c.kind.equals("quad")) {
            BlockPos hand = START.offset(0, 5, 4);
            l.setBlock(hand, ElysiumWalkers.JOINT.defaultBlockState(), 3);
            for (int i = 1; i <= 3; i++) l.setBlock(hand.below(i), (i == 2 ? ElysiumWalkers.JOINT : Blocks.STRIPPED_SPRUCE_LOG).defaultBlockState(), 3);
        }
        if (blocks) { tell(p, "Right click the Connector Block, behind the seat, to stand it up. Then sit at the Pilot Controls."); return; }
        Trial.use(l, core);
        seat = 15;
        tell(p, "Walk, turn, sprint and jump as usual. [ and ] change gear, Page Up and Page Down the height, C walks sideways.");
        tell(p, switch (c.kind) {
            case "biped" -> "Hold 1 or 2 and look around: that arm follows. Hold 3 or 4 for the legs.";
            case "turret" -> "Hold 1 and look around: the turret follows. Hold 2 to 4 for the legs.";
            case "quad" -> "Hold 1 and look around: the arm follows. Hold 2 to 4 for the legs.";
            case "arm" -> "Walk as usual and it drags itself along. Hold 1 and look around to move the arm yourself.";
            default -> "Hold 1 to 4 and look around to move a leg by hand.";
        });
        tell(p, "On a Mac laptop, Page Up and Page Down are fn with the up and down arrows. All keys can be changed under Key Binds, Walkers.");
    }

    static void tell(ServerPlayer p, String text) { p.sendSystemMessage(net.minecraft.network.chat.Component.literal(text)); }

    static void set(ServerLevel l, int x, int y, int z, BlockState s) { l.setBlock(new BlockPos(x, y, z), s, 2); }

    /** Laid once; a world opened again only learns where its buttons are. */
    static void build(MinecraftServer server) {
        ServerLevel l = server.overworld();
        for (String rule : List.of("spawn_mobs false", "advance_time false", "advance_weather false")) run(server, "gamerule " + rule);
        run(server, "time set 3000");
        run(server, "weather clear");
        run(server, "setworldspawn 0 " + (DECK + 1) + " 1");
        boolean laid = l.getBlockState(new BlockPos(0, DECK, 0)).is(Blocks.SMOOTH_STONE);
        SimplexNoise n = new SimplexNoise(RandomSource.create(20));
        if (!laid) {
            // rolling land that starts level, and a mesa with broad uneven steps on this side and a cliff on the far one
            for (int x = -64; x <= 64; x++) for (int z = 36; z <= 150; z++) {
                double edge = Math.min(1, Math.min((z - 36) / 16.0, Math.min((150 - z) / 12.0, (64 - Math.abs(x)) / 12.0)));
                double roll = (n.getValue(x / 30.0, z / 30.0) + 0.4 * n.getValue(x / 11.0, z / 11.0) + 0.6) * 3;
                double far = Math.hypot(x - 14, z - 112) + 4 * n.getValue(x / 14.0 + 7, z / 14.0), step = z < 112 ? (32 - far) / 2 : far < 18 ? 9 : 0;
                int hills = (int) Math.round(Math.max(0, roll * edge)), mesa = (int) Math.floor(Math.clamp(step, 0, 9)), top = Math.max(hills, mesa);
                for (int y = 0; y < top; y++) set(l, x, G + y, z, (mesa > hills ? (y % 4 == 3 ? Blocks.RED_SANDSTONE : Blocks.TERRACOTTA) : y == top - 1 ? Blocks.GRASS_BLOCK : Blocks.DIRT).defaultBlockState());
            }
            for (int x = -10; x <= 10; x++) for (int z = -10; z <= 10; z++) {
                double d = Math.hypot(x, z);
                for (int y = G; y <= DECK; y++) if (d < 9.5 + (DECK - y) * 1.0) set(l, x, y, z, (y == DECK && d < 8.5 ? Blocks.SMOOTH_STONE : Blocks.STONE_BRICKS).defaultBlockState());
            }
        }
        run(server, "kill @e[type=text_display]");
        // A world from an older version has its buttons elsewhere.
        for (BlockPos b : BlockPos.betweenClosed(-8, DECK + 1, -8, 8, DECK + 2, 8)) if (l.getBlockState(b).is(Blocks.CHISELED_STONE_BRICKS) || l.getBlockState(b).is(Blocks.POLISHED_BLACKSTONE_BUTTON)) set(l, b.getX(), b.getY(), b.getZ(), Blocks.AIR.defaultBlockState());
        for (int i = 0; i < CHOICES.size(); i++) {
            Choice c = CHOICES.get(i);
            double turn = Math.toRadians(90 - (i - (CHOICES.size() - 1) / 2.0) * -20);
            int x = (int) Math.round(Math.cos(turn) * 6), z = (int) Math.round(Math.sin(turn) * 6);
            set(l, x, DECK + 1, z, Blocks.CHISELED_STONE_BRICKS.defaultBlockState());
            set(l, x, DECK + 2, z, Blocks.POLISHED_BLACKSTONE_BUTTON.defaultBlockState().setValue(ButtonBlock.FACE, AttachFace.FLOOR).setValue(ButtonBlock.FACING, Direction.NORTH));
            BUTTONS.put(new BlockPos(x, DECK + 2, z), c);
            label(server, x + 0.5, DECK + 3, z + 0.5, c.label, c.color, 0.55);
        }
        System.out.println("[arena] built");
    }

    static void label(MinecraftServer s, double x, double y, double z, String text, String color, double size) {
        run(s, String.format(Locale.ROOT, "summon minecraft:text_display %.2f %.2f %.2f {billboard:\"center\",background:-15198184,text:{text:\"%s\",color:\"%s\"},transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[0f,0f,0f],scale:[%.2ff,%.2ff,%.2ff]}}", x, y, z, text, color, size, size, size));
    }

    // ---- the client: makes the world on the first start ----

    private boolean asked;

    @Override
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (asked || !Boolean.getBoolean("arena.new") || !(mc.gui.screen() instanceof TitleScreen title)) return;
            asked = true;
            var settings = new LevelSettings("Mech practice", GameType.CREATIVE, new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false), true, WorldDataConfiguration.DEFAULT);
            mc.createWorldOpenFlows().createFreshLevel("mechs", settings, new WorldOptions(7, false, false), x -> x.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), title);
        });
    }
}
