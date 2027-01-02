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
 *  block NAME BLOCK[state] | use NAME ITEM | sneakuse NAME ITEM | entity NAME TYPE{nbt} METHOD | screen NAME CLASS | jei NAME ITEM | do COMMAND
 *  made NAME BLOCK CLASS     build the screen by hand from the block placed (for what needs a whole railway or lift to open)
 *  menu NAME BLOCK METHOD    open one of Create's menus from the block's METHOD
 *  wait TICKS | open NAME     use the last block again
 *  mouse X Y                 where the mouse is from now on, from the middle of the window in gui pixels */
public class ScreenTour implements ClientModInitializer {
    private List<String> lines;
    private int at, wait;
    private boolean asked;
    private String shot;
    private double mouseX, mouseY;

    public void onInitializeClient() {
        try { lines = Files.readAllLines(Path.of(System.getProperty("tour.script"))).stream().map(String::strip).filter(l -> !l.isEmpty() && !l.startsWith("#")).toList(); } catch (Exception e) { throw new IllegalStateException(e); }
        ClientTickEvents.END_CLIENT_TICK.register(mc -> { try { tick(mc); } catch (Throwable t) { log("FAIL " + t); t.printStackTrace(); shot = null; } });
    }
    private static void log(String s) { System.out.println("[tour] " + s); }
    private static ItemStack item(String id) { return new ItemStack(BuiltInRegistries.ITEM.getOptional(Identifier.parse(id)).orElseThrow(() -> new IllegalArgumentException("no item " + id))); }

    /** The class's first constructor whose every argument can be found or made up. */
    private static Screen make(Class<?> c, Object block, BlockPos pos) throws ReflectiveOperationException {
        Minecraft mc = Minecraft.getInstance();
        next: for (var k : c.getConstructors()) {
            Object[] args = new Object[k.getParameterCount()];
            for (int i = 0; i < args.length; i++) {
                Class<?> t = k.getParameterTypes()[i];
                if (t.isInstance(block)) args[i] = block;
                else if (t == BlockPos.class) args[i] = pos;
                else if (t == String.class) args[i] = "Ground";
                else if (t == ItemStack.class) args[i] = mc.player.getMainHandItem();
                else if (t == InteractionHand.class) args[i] = InteractionHand.MAIN_HAND;
                else if (t == net.minecraft.client.multiplayer.ClientAdvancements.class) args[i] = mc.getConnection().getAdvancements();
                else if (t.isEnum()) args[i] = t.getEnumConstants()[0];
                else try { args[i] = t.getConstructor().newInstance(); } catch (ReflectiveOperationException e) { continue next; }
            }
            return (Screen) k.newInstance(args);
        }
        throw new IllegalArgumentException("can't make " + c);
    }

    private void tick(Minecraft mc) throws Exception {
        if (!asked) {
            if (!(mc.gui.screen() instanceof TitleScreen title)) return;
            asked = true; wait = 80;
            mc.createWorldOpenFlows().createFreshLevel("tour", new LevelSettings("tour", GameType.CREATIVE, new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false), true, WorldDataConfiguration.DEFAULT),
                new WorldOptions(1, false, false), l -> l.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), title);
            return;
        }
        var server = mc.getSingleplayerServer();
        if (mc.player == null || server == null) return;
        var window = mc.getWindow();
        for (String axis : List.of("xpos", "ypos")) {   // the window has no focus under xvfb, so the real cursor says nothing
            var f = net.minecraft.client.MouseHandler.class.getDeclaredField(axis); f.setAccessible(true);
            f.setDouble(mc.mouseHandler, axis.equals("xpos") ? window.getScreenWidth() / 2.0 + mouseX * window.getGuiScale() : window.getScreenHeight() / 2.0 + mouseY * window.getGuiScale());
        }
        if (wait-- > 0) return;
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
        if (a[0].equals("mouse")) { mouseX = Double.parseDouble(a[1]); mouseY = Double.parseDouble(a[2]); return; }
        if (a[0].equals("wait")) { wait = Integer.parseInt(a[1]); return; }
        shot = a[1]; wait = 25;
        BlockPos pos = p.blockPosition().offset(0, 0, 2);
        switch (a[0]) {
            case "block", "made", "menu" -> {
                String block = a[2].split(" ")[0];
                server.executeBlocking(() -> {
                    server.getCommands().performPrefixedCommand(say, "setblock " + pos.getX() + " " + pos.getY() + " " + pos.getZ() + " air");
                    server.getCommands().performPrefixedCommand(say, "setblock " + pos.getX() + " " + pos.getY() + " " + pos.getZ() + " " + block);
                    p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                });
                for (int i = 0; i < 60 && mc.level.getBlockState(pos) != p.level().getBlockState(pos); i++) { at--; shot = null; wait = 8; lines = new java.util.ArrayList<>(lines); lines.set(at, a[0].equals("block") ? "open " + a[1] : a[0] + "2 " + a[1] + " " + a[2].split(" ")[1]); return; }
            }
            case "open" -> mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(pos).add(0, 0.3, -0.5), Direction.NORTH, pos, false));
            case "use" -> { server.executeBlocking(() -> p.setItemInHand(InteractionHand.MAIN_HAND, item(a[2]))); lines = new java.util.ArrayList<>(lines); lines.set(--at, "used " + a[1]); shot = null; wait = 8; }
            case "sneakuse" -> { server.executeBlocking(() -> p.setItemInHand(InteractionHand.MAIN_HAND, item(a[2]))); lines = new java.util.ArrayList<>(lines); lines.set(--at, "sneakused " + a[1]); shot = null; wait = 8; }
            case "sneakused" -> {
                var in = mc.player.input.keyPresses;
                mc.player.input.keyPresses = new net.minecraft.world.entity.player.Input(in.forward(), in.backward(), in.left(), in.right(), in.jump(), true, in.sprint());
                mc.player.setShiftKeyDown(true); server.executeBlocking(() -> p.setShiftKeyDown(true));
                mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
            }
            case "made2" -> mc.gui.setScreen(make(Class.forName(a[2]), mc.level.getBlockEntity(pos), pos));
            case "menu2" -> server.executeBlocking(() -> {
                Object be = p.level().getBlockEntity(pos);
                com.zurrtum.create.foundation.gui.menu.MenuProvider menu = (id, inventory, player, buf) -> {
                    try {
                        for (var m : be.getClass().getMethods()) if (m.getName().equals(a[2]) && m.getParameterCount() == 4 && !m.isBridge()) return (com.zurrtum.create.foundation.gui.menu.MenuBase<?>) m.invoke(be, id, inventory, player, buf);
                    } catch (ReflectiveOperationException x) { throw new IllegalStateException(x); }
                    throw new IllegalArgumentException(a[2]);
                };
                menu.openHandledScreen(p);
            });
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
                else mc.gui.setScreen(make(Class.forName(a[2]), null, pos));
            }
            case "jei" -> {
                var rt = mezz.jei.common.Internal.getJeiRuntime();
                rt.getRecipesGui().show(rt.getJeiHelpers().getFocusFactory().createFocus(mezz.jei.api.recipe.RecipeIngredientRole.OUTPUT, mezz.jei.api.constants.VanillaTypes.ITEM_STACK, item(a[2])));
            }
            default -> throw new IllegalArgumentException(a[0]);
        }
    }
}
