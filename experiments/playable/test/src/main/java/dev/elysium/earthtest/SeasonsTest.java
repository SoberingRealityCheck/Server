package dev.elysium.earthtest;

import com.teamtea.eclipticseasons.api.EclipticSeasonsApi;
import com.teamtea.eclipticseasons.api.constant.solar.SolarTerm;
import com.teamtea.eclipticseasons.common.core.biome.WeatherManager;
import com.teamtea.eclipticseasons.common.core.map.MapChecker;
import com.teamtea.eclipticseasons.common.core.solar.SolarDataManager;
import dev.elysium.earth.compat.SnowLine;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntPredicate;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Seasons, Matcha Flavoured and seasonal spawns on the real-height overworld, with our whole pack:
 * -Dearthtest.seasons=all, or the starts of section names. Without the pack's mods those sections are left out.
 */
public final class SeasonsTest extends SurvivalTest {
    private static final String ONLY = System.getProperty("earthtest.seasons", "");
    private static final int MIDWINTER = SolarTerm.LESSER_COLD.ordinal(), MIDSUMMER = SolarTerm.GREATER_HEAT.ordinal();
    private BlockPos pad;

    @Override public void onInitialize() { start(this::play); }

    private void part(String name, String mod, Step step) {
        if (!ONLY.equals("all") && java.util.Arrays.stream(ONLY.split(",")).noneMatch(name::startsWith)) return;
        if (mod != null && !FabricLoader.getInstance().isModLoaded(mod)) { log("-- " + name + ": left out, no " + mod); return; }
        long start = System.nanoTime();
        log("-- " + name);
        try { step.run(); }
        catch (Throwable broken) { failed++; log("FAIL " + name + " threw " + broken); broken.printStackTrace(); }
        log("   took " + (System.nanoTime() - start) / 1_000_000 + " ms");
    }

    /** Runs a command as the player and returns what it says. */
    private List<String> ask(String command) {
        List<String> said = new ArrayList<>();
        CommandSource ear = new CommandSource() {
            @Override public void sendSystemMessage(Component message) { said.add(message.getString()); }
            @Override public boolean acceptsSuccess() { return true; }
            @Override public boolean acceptsFailure() { return true; }
            @Override public boolean shouldInformAdmins() { return false; }
        };
        on(() -> { server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSource(ear).withEntity(player)
                .withLevel(player.level()).withPosition(player.position()), command); return null; });
        return said;
    }

    private int score(String who, String objective) {
        List<String> said = ask("scoreboard players get " + who + " " + objective);
        var number = java.util.regex.Pattern.compile("has (-?\\d+)").matcher(said.toString());
        return number.find() ? Integer.parseInt(number.group(1)) : Integer.MIN_VALUE;
    }

    /** Ecliptic Seasons' config values, whose class is not on the compile path. */
    private static void config(String group, String field, Object value) throws Exception {
        Object held = Class.forName("com.teamtea.eclipticseasons.config.CommonConfig$" + group).getField(field).get(null);
        for (var method : held.getClass().getMethods()) if (method.getName().equals("set") && method.getParameterCount() == 1) { method.invoke(held, value); return; }
        throw new NoSuchMethodException(field);
    }

    private SolarTerm term(int index) {
        return on(() -> {
            SolarDataManager year = SolarDataManager.get(level());
            year.setSolarTermsDay(index * year.getSolarTermLastingDays() + 1);
            SnowLine.update(level());
            return year.getSolarTerm();
        });
    }

    private Biome.Precipitation falls(BlockPos pos) { return on(() -> level().precipitationAt(pos)); }

    private int cover(BlockPos pos) { return on(() -> WeatherManager.getSnowDepthAtBiome(level(), MapChecker.getSurfaceBiome(level(), pos).value())); }

    private void use(ItemStack stack) {
        on(() -> { player.setItemInHand(InteractionHand.MAIN_HAND, stack); player.connection.handleUseItem(new ServerboundUseItemPacket(InteractionHand.MAIN_HAND, 1, 0, player.getXRot())); return null; });
    }

    void play() {
        section("spawn", () -> { player = join("Tester"); run("gamemode creative"); ticks(40); });
        BlockPos base = on(() -> player.blockPosition()).offset(24, 0, 0);
        pad = on(() -> { cubes().loadAround(base); return level().getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, base).above(); });
        goTo(pad);
        pad(pad, 12, 12);
        String type = on(() -> level().dimensionTypeRegistration().getRegisteredName());
        check("the overworld is ours, not another mod's", type.equals("elysium_earth:overworld") && on(() -> level().getChunkSource().getGenerator() instanceof net.minecraft.world.level.levelgen.FlatLevelSource), type);
        part("year", "eclipticseasons", this::year);
        part("weather", "eclipticseasons", this::weather);
        part("layers", "eclipticseasons", this::layers);
        part("crops", "eclipticseasons", this::crops);
        part("spawns", "elysium_seasonal_spawns", this::spawns);
        if (on(() -> server.getFunctions().get(Identifier.parse("matcha:setup/load")).isPresent())) {
            part("rules", null, this::rules);
            part("food", null, this::food);
            part("cooking", null, this::cooking);
            part("mobs", null, this::mobs);
            part("sleep", null, this::sleep);
            part("deaths", null, this::deaths);
            part("fishing", null, this::fishing);
        } else log("-- no Matcha Flavoured");
        log("tick time ms: " + on(() -> server.getAverageTickTimeNanos() / 1e6));
    }

    private void year() {
        check("the overworld has seasons", on(() -> MapChecker.isValidDimension(level())), on(() -> level().dimensionTypeRegistration().getRegisteredName()));
        long day = on(() -> (long) com.teamtea.eclipticseasons.api.util.EclipticUtil.getDayLengthInMinecraft(level()));
        term(3);
        noon();
        ticks(5);
        int before = on(() -> EclipticSeasonsApi.getInstance().getSolarDays(level()));
        // The mod counts a day when the clock starts again, so half a day at a time.
        for (int i = 0; i < 2; i++) { run("time add " + day / 2); ticks(10); }
        int after = on(() -> EclipticSeasonsApi.getInstance().getSolarDays(level()));
        check("a day passes in the year each day", after == before + 1, before + " to " + after + ", day of " + day + " ticks");
        for (int i = 0; i < 14; i++) { run("time add " + day / 2); ticks(5); }
        check("the solar term moves on after a week", on(() -> EclipticSeasonsApi.getInstance().getSolarTerm(level())).ordinal() == 4, on(() -> EclipticSeasonsApi.getInstance().getSolarTerm(level())));
        float[] light = new float[2];
        for (int season = 0; season < 2; season++) {
            term(season == 0 ? MIDWINTER : MIDSUMMER);
            run("time set 0");
            int bright = 0, steps = 48;
            for (int i = 0; i < steps; i++) { ticks(2); if (on(() -> level().isBrightOutside())) bright++; run("time add " + day / steps); }
            light[season] = bright / (float) steps;
        }
        check("summer days are longer than winter's", light[1] > light[0] + 0.1F && light[0] > 0.25F && light[1] < 0.75F, "light " + light[0] + " of a winter day, " + light[1] + " of a summer day");
        term(4);
        noon();
    }

    /** The highest place within reach of the spawn, found from the elevation. */
    private BlockPos summit() {
        return on(() -> {
            int bx = 0, bz = 0, top = Integer.MIN_VALUE;
            for (int reach = 16384, step = 512; step >= 1; reach = step * 2, step /= 4) {
                int cx = step == 512 ? pad.getX() : bx, cz = step == 512 ? pad.getZ() : bz;
                for (int x = cx - reach; x <= cx + reach; x += step) for (int z = cz - reach; z <= cz + reach; z += step) {
                    int fx = x, fz = z, y = dev.elysium.earth.Land.await(cubes().generator(), () -> cubes().generator().surfaceY(fx, fz));
                    if (y > top) { top = y; bx = x; bz = z; }
                }
            }
            return new BlockPos(bx, top + 1, bz);
        });
    }

    private void weather() {
        BlockPos high = summit();
        log("     valley " + pad.toShortString() + ", summit " + high.toShortString());
        run("weather rain 1000000");
        until(200, () -> level().getRainLevel(1) > 0.9F);
        for (BlockPos place : new BlockPos[]{pad, high}) {
            goTo(place);
            BlockPos open = on(() -> level().getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, place));
            StringBuilder year = new StringBuilder();
            boolean[] snows = new boolean[24];
            for (int i = 0; i < 24; i++) { term(i); rainComesHere(open); snows[i] = falls(open) == Biome.Precipitation.SNOW; year.append(falls(open).name().charAt(0)); }
            String name = place == pad ? "valley" : "summit";
            check(name + " has snow in winter", snows[MIDWINTER], "by term from Beginning of Spring: " + year);
            if (place == pad) check("valley has rain in summer", falls(open) != null && !snows[MIDSUMMER] && year.charAt(MIDSUMMER) == 'R', year);
            else check("summit has more months of snow than the valley", year.chars().filter(c -> c == 'S').count() > 8, year);
            check(name + " surface is found", on(() -> MapChecker.getHeight(level(), open)) >= open.getY() - 2, on(() -> MapChecker.getHeight(level(), open)) + " at " + open.toShortString());
        }
        goTo(pad);
        term(MIDWINTER);
        on(() -> { for (var weather : WeatherManager.getBiomeList(level())) weather.setSnowDepth(0); return null; });
        settle(true);
        int winter = cover(pad);
        check("snow cover builds up in winter", winter >= 80, winter + " of 100, " + on(() -> {
            var biome = MapChecker.getSurfaceBiome(level(), pad);
            var weather = WeatherManager.getBiomeList(level()).stream().filter(w -> w.biomeHolder.is(biome)).toList();
            return biome.getRegisteredName() + ", in the list " + weather.size() + (weather.isEmpty() ? "" : ", gathers " + weather.getFirst().getBiomeRain().getSnowAccumulationSpeed() + " by " + weather.getFirst().getBiomeRain());
        }));
        term(MIDSUMMER);
        // It melts by chance: the last few hundredths can outlast one dry spell, but not three.
        for (int spell = 0; spell < 3 && (spell == 0 || cover(pad) > 0); spell++) settle(false);
        check("and melts by summer", cover(pad) == 0, cover(pad) + " of 100");
        String line = "";
        for (int i = 0; i < 24; i += 2) line += " " + SnowLine.at(i);
        log("     snow line by term:" + line);
        int summer = SnowLine.get(true, pad.getX(), pad.getZ());
        check("in summer only the heights are white", summer > pad.getY() + 200 && !snowAt(pad) && !snowAt(pad.atY(summer - 100)) && snowAt(pad.atY(summer + 100)), "line " + summer);
        term(MIDWINTER);
        int lowest = SnowLine.get(true, pad.getX(), pad.getZ());
        check("in winter the snow comes lower", lowest < summer - 1000 && snowAt(pad.atY(lowest + 100)), "line " + lowest);
        // Resolute, in the high Arctic: its lowlands lie at some 60 m.
        term(MIDSUMMER);
        int arctic = SnowLine.get(true, 190_024, -4_124_230);
        term(MIDWINTER);
        check("the high Arctic is bare in summer and white in winter", arctic > 200 && SnowLine.get(true, 190_024, -4_124_230) < 60, "line " + arctic + " and " + SnowLine.get(true, 190_024, -4_124_230));
        run("weather clear");
        term(4);
    }

    private boolean snowAt(BlockPos pos) {
        return on(() -> MapChecker.shouldSnowAt(level(), pos, Blocks.STONE.defaultBlockState(), RandomSource.create(), 99));
    }

    /** Moves the clock on by days until the place's region takes part in the rain, as each does only some of the time. */
    private void rainComesHere(BlockPos pos) {
        on(() -> {
            for (int day = 0; day < 400 && !dev.elysium.atlas.RegionRain.reaches(level(), pos); day++)
                ((net.minecraft.world.level.storage.ServerLevelData) level().getLevelData()).setGameTime(level().getGameTime() + 24_000);
            return null;
        });
    }

    private void settle(boolean wet) {
        run(wet ? "weather rain 1000000" : "weather clear 1000000");
        until(200, () -> level().isRaining() == wet);
        // A biome of ours copies its parent's weather, unless its region sits this rain out.
        if (wet) rainComesHere(pad);
        on(() -> {
            for (int i = 0; i < 250; i++) for (var weather : WeatherManager.getBiomeList(level())) WeatherManager.runWeather(level(), weather, level().getRandom(), 64);
            return null;
        });
    }

    private void layers() throws Exception {
        config("Temperature", "snowDown", true);
        config("Temperature", "iceMelt", true);
        try {
            goTo(pad);
            BlockPos leaves = pad.offset(4, 2, 4);
            on(() -> level().setBlockAndUpdate(leaves, Blocks.OAK_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true)));
            BlockPos pond = pad.offset(-5, -1, -5);
            set(pond, Blocks.WATER);
            term(MIDWINTER);
            run("weather rain 1000000");
            until(200, () -> level().getRainLevel(1) > 0.9F);
            fall(200);
            check("snow lies on the ground", at(pad).is(Blocks.SNOW), at(pad));
            check("snow lies on leaves", at(leaves.above()).is(Blocks.SNOW), at(leaves.above()));
            check("a pond freezes", at(pond).is(Blocks.ICE), at(pond));
            term(MIDSUMMER);
            fall(400);
            check("snow melts off the ground", at(pad).isAir(), at(pad));
            check("the pond thaws", at(pond).is(Blocks.WATER), at(pond));
            set(leaves, Blocks.AIR); set(leaves.above(), Blocks.AIR); set(pond, Blocks.STONE);
        } finally {
            config("Temperature", "snowDown", false);
            config("Temperature", "iceMelt", false);
            run("weather clear");
            term(4);
        }
    }

    private void fall(int times) {
        on(() -> { for (int i = 0; i < times; i++) for (BlockPos p : new BlockPos[]{pad, pad.offset(4, 0, 4), pad.offset(-5, 0, -5)}) level().tickPrecipitation(p); return null; });
    }

    /** Wheat grown by the same number of random ticks. */
    private int grown(int term) {
        term(term);
        BlockPos crop = pad.offset(6, 0, -6);
        return on(() -> {
            level().setBlock(crop.below(), Blocks.FARMLAND.defaultBlockState().setValue(net.minecraft.world.level.block.FarmlandBlock.MOISTURE, 7), 2);
            int ages = 0;
            for (int i = 0; i < 400; i++) {
                level().setBlock(crop, Blocks.WHEAT.defaultBlockState(), 2);
                for (int k = 0; k < 5; k++) { BlockState now = level().getBlockState(crop); if (now.is(Blocks.WHEAT)) now.randomTick(level(), crop, level().getRandom()); }
                BlockState now = level().getBlockState(crop);
                if (now.is(Blocks.WHEAT)) ages += now.getValue(CropBlock.AGE);
            }
            level().setBlock(crop, Blocks.AIR.defaultBlockState(), 2);
            return ages;
        });
    }

    private void crops() throws Exception {
        noon();
        int spring = grown(4), winter = grown(MIDWINTER);
        boolean seasonal = (Boolean) Class.forName("com.teamtea.eclipticseasons.config.CommonConfig$Crop").getField("enableCrop").get(null).getClass()
                .getMethod("get").invoke(Class.forName("com.teamtea.eclipticseasons.config.CommonConfig$Crop").getField("enableCrop").get(null));
        if (!seasonal) check("crops grow all year, as our pack sets", spring > 100 && winter > spring / 2, "spring " + spring + ", winter " + winter);
        config("Crop", "enableCrop", true);
        try {
            int inSeason = grown(4), out = grown(MIDWINTER);
            check("with seasonal crops on, wheat rests in winter", inSeason > 100 && out < inSeason / 2, "spring " + inSeason + ", winter " + out);
        } finally { config("Crop", "enableCrop", seasonal); term(4); }
    }

    private void spawns() {
        // A quiet patch lets nothing spawn in any season, so walk on until the place is a lively one.
        String[] seen = new String[2];
        for (int step = 0; step < 12; step++) {
            BlockPos to = pad.offset(170 * step, 0, 0);
            goTo(on(() -> to.atY(Math.max(cubes().generator().surfaceY(to.getX(), to.getZ()), cubes().generator().waterY(to.getX(), to.getZ())) + 1)));
            term(MIDSUMMER);
            if (vetoed(String.valueOf(ask("seasonalspawns sample 4000 creature"))) < 4000) break;
        }
        for (int i = 0; i < 2; i++) {
            term(i == 0 ? MIDSUMMER : MIDWINTER);
            seen[i] = String.valueOf(ask("seasonalspawns sample 4000 creature"));
            log("     " + (i == 0 ? "summer " : "winter ") + seen[i].replaceAll("\\s+", " "));
        }
        int summer = vetoed(seen[0]), winter = vetoed(seen[1]);
        check("the rules hold back more animals in winter", winter > summer, summer + " of 4000 in summer, " + winter + " in winter");
        List<String> here = ask("seasonalspawns here");
        log("     " + here.getFirst() + " " + here.getLast());
        check("the creature cap is worked out here", here.getLast().startsWith("Creature cap here"), here.getLast());
        run("kill @e[type=!player]");
        noon();
        term(MIDSUMMER);
        String before = String.valueOf(ask("seasonalspawns stats"));
        ticks(600);
        String after = String.valueOf(ask("seasonalspawns stats"));
        check("natural spawning goes through the rules", !before.equals(after), after.length() > 300 ? after.substring(0, 300) : after);
        term(4);
    }

    private static int vetoed(String said) {
        var number = java.util.regex.Pattern.compile("\\(nothing[^)]*\\)\\s+(\\d+)").matcher(said);
        return number.find() ? Integer.parseInt(number.group(1)) : 0;
    }

    private void rules() {
        check("Matcha's gamerules are set", ask("gamerule natural_health_regeneration").toString().contains("false") && ask("gamerule keep_inventory").toString().contains("true"), ask("gamerule keep_inventory"));
        // Its loops put themselves on the schedule again each time, so a passing clock shows one runs.
        run("gamemode survival");
        run("effect give @s minecraft:saturation 1 20 true");
        ticks(30);
        int full = on(() -> player.getFoodData().getFoodLevel());
        boolean down = until(600, () -> player.getFoodData().getFoodLevel() <= 9);
        check("its half-second loop keeps hunger at 8 or 9", full > 9 && down, full + " to " + on(() -> player.getFoodData().getFoodLevel()));
        ticks(60);
        check("and never lets it fall lower", on(() -> player.getFoodData().getFoodLevel()) >= 7, on(() -> player.getFoodData().getFoodLevel()));
        run("gamemode creative");
    }

    private ItemStack cooked(net.minecraft.world.item.Item raw, net.minecraft.world.item.crafting.RecipeType<? extends net.minecraft.world.item.crafting.AbstractCookingRecipe> type) {
        return on(() -> {
            var input = new net.minecraft.world.item.crafting.SingleRecipeInput(new ItemStack(raw));
            return server.getRecipeManager().getRecipeFor(type, input, level()).map(r -> r.value().assemble(input)).orElse(ItemStack.EMPTY);
        });
    }

    private void food() {
        goTo(pad);
        run("difficulty normal");
        run("gamemode survival");
        run("effect clear @s");
        until(400, () -> player.getFoodData().getFoodLevel() <= 9);
        on(() -> { player.setHealth(6); return null; });
        ticks(100);
        float idle = on(player::getHealth);
        check("no healing by itself", idle <= 6.01F, idle);
        ItemStack beef = cooked(Items.BEEF, net.minecraft.world.item.crafting.RecipeType.CAMPFIRE_COOKING);
        use(beef.copy());
        ticks(60);
        boolean eaten = on(() -> player.getMainHandItem().isEmpty());
        check("cooked food heals", eaten && until(400, () -> player.getHealth() > 7.5F), beef + " eaten " + eaten + ", health " + on(player::getHealth) + ", food " + on(() -> player.getFoodData().getFoodLevel()));
        run("effect clear @s");
        on(() -> { player.setHealth(player.getMaxHealth()); return null; });
        run("gamemode creative");
    }

    private void cooking() {
        goTo(pad);
        BlockPos blast = pad.offset(-3, 0, 3), smoker = pad.offset(-5, 0, 3);
        for (BlockPos p : new BlockPos[]{blast, smoker}) set(p, p == blast ? Blocks.BLAST_FURNACE : Blocks.SMOKER);
        ItemStack[] raw = {new ItemStack(Items.RAW_IRON), new ItemStack(Items.CLAY_BALL)};
        BlockPos[] ovens = {blast, smoker};
        for (int i = 0; i < 2; i++) {
            int k = i;
            on(() -> { var oven = (AbstractFurnaceBlockEntity) level().getBlockEntity(ovens[k]); oven.setItem(0, raw[k]); oven.setItem(1, new ItemStack(Items.COAL)); return null; });
        }
        for (int i = 0; i < 2; i++) {
            int k = i;
            boolean done = until(500, () -> !((AbstractFurnaceBlockEntity) level().getBlockEntity(ovens[k])).getItem(2).isEmpty());
            check((i == 0 ? "blast furnace smelts iron" : "smoker works as Matcha's kiln"), done, on(() -> ((AbstractFurnaceBlockEntity) level().getBlockEntity(ovens[k])).getItem(2).toString()));
            set(ovens[k], Blocks.AIR);
        }
        List<String> alloys = on(() -> {
            List<String> found = new ArrayList<>();
            for (var recipe : server.getRecipeManager().getRecipes()) if (recipe.id().identifier().getNamespace().equals("matcha")) found.add(recipe.id().identifier().getPath());
            return found;
        });
        check("Matcha's recipes are loaded", alloys.size() > 200, alloys.size() + ", " + alloys.stream().filter(n -> n.startsWith("smithing")).count() + " for smithing");
        ItemStack forged = on(() -> {
            var input = new net.minecraft.world.item.crafting.SmithingRecipeInput(ItemStack.EMPTY, new ItemStack(Items.DIAMOND_AXE), new ItemStack(Items.NETHERITE_INGOT));
            return server.getRecipeManager().getRecipeFor(net.minecraft.world.item.crafting.RecipeType.SMITHING, input, level()).map(r -> r.value().assemble(input)).orElse(ItemStack.EMPTY);
        });
        check("smithing gives Matcha's axe", forged.is(Items.NETHERITE_AXE) && forged.getMaxDamage() == 5000, forged + " durability " + forged.getMaxDamage());
    }

    private boolean kept(String type, BlockPos pos) {
        run("summon " + type + " " + (pos.getX() + 0.5) + " " + pos.getY() + " " + (pos.getZ() + 0.5) + " {Tags:[\"probe\"],NoAI:1b,PersistenceRequired:1b}");
        ticks(30);
        return on(() -> !level().getEntities(player, new net.minecraft.world.phys.AABB(pos).inflate(2), e -> e.isAlive() && e.entityTags().contains("probe")).isEmpty());
    }

    private void mobs() {
        goTo(pad);
        run("difficulty normal");
        midnight();
        BlockPos roofed = pad.offset(8, 0, 8);
        on(() -> { for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) level().setBlock(roofed.offset(dx, 4, dz), Blocks.STONE.defaultBlockState(), 2); return null; });
        ticks(5);
        check("no creeper under the open sky", !kept("creeper", pad), "");
        check("no creeper on shaded ground", !kept("creeper", roofed), "");
        check("a zombie may be on the ground", kept("zombie", pad.offset(-8, 0, 8)), "");
        BlockPos deep = on(() -> { BlockPos p = pad.offset(3, -40, 3); cubes().loadAround(p); return p; });
        on(() -> { for (BlockPos p : BlockPos.betweenClosed(deep.offset(-2, 0, -2), deep.offset(2, 2, 2))) level().setBlock(p, Blocks.AIR.defaultBlockState(), 2); return null; });
        check("a creeper may be in a cave", kept("creeper", deep), "40 below the ground");
        List<Entity> sunk = on(() -> { List<Entity> all = new ArrayList<>(); level().getAllEntities().forEach(e -> { if (e.getY() < pad.getY() - 500) all.add(e); }); return all; });
        check("nothing is left in the rock 1000 below", sunk.isEmpty(), on(() -> sunk.stream().map(e -> e.getType().toShortString() + " " + e.blockPosition().toShortString() + " " + (e instanceof net.minecraft.world.entity.item.ItemEntity i ? i.getItem() : "")).toList()));
        run("kill @e[tag=probe]");
        run("kill @e[type=item]");
        noon();
    }

    private void lie(BlockPos bed) {
        on(() -> {
            BlockState foot = BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace("red_bed")).defaultBlockState();
            level().setBlockAndUpdate(bed, foot);
            level().setBlockAndUpdate(bed.north(), foot.setValue(net.minecraft.world.level.block.BedBlock.PART, BedPart.HEAD));
            player.teleportTo(level(), bed.getX() + 1.5, bed.getY(), bed.getZ(), java.util.Set.of(), 0, 0, true);
            return null;
        });
        ticks(5);
        on(() -> { player.connection.handleUseItemOn(new ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(bed), Direction.UP, bed, false), 2)); return null; });
    }

    private void sleep() {
        goTo(pad);
        run("difficulty peaceful");
        run("gamemode survival");
        run("item replace entity @s weapon.mainhand with air");
        noon();
        BlockPos bed = pad.offset(3, 0, 3);
        long before = on(() -> level().getOverworldClockTime());
        lie(bed);
        check("falls asleep at noon", until(20, player::isSleeping), on(() -> level().isBrightOutside()));
        ticks(60);
        long later = on(() -> level().getOverworldClockTime());
        check("time runs fast while asleep", later - before > 3000, (later - before) + " ticks");
        check("wakes up", until(1200, () -> !player.isSleeping()), on(() -> level().getOverworldClockTime()) - before + " ticks later");
        set(bed, Blocks.AIR); set(bed.north(), Blocks.AIR);
        run("gamemode creative");
        check("a respawn anchor works", on(() -> level().environmentAttributes().getValue(net.minecraft.world.attribute.EnvironmentAttributes.RESPAWN_ANCHOR_WORKS, pad)), "");
    }

    private void deaths() {
        goTo(pad);
        run("difficulty normal");
        run("gamemode survival");
        run("scoreboard players set @s Hearts 20");
        // A new player loses none until iron, copper and the like have lowered this.
        run("scoreboard players set @s minimum_hearts 12");
        run("scoreboard players set current_world_settings_difficulty difficulty_score 2");
        run("item replace entity @s hotbar.4 with minecraft:emerald 3");
        ticks(5);
        die();
        ticks(20);
        check("a death costs a heart", score("@s", "Hearts") == 18 && on(player::getMaxHealth) == 18, score("@s", "Hearts") + ", health " + on(player::getMaxHealth));
        check("and keeps what you carry", on(() -> player.getInventory().countItem(Items.EMERALD)) == 3, "");
        run("scoreboard players set @s Hearts 20");
        run("attribute @s minecraft:max_health base set 20");
        run("gamemode creative");
    }

    private void fishing() {
        BlockPos water = on(() -> {
            var ground = cubes().generator();
            for (int reach = 64; reach < 12000; reach += 32) for (int side = 0; side < 16; side++) {
                int x = pad.getX() + (int) (Math.cos(side * Math.PI / 8) * reach), z = pad.getZ() + (int) (Math.sin(side * Math.PI / 8) * reach);
                boolean deep = true;
                for (int k = 0; k < 5 && deep; k++) { int dx = k == 1 ? 8 : k == 2 ? -8 : 0, dz = k == 3 ? 8 : k == 4 ? -8 : 0; deep = ground.waterY(x + dx, z + dz) >= ground.surfaceY(x + dx, z + dz) + 4; }
                if (deep) return new BlockPos(x, ground.waterY(x, z), z);
            }
            return null;
        });
        if (water == null) { check("a lake to fish in", false, "none found"); return; }
        goTo(water.above(2));
        log("     lake at " + water.toShortString() + ", " + at(water) + ", " + on(() -> level().getBiome(water).getRegisteredName()));
        set(water.offset(-6, 1, 0), Blocks.OAK_PLANKS);
        run("gamemode survival");
        on(() -> player.teleportTo(level(), water.getX() - 5.5, water.getY() + 2, water.getZ() + 0.5, java.util.Set.of(), -90, 20, true));
        run("item replace entity @s weapon.mainhand with minecraft:fishing_rod[minecraft:enchantments={\"minecraft:lure\":3}]");
        ticks(10);
        List<String> caught = new ArrayList<>();
        boolean open = false;
        for (int cast = 0; cast < 3; cast++) {
            use(on(() -> player.getMainHandItem().copy()));
            ticks(40);
            if (on(() -> player.fishing == null)) continue;
            open |= on(() -> player.fishing.isOpenWaterFishing());
            boolean bite = until(1200, () -> player.fishing == null || biting());
            on(() -> { player.getInventory().clearContent(); return null; });
            run("item replace entity @s weapon.mainhand with minecraft:fishing_rod[minecraft:enchantments={\"minecraft:lure\":3}]");
            use(on(() -> player.getMainHandItem().copy()));
            ticks(40);
            if (bite) on(() -> { for (int i = 0; i < 36; i++) { ItemStack held = player.getInventory().getItem(i); if (!held.isEmpty() && !held.is(Items.FISHING_ROD)) caught.add(held.getHoverName().getString()); }
                level().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, player.getBoundingBox().inflate(12)).forEach(e -> { caught.add(e.getItem().getHoverName().getString()); e.discard(); }); return null; });
        }
        check("fish bite in a real lake", !caught.isEmpty(), caught + ", open water " + open);
        List<String> fish = new ArrayList<>();
        on(() -> {
            var table = server.reloadableRegistries().getLootTable(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.LOOT_TABLE, Identifier.withDefaultNamespace("gameplay/fishing")));
            var hook = new net.minecraft.world.entity.projectile.FishingHook(player, level(), 0, 0);
            hook.snapTo(water.getX() + 0.5, water.getY() + 0.5, water.getZ() + 0.5);
            var params = new net.minecraft.world.level.storage.loot.LootParams.Builder(level())
                    .withParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.ORIGIN, Vec3.atCenterOf(water))
                    .withParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.TOOL, new ItemStack(Items.FISHING_ROD))
                    .withParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.THIS_ENTITY, hook)
                    .create(net.minecraft.world.level.storage.loot.parameters.LootContextParamSets.FISHING);
            for (int i = 0; i < 300; i++) table.getRandomItems(params).forEach(s -> fish.add(s.getHoverName().getString()));
            player.fishing = null;
            return null;
        });
        var kinds = new java.util.TreeMap<String, Integer>();
        fish.forEach(f -> kinds.merge(f, 1, Integer::sum));
        check("Matcha's fishing table gives a mix of fish here", fish.size() >= 290 && kinds.size() >= 6, kinds);
        run("gamemode creative");
        goTo(pad);
    }

    private boolean biting() {
        for (var field : net.minecraft.world.entity.projectile.FishingHook.class.getDeclaredFields()) if (field.getName().equals("biting")) try {
            field.setAccessible(true);
            return field.getBoolean(player.fishing);
        } catch (IllegalAccessException impossible) { throw new RuntimeException(impossible); }
        return false;
    }
}
