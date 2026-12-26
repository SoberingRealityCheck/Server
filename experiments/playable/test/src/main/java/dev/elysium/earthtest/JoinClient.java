package dev.elysium.earthtest;

import io.github.pirut.chunks3.CubicLevel;
import io.github.pirut.chunks3.client.ClientCubeWorld;
import java.io.File;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** -Dearthtest.guest=DIR: a real client that answers {@link JoinTest}'s questions; pictures go to DIR/screenshots. */
public final class JoinClient implements ClientModInitializer {
    private static final String OUT = System.getProperty("earthtest.guest");
    /** The least and most ticks a picture waits for the land in sight. */
    private static final int LEAST = 100, LONGEST = Integer.getInteger("earthtest.wait", 1200);

    private String shot;
    private int waited, still;

    @Override public void onInitializeClient() {
        if (OUT == null) return;
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            String text = message.getString();
            if (!text.startsWith(JoinTest.ASK)) return;
            Minecraft game = Minecraft.getInstance();
            game.execute(() -> {
                String answer;
                try { answer = answer(game, text.substring(JoinTest.ASK.length()).split(" ")); } catch (Exception broken) { answer = "broken: " + broken; }
                if (answer != null) say(game, answer);
            });
        });
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    private static void say(Minecraft game, String answer) { game.player.connection.sendChat(JoinTest.ANSWER + answer); }

    private static ClientCubeWorld cubes(Minecraft game) { return (ClientCubeWorld) CubicLevel.of(game.level); }
    private static BlockPos pos(String[] words) { return new BlockPos(Integer.parseInt(words[1]), Integer.parseInt(words[2]), Integer.parseInt(words[3])); }

    private String answer(Minecraft game, String[] words) {
        return switch (words[0]) {
            case "ready" -> CubicLevel.of(game.level) instanceof ClientCubeWorld && loaded(game, game.player.blockPosition()) ? "yes" : "no";
            case "near" -> loaded(game, game.player.blockPosition().below(26)) && loaded(game, game.player.blockPosition().offset(24, -26, 24)) && loaded(game, game.player.blockPosition().offset(-24, -26, -24)) ? "yes" : "no";
            case "players" -> "" + game.level.players().size();
            case "block" -> BuiltInRegistries.BLOCK.getKey(game.level.getBlockState(pos(words)).getBlock()).toString();
            case "break" -> "" + game.gameMode.startDestroyBlock(pos(words), Direction.UP);
            case "place" -> "" + game.gameMode.useItemOn(game.player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(pos(words)).add(0, 0.5, 0), Direction.UP, pos(words), false));
            case "shot" -> { shot = words[1]; waited = still = 0; yield null; }
            case "bye" -> { say(game, "bye"); SurvivalTest.log("RESULT PASS"); game.execute(game::stop); yield null; }
            default -> "what?";
        };
    }

    /** Land sent by the server: below ground nothing is air that far down but caves, so any of three blocks will do. */
    private static boolean loaded(Minecraft game, BlockPos pos) {
        for (int down = 1; down < 40; down++) if (!game.level.getBlockState(pos.below(down)).isAir()) return true;
        return false;
    }

    private void tick(Minecraft game) {
        if (shot == null || game.level == null) return;
        var cubes = cubes(game);
        still = cubes.renderer().pendingCount() == 0 ? still + 1 : 0;
        if (++waited < LEAST || still < 40 && waited < LONGEST) return;
        Screenshot.grab(new File(OUT), shot + ".png", game.gameRenderer.mainRenderTarget(), 1, saved -> {});
        say(game, "taken after " + waited + " ticks, far " + cubes.far().drawnCount() + " of " + cubes.far().columnCount());
        shot = null;
    }
}
