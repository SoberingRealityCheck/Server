import com.teamtea.eclipticseasons.common.core.solar.SolarDataManager;
import dev.elysium.earth.EarthSpawn;
import dev.elysium.earth.Land;
import dev.elysium.guide.Almanac;
import dev.elysium.guide.ElysiumGuide;
import dev.elysium.guide.Progress;
import io.github.pirut.chunks3.CubicLevel;
import io.github.pirut.chunks3.client.ClientCubeWorld;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/** Plays a list of directions (see run.py) in a new single-player 1:1 world and photographs what they say. */
public class Stage implements ClientModInitializer {
    private List<String> lines;
    private int at;
    private long until, since;
    private boolean asked, use;
    private Entity watched;
    private Vec3 ride, rode;
    private long rodeAt;

    @Override
    public void onInitializeClient() {
        try { lines = Files.readAllLines(Path.of(System.getProperty("stage.script"))); } catch (Exception e) { throw new IllegalStateException(e); }
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    /** The port of the world another client shows (`lan`), for the second player of run.py --guest. It can only do what a player can: no `do` or `go`. */
    private static final String GUEST = System.getProperty("stage.guest");

    private static void log(String s) { System.out.println("[stage] " + s); }

    private void tick(Minecraft mc) {
        if (!asked && mc.level == null && !(mc.gui.screen() instanceof TitleScreen) && at > 0 && mc.gui.screen() != null) mc.setScreenAndShow(new TitleScreen());      // after `rejoin`
        if (!asked && mc.gui.screen() instanceof TitleScreen title) {
            asked = true;
            if (GUEST != null) {
                var at = net.minecraft.client.multiplayer.resolver.ServerAddress.parseString("127.0.0.1:" + GUEST);
                net.minecraft.client.gui.screens.ConnectScreen.startConnecting(title, mc, at, new net.minecraft.client.multiplayer.ServerData("stage", at.toString(), net.minecraft.client.multiplayer.ServerData.Type.OTHER), false, null);
                return;
            }
            var settings = new LevelSettings("stage", GameType.CREATIVE, new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false), true, WorldDataConfiguration.DEFAULT);
            mc.createWorldOpenFlows().createFreshLevel("stage", settings, new WorldOptions(Long.getLong("stage.seed", 7), true, false), WorldPresets::createNormalWorldDimensions, title);
            return;
        }
        IntegratedServer server = mc.getSingleplayerServer();
        if (mc.level == null || mc.player == null || server == null && GUEST == null) return;
        if (watched != null && watched.isAlive()) aim(mc);
        mc.options.keyUse.setDown(use);
        if (film != null) Screenshot.grab(mc.gameDirectory, String.format("%s-%04d.png", film, ++frames), mc.gameRenderer.mainRenderTarget(), 1, m -> {});
        long now = server == null ? mc.level.getGameTime() : server.overworld().getGameTime();
        if (now < until) return;
        while (at < lines.size()) {
            String line = lines.get(at).strip();
            if (line.isEmpty() || line.startsWith("#")) { at++; continue; }
            if (!step(mc, server, line.split("\\s+", 2)[0], line.contains(" ") ? line.split("\\s+", 2)[1] : "", now)) return;
            at++;
            if (now < until) return;
        }
        log("RESULT PASS");
        mc.stop();
        at = 0;
        lines = List.of("wait 100000");
    }

    private String film;
    private int frames;
    private net.minecraft.client.sounds.SoundEventListener ear;

    /** What a raven is up to with its Obols. */
    private static String flying(Entity e) {
        try {
            var c = Class.forName("dev.elysium.forage.RavenGoal");
            var all = c.getDeclaredField("RAVENS");
            all.setAccessible(true);
            Object goal = ((Map<?, ?>) all.get(null)).get(e);
            if (goal == null) return "";
            var state = c.getDeclaredField("state");
            state.setAccessible(true);
            return " " + state.get(goal) + (e.onGround() ? " on the ground" : "");
        } catch (ReflectiveOperationException x) { throw new IllegalStateException(x); }
    }

    /** False to be asked again next tick. */
    private boolean step(Minecraft mc, IntegratedServer server, String verb, String rest, long now) {
        String[] a = rest.split("\\s+");
        switch (verb) {
            case "go" -> {                                             // go x z up yaw pitch: over the ground there
                int x = Integer.parseInt(a[0]), z = Integer.parseInt(a[1]);
                if (since == 0) {
                    since = now;
                    server.execute(() -> {
                        var land = EarthSpawn.cubes(server.overworld()).generator();
                        int y = Land.await(land, () -> Math.max(land.surfaceY(x, z), land.waterY(x, z))) + Integer.parseInt(a[2]);
                        command(server, "tp @a " + x + " " + y + " " + z + " " + a[3] + " " + a[4]);
                    });
                }
                if (Math.abs(mc.player.getBlockX() - x) > 40 || Math.abs(mc.player.getBlockZ() - z) > 40 || now - since < 80) return false;
                if (CubicLevel.of(mc.level) instanceof ClientCubeWorld c && c.renderer().pendingCount() > 30 && now - since < 2400) return false;
                log("at " + mc.player.blockPosition().toShortString() + " after " + (now - since) + " ticks");
                since = 0;
            }
            case "lan" -> {                                            // lan PORT: lets a guest in, and waits for them
                if (!server.isPublished()) { server.setUsesAuthentication(false); log("open " + server.publishServer(net.minecraft.server.MinecraftServer.MultiplayerScope.LAN, GameType.SURVIVAL, true, Integer.parseInt(rest))); }
                if (server.getPlayerList().getPlayers().size() < 2) return false;
            }
            case "rejoin" -> { mc.disconnectFromWorld(net.minecraft.network.chat.Component.literal("rejoin")); asked = false; }      // a guest leaves and comes back
            case "mounted" -> { if (mc.player.getVehicle() == null) return false; }      // waits until the player rides
            case "wait" -> until = now + Integer.parseInt(a[0]);
            case "do" -> server.execute(() -> command(server, rest));
            case "term" -> server.execute(() -> {                      // term N: 0 is the start of spring, 14 of September
                SolarDataManager year = SolarDataManager.get(server.overworld());
                year.setSolarTermsDay(Integer.parseInt(rest) * year.getSolarTermLastingDays() + 3);
                year.sendAndUpdate(server.overworld());
            });
            case "film" -> {                                           // film NAME|off: a picture each tick, and in the log each sound with the picture it goes with (slow the game with `do tick rate 5`)
                film = rest.equals("off") ? null : rest;
                frames = 0;
                if (ear == null) mc.getSoundManager().addListener(ear = (sound, set, range) -> {
                    if (film != null) log(String.format("SOUND %d %s %.3f %.3f", frames, sound.getSound().getPath(), sound.getVolume(), sound.getPitch()));
                });
            }
            case "shot" -> Screenshot.grab(mc.gameDirectory, rest + ".png", mc.gameRenderer.mainRenderTarget(), 1, m -> {});
            case "watch" -> {                                          // watch TYPE|none: keep the crosshair on the nearest
                watched = null;
                if (rest.equals("none")) return true;
                double best = 1e9;
                for (Entity e : mc.level.entitiesForRendering())
                    if (BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString().equals(rest) && e.distanceTo(mc.player) < best) { best = e.distanceTo(mc.player); watched = e; }
                if (watched == null) {
                    if (since == 0) since = now;
                    if (now - since < 200) return false;
                    log("NOT THERE " + rest);
                } else log("watching " + rest + " at " + (int) best);
                since = 0;
            }
            case "stag" -> server.execute(() -> {                      // goes within sight of the stag that chose its own place, if there is one
                try {
                    var f = Class.forName("dev.elysium.moments.Stags").getDeclaredField("STAGS");
                    f.setAccessible(true);
                    for (Object list : ((Map<?, ?>) f.get(null)).values()) for (Object stag : (List<?>) list) {
                        int[] at = new int[3];
                        for (String n : new String[]{"x", "y", "z"}) {
                            var c = stag.getClass().getDeclaredField(n);
                            c.setAccessible(true);
                            at[n.charAt(0) - 'x'] = ((Number) c.get(stag)).intValue();
                        }
                        log("a stag at " + at[0] + " " + at[1] + " " + at[2] + " chosen from " + mc.player.blockPosition().toShortString());
                        command(server, "tp @a " + (at[0] + 34) + " " + (at[1] + 6) + " " + (at[2] + 12));
                        return;
                    }
                    log("NO STAG");
                } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
            });
            case "ride" -> ride = rest.equals("off") ? null : new Vec3(Double.parseDouble(a[0]), Double.parseDouble(a[1]), Double.parseDouble(a[2]));     // ride DX DY DZ|off: stay there beside the watched one
            case "hover" -> {                                          // hover X Y: the mouse, in pixels of the window
                try {
                    for (int i = 0; i < 2; i++) {
                        var f = mc.mouseHandler.getClass().getDeclaredField(i == 0 ? "xpos" : "ypos");
                        f.setAccessible(true);
                        f.setDouble(mc.mouseHandler, Double.parseDouble(a[i]));
                    }
                } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
            }
            case "click" -> net.minecraft.client.KeyMapping.click(net.minecraft.client.KeyMapping.get("key.elysium_guide.photo").getDefaultKey());     // the photo key, once
            case "scope" -> { use = rest.equals("on"); mc.player.getInventory().setSelectedSlot(0); }
            case "count" -> {
                int n = 0; double y = 0;
                for (Entity e : mc.level.entitiesForRendering()) if (BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString().equals(rest)) { n++; y += e.getDeltaMovement().horizontalDistance(); }
                log(rest + ": " + n + ", moving " + Math.round(y / Math.max(1, n) * 100) / 100.0);
            }
            case "say" -> {
                Progress p = ((AttachmentTarget) mc.player).getAttached(ElysiumGuide.PROGRESS);
                log(rest + " | sun " + Almanac.sun(mc.level, mc.player.blockPosition()) + " " + Almanac.hour(mc.level, mc.player.blockPosition()) + " term " + Almanac.term(mc.level) + " " + Almanac.season(mc.level)
                        + " | seen " + (p == null ? "" : p.species().keySet() + " parts " + p.parts()) + " | server sun " + Almanac.sun(server.overworld(), mc.player.blockPosition()));
            }
            case "photo" -> {                                          // photo NAME: the picture on disk, and the watched animal's health
                try (var files = java.nio.file.Files.walk(mc.gameDirectory.toPath().resolve("elysium-guide"))) {
                    for (var p : files.filter(p -> p.getFileName().toString().equals(rest + ".png")).toList())
                        log("photo " + java.util.Arrays.hashCode(java.nio.file.Files.readAllBytes(p)));
                } catch (java.io.IOException e) { log("photo none"); }
                if (watched instanceof net.minecraft.world.entity.LivingEntity l) log("health " + l.getHealth() + " of " + l.getMaxHealth() + ", using item " + mc.player.isUsingItem());
            }
            case "recipes" -> server.execute(() -> {                   // recipes: which of the forage recipes exist, and which the player's book shows
                ServerPlayer sp = server.getPlayerList().getPlayers().getFirst();
                StringBuilder out = new StringBuilder(rest + " recipes");
                for (String id : List.of("flour_from_acorns", "roasted_pinyon_nuts", "roasted_pinyon_nuts_from_campfire", "prickly_pear_jelly", "flour_from_cattails", "bark_tea",
                        "trail_tea", "sage_tea", "root_tea", "berry_tea", "cooling_draught", "fernseed_tea")) {
                    var key = net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.RECIPE, net.minecraft.resources.Identifier.withDefaultNamespace(id));
                    out.append(" ").append(id).append(server.getRecipeManager().byKey(key).isEmpty() ? "=MISSING" : sp.getRecipeBook().contains(key) ? "=shown" : "=hidden");
                }
                log(out + " | carrying " + sp.getInventory().getNonEquipmentItems().stream().filter(i -> !i.isEmpty()).map(Object::toString).toList());
            });
            case "craft" -> server.execute(() -> {                     // craft ITEM ITEM ...: what a crafting table makes of them
                var items = new java.util.ArrayList<net.minecraft.world.item.ItemStack>();
                for (String i : a) items.add(new net.minecraft.world.item.ItemStack(BuiltInRegistries.ITEM.getValue(net.minecraft.resources.Identifier.parse(i))));
                while (items.size() < 9) items.add(net.minecraft.world.item.ItemStack.EMPTY);
                var grid = net.minecraft.world.item.crafting.CraftingInput.of(3, 3, items);
                var found = server.getRecipeManager().getRecipeFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING, grid, server.overworld());
                log("craft " + rest + " = " + found.map(r -> r.value().assemble(grid) + " by " + r.id().identifier() + ", leaves " + r.value().getRemainingItems(grid).stream().filter(i -> !i.isEmpty()).toList()).orElse("nothing"));
            });
            case "eat" -> server.execute(() -> {                       // eat ITEM: what is left and what it does to a poisoned player
                ServerPlayer sp = server.getPlayerList().getPlayers().getFirst();
                sp.removeAllEffects();
                sp.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.POISON, 999));
                var left = new net.minecraft.world.item.ItemStack(BuiltInRegistries.ITEM.getValue(net.minecraft.resources.Identifier.parse(rest))).finishUsingItem(server.overworld(), sp);
                log("eat " + rest + ": left " + left + ", " + sp.getActiveEffects());
            });
            case "drops" -> server.execute(() -> {                     // drops BLOCK N: what breaking N of them here gives
                ServerPlayer sp = server.getPlayerList().getPlayers().getFirst();
                var state = BuiltInRegistries.BLOCK.getValue(net.minecraft.resources.Identifier.parse(a[0])).defaultBlockState();
                var sum = new java.util.TreeMap<String, Integer>();
                for (int i = 0; i < Integer.parseInt(a[1]); i++)
                    for (var d : net.minecraft.world.level.block.Block.getDrops(state, server.overworld(), sp.blockPosition(), null)) sum.merge(d.getItem().toString(), d.getCount(), Integer::sum);
                log("drops " + rest + " at " + sp.blockPosition().toShortString() + ": " + sum);
            });
            case "cut" -> server.execute(() -> {                       // cut BLOCK TOOL|hand|silk N [lower|upper] [wet]: a survival player breaks N of them
                ServerPlayer sp = server.getPlayerList().getPlayers().getFirst();
                var level = server.overworld();
                var held = sp.getMainHandItem().copy();
                var tool = a[1].equals("hand") ? net.minecraft.world.item.ItemStack.EMPTY : new net.minecraft.world.item.ItemStack(
                        BuiltInRegistries.ITEM.getValue(net.minecraft.resources.Identifier.parse(a[1].equals("silk") ? "minecraft:iron_pickaxe" : a[1])));
                if (a[1].equals("silk")) tool.enchant(level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
                        .getOrThrow(net.minecraft.world.item.enchantment.Enchantments.SILK_TOUCH), 1);
                var state = BuiltInRegistries.BLOCK.getValue(net.minecraft.resources.Identifier.parse(a[0])).defaultBlockState();
                var half = net.minecraft.world.level.block.DoublePlantBlock.HALF;
                boolean tall = state.hasProperty(half), wet = rest.endsWith("wet");
                var air = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
                var sum = new java.util.TreeMap<String, Integer>();
                sp.setGameMode(GameType.SURVIVAL);
                for (int i = 0; i < Integer.parseInt(a[2]); i++) {
                    var ground = sp.blockPosition().offset(i % 12 - 6, 8, i / 12 % 12 - 6);
                    sp.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, tool.copy());
                    level.setBlock(ground, net.minecraft.world.level.block.Blocks.GRASS_BLOCK.defaultBlockState(), 18);
                    if (wet) level.setBlock(ground.below(), net.minecraft.world.level.block.Blocks.WATER.defaultBlockState(), 18);
                    level.setBlock(ground.above(), state, 18);
                    if (tall) level.setBlock(ground.above(2), state.setValue(half, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER), 18);
                    sp.gameMode.destroyBlock(ground.above(rest.contains("upper") ? 2 : 1));
                    for (var e : level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(ground).inflate(3))) {
                        sum.merge(e.getItem().getHoverName().getString() + " (" + e.getItem().getItem() + ")", e.getItem().getCount(), Integer::sum);
                        e.discard();
                    }
                    for (int y = 2; y >= -1; y--) level.setBlock(ground.above(y), air, 18);
                }
                sp.setGameMode(GameType.CREATIVE);
                sp.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, held);
                log("cut " + rest + ": " + sum);
            });
            case "toss" -> server.execute(() -> {                      // toss ITEM N: throws it down, as with the drop key
                ServerPlayer sp = server.getPlayerList().getPlayers().getFirst();
                sp.drop(new net.minecraft.world.item.ItemStack(BuiltInRegistries.ITEM.getValue(net.minecraft.resources.Identifier.parse(a[0])), Integer.parseInt(a[1])), false, true);
            });
            case "use" -> {                                            // use: right-clicks the watched animal with what is in hand
                if (watched == null) return true;
                log("use " + mc.player.getMainHandItem() + ": " + mc.gameMode.interact(mc.player, watched, new net.minecraft.world.phys.EntityHitResult(watched), net.minecraft.world.InteractionHand.MAIN_HAND)
                        + ", " + Math.round(watched.distanceTo(mc.player) * 10) / 10.0 + " away");
            }
            case "call" -> server.execute(() -> {                      // call CLASS REST: another mod's own test, CLASS.run(ServerPlayer, String), added with --with
                try {
                    log(a[0] + " " + Class.forName(a[0]).getMethod("run", ServerPlayer.class, String.class).invoke(null, server.getPlayerList().getPlayers().getFirst(), rest.substring(a[0].length()).strip()));
                } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
            });
            case "right" -> log("right " + mc.player.getMainHandItem() + ": " + mc.gameMode.useItem(mc.player, net.minecraft.world.InteractionHand.MAIN_HAND));     // right-clicks the air
            case "place" -> {                                          // right-clicks the block under the crosshair with what is in hand
                if (mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit) log("place " + mc.player.getMainHandItem() + ": " + mc.gameMode.useItemOn(mc.player, net.minecraft.world.InteractionHand.MAIN_HAND, hit));
            }
            case "key" -> {                                            // key NAME on|off|tap: as if pressed (names as in options.txt: key.forward)
                var k = net.minecraft.client.KeyMapping.get(a[0]);
                if (a[1].equals("tap")) net.minecraft.client.KeyMapping.click(k.getDefaultKey());
                else k.setDown(a[1].equals("on"));
            }
            case "view" -> mc.options.setCameraType(rest.equals("back") ? net.minecraft.client.CameraType.THIRD_PERSON_BACK : rest.equals("front") ? net.minecraft.client.CameraType.THIRD_PERSON_FRONT : net.minecraft.client.CameraType.FIRST_PERSON);
            case "turn" -> { mc.player.setYRot(Float.parseFloat(a[0])); mc.player.setXRot(Float.parseFloat(a[1])); }
            case "mode" -> server.execute(() -> command(server, "gamemode " + rest + " @a"));
            case "mount" -> {                                          // what the player rides and how fast it has gone since the last time
                Entity v = mc.player.getVehicle();
                if (v == null) { log("riding nothing"); return true; }
                if (rode != null && mc.player.tickCount > rodeAt) log(String.format("riding %s %s: %.1f blocks/s, climbed %.1f, heading %.0f, looking %.0f, health %.0f %s", BuiltInRegistries.ENTITY_TYPE.getKey(v.getType()), rest,
                        v.position().subtract(rode).horizontalDistance() * 20 / (mc.player.tickCount - rodeAt), v.getY() - rode.y, net.minecraft.util.Mth.wrapDegrees(v.getYRot()), net.minecraft.util.Mth.wrapDegrees(mc.player.getYRot()), ((net.minecraft.world.entity.LivingEntity) v).getHealth(), v.blockPosition().toShortString()));
                rode = v.position();
                rodeAt = mc.player.tickCount;                       // the client moves a mount, and falls behind the server on a slow computer
            }
            case "bag" -> mc.setScreenAndShow(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player));
            case "shut" -> mc.setScreenAndShow(null);
            case "scale" -> { mc.options.guiScale().set(Integer.parseInt(rest)); mc.resizeGui(); }      // scale N: the interface size
            case "subtitles" -> mc.options.showSubtitles().set(rest.equals("on"));
            case "fov" -> mc.options.fov().set(Integer.parseInt(rest));
            case "hud" -> { if (mc.gui.hud.isHidden() != rest.equals("off")) mc.gui.hud.toggle(); }
            case "slot" -> mc.player.getInventory().setSelectedSlot(Integer.parseInt(rest));
            case "sneak" -> mc.options.keyShift.setDown(rest.equals("on"));
            case "near" -> server.execute(() -> {                      // near TYPE: where the nearest are, and what lies on the ground
                ServerPlayer sp = server.getPlayerList().getPlayers().getFirst();
                StringBuilder out = new StringBuilder("near");
                for (Entity e : server.overworld().getEntities(sp, sp.getBoundingBox().inflate(80, 110, 80))) {
                    boolean item = e instanceof net.minecraft.world.entity.item.ItemEntity;
                    if (!item && !BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString().equals(rest)) continue;
                    Vec3 d = e.position().subtract(sp.position());
                    out.append(String.format(" | %s %.1f %.1f %.1f%s", item ? ((net.minecraft.world.entity.item.ItemEntity) e).getItem() : e.getStringUUID().substring(0, 4), d.x, d.y, d.z, item ? "" : flying(e)));
                }
                log(out + " | carrying " + sp.getInventory().getNonEquipmentItems().stream().filter(i -> !i.isEmpty()).map(Object::toString).toList());
            });
            case "gifts" -> server.execute(() -> {                     // gifts RAVENS EACH: what so many ravens of this place would bring
                try {
                    ServerPlayer sp = server.getPlayerList().getPlayers().getFirst();
                    var pick = Class.forName("dev.elysium.forage.Gifts").getDeclaredMethod("pick", net.minecraft.server.level.ServerLevel.class, Entity.class);
                    pick.setAccessible(true);
                    var type = BuiltInRegistries.ENTITY_TYPE.getValue(net.minecraft.resources.Identifier.parse("birdsandflocks:sable_raven"));
                    var all = new java.util.TreeMap<String, Integer>();
                    for (int i = 0; i < Integer.parseInt(a[0]); i++) {
                        Entity raven = type.create(server.overworld(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
                        raven.setPos(sp.position());
                        var own = new java.util.TreeMap<String, Integer>();
                        for (int k = 0; k < Integer.parseInt(a[1]); k++) {
                            String id = BuiltInRegistries.ITEM.getKey(((net.minecraft.world.item.ItemStack) pick.invoke(null, server.overworld(), raven)).getItem()).toString().replace("minecraft:", "");
                            own.merge(id, 1, Integer::sum);
                            all.merge(id, 1, Integer::sum);
                        }
                        if (i < 4) log("one raven: " + own);
                    }
                    log("gifts: " + all);
                } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
            });
            case "learn" -> server.execute(() -> {                     // learn ECO SPECIES PARTS: writes it into the book
                ServerPlayer sp = server.getPlayerList().getPlayers().getFirst();
                AttachmentTarget t = (AttachmentTarget) sp;
                Progress p = t.getAttachedOrCreate(ElysiumGuide.PROGRESS);
                int eco = Integer.parseInt(a[0]);
                if (!p.regions().contains(eco)) p = p.withRegion(eco);
                p = p.withSpecies(a[1], eco);
                Map<String, Integer> parts = new java.util.HashMap<>(p.parts());
                parts.put(a[1], Integer.parseInt(a[2]));
                t.setAttached(ElysiumGuide.PROGRESS, new Progress(p.id(), p.species(), p.regions(), parts, p.carried()));
            });
            case "book" -> {                                           // book ECO [SPECIES] | book shut
                if (rest.equals("shut")) { mc.setScreenAndShow(null); return true; }
                try {
                    Class<?> c = Class.forName("dev.elysium.guide.client.GuideScreen");
                    set(c, "chapter", Integer.parseInt(a[0]));
                    set(c, "species", a.length > 1 ? a[1] : null);
                    set(c, "animals", true);
                    var make = c.getDeclaredConstructor();
                    make.setAccessible(true);
                    mc.setScreenAndShow((Screen) make.newInstance());
                } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
            }
            default -> throw new IllegalArgumentException(verb);
        }
        return true;
    }

    private static void set(Class<?> c, String name, Object v) throws ReflectiveOperationException {
        Field f = c.getDeclaredField(name);
        f.setAccessible(true);
        f.set(null, v);
    }

    private void aim(Minecraft mc) {
        if (ride != null) mc.player.setPos(watched.position().add(ride));
        Vec3 to = watched.position().add(0, watched.getBbHeight() * 0.6, 0).subtract(mc.player.getEyePosition());
        mc.player.setYRot((float) Math.toDegrees(Math.atan2(to.z, to.x)) - 90);
        mc.player.setXRot((float) -Math.toDegrees(Math.atan2(to.y, to.horizontalDistance())));
    }

    private static void command(IntegratedServer server, String c) { server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), c); }
}
