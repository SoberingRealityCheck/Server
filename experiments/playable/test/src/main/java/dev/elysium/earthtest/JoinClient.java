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

    /** The place titles put up so far, by {@link dev.elysium.earthtest.mixin.TitlesMixin}. */
    public static final java.util.List<String> titles = new java.util.concurrent.CopyOnWriteArrayList<>();
    public static String told;

    /** The question being answered; the server asks one at a time. */
    private String number = "";
    private String shot, snap;
    private int snapTicks;
    private long snapSince;
    private int waited, still;
    private BlockPos torch;
    private long torchSince;
    private int frames, torchFrames, torchWaiting;

    @Override public void onInitializeClient() {
        if (OUT == null) return;
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            String text = message.getString();
            if (!text.startsWith(JoinTest.ASK)) return;
            Minecraft game = Minecraft.getInstance();
            game.execute(() -> {
                String[] asked = text.substring(JoinTest.ASK.length()).split(" ", 2);
                number = asked[0];
                String answer;
                try { answer = answer(game, asked[1].split(" ")); } catch (Exception broken) { answer = "broken: " + broken; }
                if (answer != null) say(game, answer);
            });
        });
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry.addLast(net.minecraft.resources.Identifier.fromNamespaceAndPath("earthtest", "frames"), (graphics, delta) -> frames++);
    }

    private void say(Minecraft game, String answer) { game.player.connection.sendChat(JoinTest.ANSWER + number + " " + answer); }

    private static ClientCubeWorld cubes(Minecraft game) { return (ClientCubeWorld) CubicLevel.of(game.level); }
    private static BlockPos pos(String[] words) { return new BlockPos(Integer.parseInt(words[1]), Integer.parseInt(words[2]), Integer.parseInt(words[3])); }

    private String answer(Minecraft game, String[] words) {
        return switch (words[0]) {
            case "ready" -> CubicLevel.of(game.level) instanceof ClientCubeWorld && loaded(game, game.player.blockPosition()) ? "yes" : "no";
            case "near" -> loaded(game, game.player.blockPosition().below(26)) && loaded(game, game.player.blockPosition().offset(24, -26, 24)) && loaded(game, game.player.blockPosition().offset(-24, -26, -24)) ? "yes" : "no";
            case "players" -> "" + game.level.players().size();
            case "block" -> BuiltInRegistries.BLOCK.getKey(game.level.getBlockState(pos(words)).getBlock()).toString();
            case "blocks" -> {
                int same = 0;
                String wrong = "";
                for (int i = 1; i < words.length; i += 4) {
                    String seen = answer(game, new String[]{"block", words[i], words[i + 1], words[i + 2]});
                    if (seen.equals(words[i + 3])) same++; else wrong = ", but " + seen + " at " + words[i] + " " + words[i + 1] + " " + words[i + 2] + " for " + words[i + 3];
                }
                yield same + " same" + wrong;
            }
            case "break" -> "" + game.gameMode.startDestroyBlock(pos(words), Direction.UP);
            case "place" -> "" + game.gameMode.useItemOn(game.player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(pos(words)).add(0, 0.5, 0), Direction.UP, pos(words), false));
            case "torch" -> { torch = pos(words).above(2); torchSince = System.nanoTime(); torchFrames = frames; torchWaiting = cubes(game).renderer().pendingCount(); yield answer(game, new String[]{"place", words[1], words[2], words[3]}).startsWith("Success") ? null : "not placed"; }
            case "inventory" -> { game.gui.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(game.player)); yield "open"; }
            case "close" -> { game.gui.setScreen(null); yield "closed"; }
            case "jei" -> jei();
            case "book" -> "" + game.player.getRecipeBook().getCollections().stream().mapToInt(c -> c.getRecipes().size()).sum();
            case "titles" -> titles.isEmpty() ? "none" : String.join(",", titles);
            case "shot" -> { shot = words[1]; waited = still = 0; yield null; }
            case "screen" -> game.gui.screen() == null ? "none" : game.gui.screen().getClass().getSimpleName();
            case "snap" -> { snap = words[1]; snapTicks = 0; snapSince = System.nanoTime(); yield null; }
            case "press" -> {
                for (var part : game.gui.screen().children()) if (part instanceof net.minecraft.client.gui.components.Button button && button.visible) { button.onPress(new net.minecraft.client.input.KeyEvent(0, 0, 0)); yield "pressed"; }
                yield "no button";
            }
            case "bye" -> { say(game, "bye"); SurvivalTest.log("RESULT PASS"); game.execute(game::stop); yield null; }
            default -> "what?";
        };
    }

    /** Whether JEI, the recipe viewer, runs: it is for operators alone. */
    private static String jei() {
        try {
            var runtime = (java.util.Optional<?>) Class.forName("mezz.jei.common.Internal").getMethod("getOptionalJeiRuntime").invoke(null);
            return runtime.isPresent() ? "on" : "off";
        } catch (ClassNotFoundException absent) { return "absent"; } catch (ReflectiveOperationException broken) { return "broken: " + broken; }
    }

    /** Land sent by the server: below ground so any block below will do; a sunken court is some 90 deep. */
    private static boolean loaded(Minecraft game, BlockPos pos) {
        for (int down = 1; down < 120; down++) if (!game.level.getBlockState(pos.below(down)).isAir()) return true;
        return false;
    }

    private void tick(Minecraft game) {
        // A few frames on, so that the picture shows what is on the screen now.
        if (snap != null && ++snapTicks > 25 && System.nanoTime() - snapSince > 1_500_000_000L) {
            Screenshot.grab(new File(OUT), snap + ".png", game.gameRenderer.mainRenderTarget(), 1, saved -> {});
            snap = null;
            say(game, answer(game, new String[]{"screen"}));
        }
        if (torch != null && game.level != null) {
            int light = game.level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, torch);
            long ms = (System.nanoTime() - torchSince) / 1_000_000;
            if (light >= 13 || ms > 60_000) { torch = null; say(game, light + " after " + ms + " in " + (frames - torchFrames) + " frames behind " + torchWaiting + " cubes at " + game.getFps() + " fps"); }
        }
        if (shot == null || game.level == null) return;
        var cubes = cubes(game);
        still = cubes == null || cubes.renderer().pendingCount() == 0 ? still + 1 : 0;  // null: the Nether has no cubes
        if (++waited < LEAST || still < 40 && waited < LONGEST) return;
        Screenshot.grab(new File(OUT), shot + ".png", game.gameRenderer.mainRenderTarget(), 1, saved -> {});
        say(game, "taken after " + waited + " ticks" + (cubes == null ? "" : ", far " + cubes.far().drawnCount() + " of " + cubes.far().columnCount()));
        shot = null;
    }
}
