package dev.elysium.earth;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.elysium.atlas.travel.Passage;
import io.github.pirut.chunks3.CubicEvents;
import io.github.pirut.chunks3.ServerCubeWorld;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.Event;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Util;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;

/**
 * {@code /atlas goto LAT LON} and {@code /atlas here} on the true-size Earth. The atlas mod has both for its own smaller
 * world; registered after it, these take their place. A pair copied from a map, such as {@code 35.6870, -105.9378} or
 * {@code 35.6870° N, 105.9378° W}, works too.
 */
final class EarthCommands {
    /** The part of the map frame that North America's tiles fill (elysium-tiles/FORMAT.md), less a view's width. */
    private static final double WEST = -6.1e6, EAST = 4.9e6, NORTH = -6.1e6, SOUTH = 4.1e6;
    private static final int REACH = 32;
    private static final Pattern PAIR = Pattern.compile("(-?\\d+(?:\\.\\d+)?)\\s*°?\\s*([NS]?)[\\s,]+(-?\\d+(?:\\.\\d+)?)\\s*°?\\s*([EW]?)", Pattern.CASE_INSENSITIVE);
    private static final Identifier LATE = Identifier.fromNamespaceAndPath("elysium_earth", "late");

    private EarthCommands() {}

    static void register() {
        CommandRegistrationCallback.EVENT.addPhaseOrdering(Event.DEFAULT_PHASE, LATE);
        CommandRegistrationCallback.EVENT.register(LATE, (dispatcher, registry, side) -> dispatcher.register(
                Commands.literal("atlas").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .then(Commands.literal("here").executes(c -> here(c.getSource())))
                        .then(Commands.literal("goto")
                                .then(Commands.argument("lat", DoubleArgumentType.doubleArg(-90, 90))
                                        .then(Commands.argument("lon", DoubleArgumentType.doubleArg(-180, 180))
                                                .executes(c -> go(c.getSource(), DoubleArgumentType.getDouble(c, "lat"), DoubleArgumentType.getDouble(c, "lon")))))
                                .then(Commands.argument("place", StringArgumentType.greedyString())
                                        .executes(c -> go(c.getSource(), StringArgumentType.getString(c, "place")))))));
    }

    private static int here(CommandSourceStack source) {
        ServerCubeWorld cubes = EarthSpawn.cubes(source.getLevel());
        if (cubes == null) return fail(source, "This place has no latitude and longitude.");
        String text = cubes.generator().describe(BlockPos.containing(source.getPosition()));
        source.sendSuccess(() -> Component.literal(text), false);
        return 1;
    }

    private static int go(CommandSourceStack source, String place) throws CommandSyntaxException {
        Matcher m = PAIR.matcher(place.strip());
        if (!m.matches()) return fail(source, "Give a latitude and a longitude, such as 35.6870 -105.9378.");
        double lat = Double.parseDouble(m.group(1)), lon = Double.parseDouble(m.group(3));
        if (m.group(2).equalsIgnoreCase("S")) lat = -Math.abs(lat);
        if (m.group(4).equalsIgnoreCase("W")) lon = -Math.abs(lon);
        if (Math.abs(lat) > 90 || Math.abs(lon) > 180) return fail(source, "Latitude goes to 90 and longitude to 180.");
        return go(source, lat, lon);
    }

    private static int go(CommandSourceStack source, double lat, double lon) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        ServerCubeWorld cubes = EarthSpawn.cubes(source.getServer().overworld());
        if (cubes == null) return fail(source, "The overworld here is not the true-size Earth.");
        double[] at = WorldFrame.toBlock(lon, lat);
        if (!(at[0] > WEST && at[0] < EAST && at[1] > NORTH && at[1] < SOUTH))
            return fail(source, "The map only covers North America so far.");
        int x = (int) Math.floor(at[0]), z = (int) Math.floor(at[1]);
        source.sendSuccess(() -> Component.literal(String.format(Locale.ROOT, "Getting %.4f, %.4f ready...", lat, lon)).withStyle(ChatFormatting.GRAY), false);
        // The land there may still have to be fetched: waited for off the server thread, which then only asks for its cubes.
        CompletableFuture<Void> ground = CompletableFuture.runAsync(() -> EarthSpawn.ready(cubes, x, z, REACH), Util.ioPool()).thenCompose(near -> cubes.readyGround(x, z));
        ServerLevel to = source.getServer().overworld();
        Passage.go(player, to, () -> {
            if (ground.isCompletedExceptionally()) return Passage.Look.shut(Component.literal("The map of that place did not arrive. Try again in a moment."));
            if (!ground.isDone()) return Passage.Look.LATER;
            int top = Math.max(cubes.generator().surfaceY(x, z), cubes.generator().waterY(x, z));
            if (!Passage.ready(to, new BlockPos(x, top, z))) return Passage.Look.LATER;
            Vec3 stand = CubicEvents.standOn(cubes, x, z);
            return Passage.Look.open(new TeleportTransition(to, stand, Vec3.ZERO, CubicEvents.lookOut(cubes, stand, player.getYRot()), 0,
                    arrived -> source.sendSuccess(() -> Component.literal(cubes.generator().describe(BlockPos.containing(stand))), false)));
        });
        return 1;
    }

    private static int fail(CommandSourceStack source, String why) {
        source.sendFailure(Component.literal(why));
        return 0;
    }
}
