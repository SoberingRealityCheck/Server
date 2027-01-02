import dev.elysium.striders.Giant;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.monster.Strider;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/**
 * Plays directions, one a line, in a new single-player world:
 *   do COMMAND          as the server                    wait TICKS
 *   shot NAME           a picture                        film NAME FRAMES [EVERY]
 *   view first|back|front                                face YAW PITCH
 *   key forward|sneak on|off                             use   right-click the nearest strider, as the server sees it
 *   tell WORDS          where the nearest strider is     check ridden|afoot|low|tall|over X|height Y|state N|saddled B|hung N|near D
 *   give ITEM|nothing    into the hand
 */
public class Trial implements ClientModInitializer {
    private List<String> lines;
    private int at, pause, frames, every, frame, failed;
    private String reel;
    private boolean asked;

    @Override
    public void onInitializeClient() {
        try { lines = Files.readAllLines(Path.of(System.getProperty("trial.script"))); } catch (Exception e) { throw new IllegalStateException(e); }
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    private static void log(String s) { System.out.println("[trial] " + s); }

    private static Strider nearest(IntegratedServer server) {
        var p = server.getPlayerList().getPlayers().getFirst();
        Strider best = null;
        if (p.getVehicle() instanceof Strider s) return s;
        for (Entity e : p.level().getEntities(EntityTypes.STRIDER, p.getBoundingBox().inflate(40), Entity::isAlive))
            if (best == null || e.distanceTo(p) < best.distanceTo(p)) best = (Strider) e;
        return best;
    }

    private void tick(Minecraft mc) {
        if (!asked && mc.gui.screen() instanceof TitleScreen title) {
            asked = true;
            var settings = new LevelSettings("trial", GameType.CREATIVE, new LevelSettings.DifficultySettings(Difficulty.NORMAL, false, false), true, WorldDataConfiguration.DEFAULT);
            mc.createWorldOpenFlows().createFreshLevel("trial", settings, new WorldOptions(Long.getLong("trial.seed", 7), true, false), WorldPresets::createNormalWorldDimensions, title);
            return;
        }
        IntegratedServer server = mc.getSingleplayerServer();
        if (mc.level == null || mc.player == null || server == null) return;
        if (reel != null && ++frame % every == 0) {
            Screenshot.grab(mc.gameDirectory, String.format("%s-%03d.png", reel, frame / every), mc.gameRenderer.mainRenderTarget(), 1, m -> {});
            if (frame / every >= frames) reel = null;
        }
        if (reel != null || pause-- > 0) return;
        pause = 0;
        while (at < lines.size()) {
            String line = lines.get(at++).strip();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] w = line.split("\\s+", 2);
            String rest = w.length > 1 ? w[1] : "";
            String[] a = rest.split("\\s+");
            switch (w[0]) {
                case "do" -> server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), rest));
                case "wait" -> pause = Integer.parseInt(rest);
                case "shot" -> Screenshot.grab(mc.gameDirectory, rest + ".png", mc.gameRenderer.mainRenderTarget(), 1, m -> {});
                case "film" -> { reel = a[0]; frames = Integer.parseInt(a[1]); every = a.length > 2 ? Integer.parseInt(a[2]) : 1; frame = 0; }
                case "view" -> mc.options.setCameraType(rest.equals("back") ? CameraType.THIRD_PERSON_BACK : rest.equals("front") ? CameraType.THIRD_PERSON_FRONT : CameraType.FIRST_PERSON);
                case "face" -> { mc.player.setYRot(Float.parseFloat(a[0])); mc.player.setXRot(Float.parseFloat(a[1])); }
                case "key" -> (a[0].equals("sneak") ? mc.options.keyShift : mc.options.keyUp).setDown(a[1].equals("on"));
                case "give" -> server.execute(() -> server.getPlayerList().getPlayers().getFirst().setItemInHand(InteractionHand.MAIN_HAND,
                        rest.equals("nothing") ? net.minecraft.world.item.ItemStack.EMPTY : new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(net.minecraft.resources.Identifier.parse(rest)))));
                case "use" -> server.execute(() -> log("use: " + nearest(server).mobInteract(server.getPlayerList().getPlayers().getFirst(), InteractionHand.MAIN_HAND)));
                case "tell", "check" -> server.execute(() -> look(server, w[0].equals("check") ? a : null, rest));
                default -> throw new IllegalStateException(line);
            }
            if (pause > 0 || reel != null) return;
        }
        if (at == lines.size()) {
            at++;
            server.execute(() -> { log(failed == 0 ? "RESULT PASS" : "RESULT FAIL " + failed); mc.execute(mc::stop); });
        }
    }

    private void look(IntegratedServer server, String[] want, String rest) {
        var p = server.getPlayerList().getPlayers().getFirst();
        Strider s = nearest(server);
        if (s == null) { log(rest + ": no strider"); if (want != null) failed++; return; }
        Vec3 at = s.position();
        String is = String.format(Locale.ROOT, "strider %.1f %.2f %.1f size %.2f x %.2f, lava %s, cold %s; player %.1f %.2f %.1f health %.0f on %s", at.x, at.y, at.z, s.getBbWidth(), s.getBbHeight(),
                s.isInLava(), s.isSuffocating(), p.getX(), p.getY(), p.getZ(), p.getHealth(), p.getVehicle());
        if (want == null) { log(rest + ": " + is); return; }
        float h = ((Giant) s).elysium$height(1);
        boolean ok = switch (want[0]) {
            case "ridden" -> p.getVehicle() == s;
            case "afoot" -> p.getVehicle() == null && p.onGround() && !p.isInLava();
            case "low" -> h < Giant.STAND - 1;
            case "tall" -> h > Giant.STAND - 0.1;
            case "over" -> at.x > Double.parseDouble(want[1]);
            case "state" -> ((Giant) s).elysium$state() == Integer.parseInt(want[1]);
            case "saddled" -> s.isSaddled() == Boolean.parseBoolean(want[1]);
            case "hung" -> ((Giant) s).elysium$finery().items().size() == Integer.parseInt(want[1]);
            case "near" -> s.distanceTo(p) < Double.parseDouble(want[1]);
            case "height" -> Math.abs(at.y - Double.parseDouble(want[1])) < 0.3;
            default -> throw new IllegalStateException(rest);
        };
        if (!ok) failed++;
        log((ok ? "ok   " : "FAIL ") + rest + ": " + is);
    }
}
