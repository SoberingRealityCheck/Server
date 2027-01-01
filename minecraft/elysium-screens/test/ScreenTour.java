import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Opens one screen after another in a flat world and photographs each. Lines of the script:
 *  block NAME BLOCK[state] | use NAME ITEM | entity NAME TYPE{nbt} METHOD | screen NAME CLASS | jei NAME ITEM | do COMMAND */
public class ScreenTour implements ClientModInitializer {
    private List<String> lines;
    private int at, wait;
    private boolean asked;
    private String shot;

    public void onInitializeClient() {
        try { lines = Files.readAllLines(Path.of(System.getProperty("tour.script"))).stream().map(String::strip).filter(l -> !l.isEmpty() && !l.startsWith("#")).toList(); } catch (Exception e) { throw new IllegalStateException(e); }
        ClientTickEvents.END_CLIENT_TICK.register(mc -> { try { tick(mc); } catch (Throwable t) { log("FAIL " + t); t.printStackTrace(); shot = null; } });
    }
    private static void log(String s) { System.out.println("[tour] " + s); }
    private static ItemStack item(String id) { return new ItemStack(BuiltInRegistries.ITEM.getOptional(Identifier.parse(id)).orElseThrow(() -> new IllegalArgumentException("no item " + id))); }

    private void tick(Minecraft mc) throws Exception {
        if (!asked) {
            if (!(mc.gui.screen() instanceof TitleScreen title)) return;
            asked = true; wait = 80;
            mc.createWorldOpenFlows().createFreshLevel("tour", new LevelSettings("tour", GameType.CREATIVE, new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false), true, WorldDataConfiguration.DEFAULT),
                new WorldOptions(1, false, false), l -> l.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), title);
            return;
        }
        var server = mc.getSingleplayerServer();
        if (mc.player == null || server == null || wait-- > 0) return;
        if (shot != null) {
            Screen open = mc.gui.screen();
            log((open == null ? "NONE " : "ok   ") + shot + "  " + (open == null ? "" : open.getClass().getName()));
            Screenshot.grab(mc.gameDirectory, shot + ".png", mc.gameRenderer.mainRenderTarget(), 1, m -> {});
            shot = null; wait = 4; return;
        }
        if (mc.gui.screen() != null) { if (mc.player.containerMenu != mc.player.inventoryMenu) mc.player.closeContainer(); mc.gui.setScreen(null); wait = 4; return; }
        if (at >= lines.size()) { if (at++ == lines.size()) { log("DONE"); mc.stop(); } return; }
        String[] a = lines.get(at++).split("\\s+", 3);
        ServerPlayer p = server.getPlayerList().getPlayers().getFirst();
        var say = server.createCommandSourceStack().withSuppressedOutput();
        if (a[0].equals("do")) { String c = lines.get(at - 1).substring(3); server.executeBlocking(() -> server.getCommands().performPrefixedCommand(say, c)); wait = 10; return; }
        shot = a[1]; wait = 25;
        BlockPos pos = p.blockPosition().offset(0, 0, 2);
        switch (a[0]) {
            case "block" -> {
                server.executeBlocking(() -> {
                    server.getCommands().performPrefixedCommand(say, "setblock " + pos.getX() + " " + pos.getY() + " " + pos.getZ() + " air");
                    server.getCommands().performPrefixedCommand(say, "setblock " + pos.getX() + " " + pos.getY() + " " + pos.getZ() + " " + a[2]);
                    p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                });
                for (int i = 0; i < 60 && mc.level.getBlockState(pos) != p.level().getBlockState(pos); i++) { at--; shot = null; wait = 8; lines = new java.util.ArrayList<>(lines); lines.set(at, "open " + a[1]); return; }
            }
            case "open" -> mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(pos).add(0, 0.3, -0.5), Direction.NORTH, pos, false));
            case "use" -> { server.executeBlocking(() -> p.setItemInHand(InteractionHand.MAIN_HAND, item(a[2]))); lines = new java.util.ArrayList<>(lines); lines.set(--at, "used " + a[1]); shot = null; wait = 8; }
            case "used" -> mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
            case "entity" -> server.executeBlocking(() -> {
                server.getCommands().performPrefixedCommand(say, "kill @e[type=!player]");
                int cut = a[2].lastIndexOf(' '); String type = a[2].substring(0, cut), how = a[2].substring(cut + 1), id = type.replaceAll("\\{.*", "");
                server.getCommands().performPrefixedCommand(say, ("summon " + id + " " + p.getX() + " " + p.getY() + " " + (p.getZ() + 3) + " " + type.substring(id.length())).strip());
                Entity e = p.level().getEntities(p, p.getBoundingBox().inflate(8), x -> BuiltInRegistries.ENTITY_TYPE.getKey(x.getType()).toString().equals(id) && x.isAlive()).getFirst();
                if (e instanceof net.minecraft.world.entity.TamableAnimal t) t.tame(p);
                try {
                    if (how.equals("interact")) { p.setShiftKeyDown(true); log("interact " + e.interact(p, InteractionHand.MAIN_HAND, Vec3.ZERO)); p.setShiftKeyDown(false); }
                    else for (var m : e.getClass().getMethods()) if (m.getName().equals(how) && m.getParameterCount() == 1 && m.getParameterTypes()[0].isAssignableFrom(ServerPlayer.class)) { m.invoke(e, p); break; }
                } catch (ReflectiveOperationException x) { throw new IllegalStateException(x); }
            });
            case "screen" -> {
                if (a[2].equals("inventory")) mc.gui.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player));
                else mc.gui.setScreen((Screen) Class.forName(a[2]).getConstructor().newInstance());
            }
            case "jei" -> {
                var rt = mezz.jei.common.Internal.getJeiRuntime();
                rt.getRecipesGui().show(rt.getJeiHelpers().getFocusFactory().createFocus(mezz.jei.api.recipe.RecipeIngredientRole.OUTPUT, mezz.jei.api.constants.VanillaTypes.ITEM_STACK, item(a[2])));
            }
            default -> throw new IllegalArgumentException(a[0]);
        }
    }
}
