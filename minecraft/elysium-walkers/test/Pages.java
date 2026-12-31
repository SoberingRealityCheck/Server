import com.zurrtum.create.client.ponder.foundation.*;
import com.zurrtum.create.client.ponder.foundation.registration.PonderLocalization;
import com.zurrtum.create.client.ponder.foundation.ui.PonderUI;
import com.zurrtum.create.catnip.data.Couple;
import dev.elysium.walkers.ElysiumWalkers;
import java.nio.file.*;
import java.util.*;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.*;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.*;
import net.minecraft.resources.Identifier;
import net.minecraft.world.Difficulty;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

/** Opens each of our Ponder pages in the real client and leafs through it: a picture every {@code pages.step} ticks. Writes the words to words.json. */
public final class Pages implements ClientModInitializer {
    static final List<String> ITEMS = List.of(System.getProperty("pages.items", "connector_block,leg_joint,small_foot,pilot_controls,limb_positioner,remote_controller,wire_mount,amethyst_link").split(","));
    static final int STEP = Integer.getInteger("pages.step", 30);
    static final Set<String> SEEN = new HashSet<>();
    int frames, t = -1, item = -1, scene, time, wait; boolean asked, good = true; PonderUI ui;

    static void say(String s) { System.out.println("[film] " + s); }
    @Override public void onInitializeClient() { net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents.COLLECT_SUBMITS.register(c -> frames++); ClientTickEvents.END_CLIENT_TICK.register(mc -> { try { tick(mc); } catch (Throwable e) { e.printStackTrace(); say("RESULT FAIL " + e); mc.stop(); } }); }

    void tick(Minecraft mc) throws Exception {
        if (!asked && mc.gui.screen() instanceof TitleScreen title) {
            asked = true;
            var settings = new LevelSettings("film", GameType.CREATIVE, new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false), true, WorldDataConfiguration.DEFAULT);
            mc.createWorldOpenFlows().createFreshLevel("film", settings, new WorldOptions(7, false, false), l -> l.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), title);
        }
        if (item >= ITEMS.size() || mc.level == null || mc.player == null || ++t < 20) return;
        if (item < 0) { next(mc); return; }
        if (frames < wait) return;
        PonderScene s = ui.getActiveScene();
        if (time >= 0) {
            String name = s.getId().getPath();
            Screenshot.grab(mc.gameDirectory, String.format("%s_%04d.png", name, time), mc.gameRenderer.mainRenderTarget(), 1, m -> {});
        }
        if (time >= s.getTotalTime()) {
            say("ok   " + s.getId() + " " + s.getTotalTime() + " ticks, " + s.getKeyframeCount() + " chapters: " + s.getTitle());
            SEEN.add(s.getId().getPath());
            do {
                scene++;
                List<PonderScene> all = scenes();
                if (scene >= all.size()) { next(mc); return; }
                turn();
            } while (SEEN.contains(ui.getActiveScene().getId().getPath()));
            time = 0; wait = frames + 8;
            return;
        }
        time = Math.min(s.getTotalTime(), time + STEP);
        ui.seekToTime(time);
        wait = frames + 2;
    }

    @SuppressWarnings("unchecked") List<PonderScene> scenes() throws Exception { var f = PonderUI.class.getDeclaredField("scenes"); f.setAccessible(true); return (List<PonderScene>) f.get(ui); }
    void turn() throws Exception { var m = PonderUI.class.getDeclaredMethod("scroll", boolean.class); m.setAccessible(true); m.invoke(ui, true); }

    void next(Minecraft mc) throws Exception {
        if (++item >= ITEMS.size()) { words(mc); say("RESULT " + (good ? "PASS" : "FAIL")); mc.stop(); return; }
        ui = PonderUI.of(new ItemStack(BuiltInRegistries.ITEM.getValue(ElysiumWalkers.id(ITEMS.get(item)))));
        mc.setScreenAndShow(ui);
        scene = 0; time = 0; wait = frames + 12;
    }

    /** Every text the pages use, as the language file should have it. */
    void words(Minecraft mc) throws Exception {
        PonderLocalization all = (PonderLocalization) PonderIndex.getLangAccess();
        Map<String, String> out = new TreeMap<>();
        for (var e : all.specific.entrySet()) if (e.getKey().getNamespace().equals("elysium_walkers")) e.getValue().forEach((k, v) -> out.put("elysium_walkers.ponder." + e.getKey().getPath() + "." + k, v));
        for (var e : all.tag.entrySet()) if (e.getKey().getNamespace().equals("elysium_walkers")) { out.put("elysium_walkers.ponder.tag." + e.getKey().getPath(), e.getValue().getFirst()); out.put("elysium_walkers.ponder.tag." + e.getKey().getPath() + ".description", e.getValue().getSecond()); }
        Files.writeString(Path.of("words.json"), new com.google.gson.GsonBuilder().disableHtmlEscaping().setPrettyPrinting().create().toJson(out));
        for (var e : out.entrySet()) if (!e.getValue().equals(net.minecraft.locale.Language.getInstance().getOrDefault(e.getKey()))) { if (good) say("FAIL language file lacks or differs: " + e.getKey()); good = false; }
    }
}
