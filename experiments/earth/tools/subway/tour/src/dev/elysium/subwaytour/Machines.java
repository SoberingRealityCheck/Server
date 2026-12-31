package dev.elysium.subwaytour;

import com.zurrtum.create.content.contraptions.AbstractContraptionEntity;
import com.zurrtum.create.content.contraptions.bearing.MechanicalBearingBlockEntity;
import com.zurrtum.create.content.contraptions.piston.MechanicalPistonBlockEntity;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;

/**
 * A piston and a bearing in open air at one height, each turned by a creative motor as a player would: whether planks are
 * taken up, moved, and put down again. "machines x y z" in a plan; clears 21 x 11 x 13 blocks there and lays 81 blocks of
 * straight track 8 blocks south of them, for a "train" line to follow.
 */
final class Machines {
    private final BlockPos at;
    private int ticks, waited, looks;
    private volatile String piston = "no block entity", bearing = "no block entity";

    Machines(int x, int y, int z) { at = new BlockPos(x, y, z); }

    boolean tick(net.minecraft.client.Minecraft game, IntegratedServer server) {
        if (ticks == 0) Tour.command(server, "tp @a " + at.getX() + " " + (at.getY() + 5) + " " + (at.getZ() - 5) + " 0 40");
        ticks++;
        if (ticks == 40 && waited++ < 2400 && !(io.github.pirut.chunks3.CubicLevel.of(game.level) instanceof io.github.pirut.chunks3.client.ClientCubeWorld cubes && Tour.here(cubes, at))) ticks--;
        if (ticks == 41) build(server);
        // The server may lag behind the picture: watched until both move, for 25 seconds at most.
        if (ticks == 60 && looks++ < 500 && !(piston.contains("moves") && bearing.contains("moves"))) { ticks--; server.execute(() -> look(server.overworld())); }
        if (ticks == 61) net.minecraft.client.Screenshot.grab(game.gameDirectory, "machines_" + at.getY() + ".png", game.gameRenderer.mainRenderTarget(), 1, s -> {});
        if (ticks == 66) server.execute(() -> down(server.overworld()));
        if (ticks < 90) return false;
        Tour.log("machines at " + at.getY() + ": piston " + piston + "; bearing " + bearing);
        return true;
    }

    private String at(int x, int y, int z) { return (at.getX() + x) + " " + (at.getY() + y) + " " + (at.getZ() + z) + " "; }

    private void build(IntegratedServer server) {
        Tour.command(server, "fill " + at(-10, -1, -2) + at(10, 9, 10) + "minecraft:air");
        Tour.command(server, "fill " + at(-10, -1, -2) + at(10, -1, 10) + "minecraft:stone");
        // The piston pushes three planks east; two poles behind it.
        Tour.command(server, "fill " + at(-8, 1, 0) + at(-7, 1, 0) + "create:piston_extension_pole[facing=east]");
        Tour.command(server, "setblock " + at(-6, 1, 0) + "create:mechanical_piston[facing=east,axis_along_first=false,state=retracted]");
        Tour.command(server, "fill " + at(-5, 1, 0) + at(-5, 3, 0) + "minecraft:oak_planks");
        // The bearing turns a plank and the two glued on it.
        Tour.command(server, "setblock " + at(4, 1, 0) + "create:mechanical_bearing[facing=up]");
        Tour.command(server, "fill " + at(4, 2, 0) + at(4, 4, 0) + "minecraft:oak_planks");
        // Glued as Drive does it; server.execute runs after the commands above, which are queued the same way.
        server.execute(() -> { for (BlockPos low : new BlockPos[]{at.offset(-5, 1, 0), at.offset(4, 2, 0)}) server.overworld().addFreshEntity(new com.zurrtum.create.content.contraptions.glue.SuperGlueEntity(server.overworld(), new AABB(low).expandTowards(0, 2, 0))); });
        // Either axis may be the piston's shaft: a motor on each side, whichever fits turns it, the way that extends it.
        Tour.command(server, "setblock " + at(-6, 1, 1) + "create:creative_motor[facing=north]");
        Tour.command(server, "setblock " + at(-6, 2, 0) + "create:creative_motor[facing=down]");
        Tour.command(server, "setblock " + at(4, 0, 0) + "create:creative_motor[facing=up]");
        for (int x = -10; x <= 70; x += 27) Tour.command(server, "fill " + at(x, 0, 8) + at(x + 26, 5, 8) + "minecraft:air");
        Tour.command(server, "fill " + at(-10, -1, 8) + at(70, -1, 8) + "minecraft:stone");
        Tour.command(server, "fill " + at(-10, 0, 8) + at(70, 0, 8) + "create:track[shape=xo]");
    }

    private static String moving(ServerLevel level, BlockPos p, AbstractContraptionEntity e, Exception wrong) {
        // A server catching up can push the planks out and set them down between two looks.
        if (e == null && level.getBlockState(p.east(3)).is(net.minecraft.world.level.block.Blocks.OAK_PLANKS)) return "moves, and is done, with " + planks(level, p) + " planks";
        if (e == null) return "didn't move (" + (wrong == null ? "no reason given" : wrong.getClass().getSimpleName()) + "; planks at its front: " + planks(level, p) + ")";
        return "moves " + e.getContraption().getBlocks().values().stream().filter(b -> b.state().is(net.minecraft.world.level.block.Blocks.OAK_PLANKS)).count() + " of 3 planks";
    }

    private static Exception wrong(MechanicalPistonBlockEntity be) {
        try { var f = com.zurrtum.create.content.contraptions.piston.LinearActuatorBlockEntity.class.getDeclaredField("lastException"); f.setAccessible(true); return (Exception) f.get(be); } catch (ReflectiveOperationException e) { return e; }
    }

    private static int planks(ServerLevel level, BlockPos p) {
        int n = 0;
        for (BlockPos q : BlockPos.betweenClosed(p.offset(-4, -4, -4), p.offset(4, 4, 4))) if (level.getBlockState(q).is(net.minecraft.world.level.block.Blocks.OAK_PLANKS)) n++;
        return n;
    }

    private void look(ServerLevel level) {
        BlockPos p = at.offset(-6, 1, 0), b = at.offset(4, 1, 0);
        if (level.getBlockEntity(p) instanceof MechanicalPistonBlockEntity be && !piston.contains("moves")) piston = "speed " + be.getSpeed() + " " + moving(level, p, be.movedContraption, wrong(be));
        if (level.getBlockEntity(b) instanceof MechanicalBearingBlockEntity be && !bearing.contains("moves")) bearing = "speed " + be.getSpeed() + " " + moving(level, b, entity(level, b), be.lastException);
    }

    private static AbstractContraptionEntity entity(ServerLevel level, BlockPos p) {
        return level.getEntitiesOfClass(AbstractContraptionEntity.class, new AABB(p).inflate(2)).stream().findFirst().orElse(null);
    }

    private void down(ServerLevel level) {
        BlockPos p = at.offset(-6, 1, 0), b = at.offset(4, 1, 0);
        if (level.getBlockEntity(p) instanceof MechanicalPistonBlockEntity be) { be.disassemble(); piston += ", then " + planks(level, p) + " planks stand"; }
        if (level.getBlockEntity(b) instanceof MechanicalBearingBlockEntity be) { be.disassemble(); bearing += ", then " + planks(level, b) + " planks stand"; }
    }
}
