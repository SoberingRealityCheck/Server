package dev.elysium.earthtest;

import dev.elysium.atlas.RegionRain;
import java.util.List;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * -Dearthtest.daylight=true: undead that burn in daylight do so in the open, whether they were there at dawn or arrive by day,
 * and none come out
 * under the open sky by day. A thunderstorm changes that only in the regions it reaches, with rain or, in dry country, with dust,
 * and only when the storm is a bad one.
 */
public final class DaylightTest extends SurvivalTest {
    @Override boolean wanted() { return Boolean.getBoolean("earthtest.daylight"); }

    @Override void play() {
        section("spawn", () -> {
            player = join("Tester");
            run("gamemode creative");
            run("difficulty normal");
            run("effect give @s minecraft:resistance infinite 4 true");
            run("time set noon");
            ticks(200);
        });
        placed("clear noon", true);
        section("dust storm over the region", () -> {
            storm(Sky.DUST);
            check("no rain falls in it", on(() -> !level().isRainingAt(player.blockPosition().above(3))), on(() -> level().precipitationAt(player.blockPosition())));
        });
        placed("noon in the dust", false);
        natural("noon in the dust", false);
        section("a light dust storm", () -> storm(Sky.DUST, false));
        placed("noon in light dust", true);
        natural("noon in light dust", true);
        // The Tetons' ground never blows.
        section("off to Jenny Lake", () -> {
            run("weather clear 1d");
            run("tp @s -850990 2300 -460600");
            ticks(600);
            on(() -> { BlockPos at = player.blockPosition(); player.teleportTo(level(), at.getX() + 0.5, level().getHeight(Heightmap.Types.MOTION_BLOCKING, at.getX(), at.getZ()) + 1, at.getZ() + 0.5, java.util.Set.of(), 0, 0, true); return null; });
            ticks(200);
            log("   now at " + on(() -> player.blockPosition().toShortString()));
        });
        section("storm that skips the region", () -> { storm(Sky.CLEAR); String reached = reached(); check("no patch near by has the storm to itself", reached.startsWith("0 of"), reached); });
        placed("noon, dry under the storm", true);
        natural("noon, dry under the storm", true);
        section("storm over the region", () -> { storm(Sky.RAIN); log("   within 128 blocks: " + reached()); });
        placed("noon in the rain", false);
        natural("noon in the rain", false);
        run("weather clear 1d");
        section("clear again", () -> check("the storm ends", until(600, () -> level().getRainLevel(1) == 0), on(() -> level().getRainLevel(1))));
        section("night, then day", () -> {
            run("gamerule spawn_mobs true");
            run("time set midnight");
            ticks(1200);
            show("midnight");
            run("time set day");
            for (int s = 5; s <= 40; s += 5) { ticks(100); show("day + " + s + " s"); }
            long left = on(() -> undead().stream().filter(m -> open(m) && level().canSeeSky(BlockPos.containing(m.getEyePosition()))).count());
            check("none left in the sun 40 s after sunrise", left == 0, left);
        });
        natural("clear noon", true);
    }

    private enum Sky { CLEAR, RAIN, DUST, DRY }

    private Sky here() { return switch (RegionRain.at(level(), player.blockPosition())) {
        case RAIN, THUNDER -> Sky.RAIN;
        case DUST -> Sky.DUST;
        case DRY_THUNDER -> Sky.DRY;
        case CLEAR -> Sky.CLEAR;
    }; }

    /** Thunder over the whole world, at a time when this region gets the sky wanted. */
    private void storm(Sky wanted) { storm(wanted, true); }

    /** The command for thunder makes every storm a bad one; in plain rain a region's own draw says which are. */
    private void storm(Sky wanted, boolean bad) {
        run("time set noon");
        run("weather clear 1d");
        run("weather " + (bad ? "thunder" : "rain") + " 1d");
        until(600, () -> level().isRaining() && level().isThundering() == bad);
        boolean found = on(() -> {
            for (int i = 0; i < 400; i++) {
                if (here() == wanted && (bad || !RegionRain.severeAt(level(), player.blockPosition()))) return true;
                server.getWorldData().overworldData().setGameTime(level().getGameTime() + 24000);
            }
            return false;
        });
        ticks(20);
        check("a thunderstorm that is " + wanted + " in the region", found && on(() -> level().isThundering() == bad && here() == wanted), on(() -> "darkened by " + level().getSkyDarken() + ", dust " + RegionRain.dust(level(), player.blockPosition())));
    }

    /** How many of the spots around are in the storm. */
    private String reached() {
        return on(() -> {
            int wet = 0, all = 0;
            java.util.Map<String, Integer> kinds = new java.util.TreeMap<>();
            for (int dx = -128; dx <= 128; dx += 16) for (int dz = -128; dz <= 128; dz += 16, all++) {
                BlockPos at = player.blockPosition().offset(dx, 0, dz);
                BlockPos top = at.atY(level().getHeight(Heightmap.Types.MOTION_BLOCKING, at.getX(), at.getZ()));
                boolean rain = RegionRain.reaches(level(), top);
                if (rain) wet++;
                kinds.merge(level().getBiome(top).unwrapKey().map(k -> k.identifier().toString()).orElse("?") + (rain ? " wet" : " dry"), 1, Integer::sum);
            }
            return wet + " of " + all + " spots get the rain " + kinds;
        });
    }

    private void placed(String when, boolean burn) {
        section("placed: " + when, () -> {
            run("time set noon");
            run("gamerule spawn_mobs false");
            run("kill @e[type=#minecraft:burn_in_daylight]");
            List<Mob> placed = on(() -> {
                BlockPos at = player.blockPosition();
                List<Mob> made = new java.util.ArrayList<>();
                for (int i = 0; i < 24; i++) {
                    int x = at.getX() + 6 + i % 6 * 4, z = at.getZ() - 8 + i / 6 * 4;
                    BlockPos top = new BlockPos(x, level().getHeight(Heightmap.Types.MOTION_BLOCKING, x, z), z);
                    made.add((i % 2 == 0 ? EntityTypes.SKELETON : EntityTypes.ZOMBIE).spawn(level(), top, EntitySpawnReason.NATURAL));
                }
                return made;
            });
            ticks(160);
            List<Mob> left = on(() -> placed.stream().filter(m -> m.isAlive() && !m.isOnFire() && level().canSeeSky(BlockPos.containing(m.getEyePosition()))).toList());
            on(() -> { left.stream().limit(3).forEach(m -> log("   " + line(m))); return null; });
            check("undead in the open, " + when + (burn ? ", burn" : ", don't burn"), burn ? left.isEmpty() : !left.isEmpty(), left.size() + " of " + placed.size() + " stand unburnt under the sky after 8 s");
            run("kill @e[type=#minecraft:burn_in_daylight]");
        });
    }

    private void natural(String when, boolean safe) {
        section("spawning: " + when, () -> {
            run("time set noon");
            run("gamerule spawn_mobs true");
            long worst = 0;
            for (int s = 10; s <= 50; s += 10) { ticks(200); show(when + " + " + s + " s"); worst = Math.max(worst, on(() -> undead().stream().filter(m -> open(m) && !m.isOnFire() && level().canSeeSky(BlockPos.containing(m.getEyePosition()))).count())); }
            check("undead in the open, " + when + (safe ? ", don't come out" : ", come out"), safe == (worst == 0), worst + " at most, expected " + (safe ? "none" : "some"));
        });
    }

    /** Those near enough to a player to move and burn. */
    private List<Mob> undead() { return level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(130), m -> m.isAlive() && m.is(EntityTypeTags.UNDEAD) && level().isPositionEntityTicking(m.blockPosition())); }

    /** Stands within 3 blocks of the column's top. */
    private boolean open(Mob m) { return m.getY() >= level().getHeight(Heightmap.Types.MOTION_BLOCKING, m.getBlockX(), m.getBlockZ()) - 3; }

    private void show(String when) {
        on(() -> {
            List<Mob> all = undead(), top = all.stream().filter(this::open).toList();
            log("   " + when + ": " + all.size() + " undead, " + top.size() + " at the surface " + top.stream().collect(Collectors.groupingBy(m -> m.getType().toShortString() + (m.isOnFire() ? " burning" : ""), Collectors.counting())));
            top.stream().filter(m -> !m.isOnFire()).limit(6).forEach(m -> log("      " + line(m)));
            return null;
        });
    }

    private String line(Mob m) {
        BlockPos eye = BlockPos.containing(m.getX(), m.getEyeY(), m.getZ());
        return m.getType().toShortString() + (m.isAlive() ? "" : " dead") + " " + m.blockPosition().toShortString() + " top " + level().getHeight(Heightmap.Types.MOTION_BLOCKING, m.getBlockX(), m.getBlockZ())
                + " fire " + m.getRemainingFireTicks() + " sky " + level().getBrightness(LightLayer.SKY, eye) + " magic " + m.getLightLevelDependentMagicValue() + " burns "
                + level().environmentAttributes().getValue(EnvironmentAttributes.MONSTERS_BURN, m.position()) + " wet " + m.isInWaterOrRain() + " snow " + m.isInPowderSnow + " head " + m.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD) + " age " + m.tickCount;
    }
}
