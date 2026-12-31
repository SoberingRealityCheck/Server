package dev.elysium.earth.gen;

import dev.elysium.earth.town.Decay;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;
import javax.imageio.ImageIO;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Pictures of old radio towers without the game, in some seconds, on made-up swells, with stand-ins for the parts of other
 * mods; and a check that nothing floats:   MastView OUT.png COLUMNS out,up,turn,pitch[;...] seed:lon:lat...
 * Compile with tools/ruin's RuinView, whose camera this is.
 */
final class MastView {
    public static void main(String[] a) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        int w = RuinView.W, h = RuinView.H, columns = Integer.parseInt(a[1]), n = 0;
        String[] views = a[2].split(";");
        int count = (a.length - 3) * views.length;
        BufferedImage sheet = new BufferedImage(w * columns, h * ((count + columns - 1) / columns), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sheet.createGraphics();
        for (int i = 3; i < a.length; i++) {
            String[] at = a[i].split(":");
            long seed = Long.parseLong(at[0]);
            Noise noise = new Noise(seed);
            // -Dsteep=0.8: a mountainside instead of swells, as steep as that.
            double steep = Double.parseDouble(System.getProperty("steep", "0"));
            var swells = RuinView.swells(noise);
            java.util.function.DoubleBinaryOperator land = (x, z) -> swells.applyAsDouble(x, z) + steep * x;
            OldTower[] own = new OldTower[1];
            OldTower tower = own[0] = new OldTower(0, 0, (int) Math.round(land.applyAsDouble(0, 0)), seed * 0x9E3779B97F4A7C15L, noise, Decay.at(Double.parseDouble(at[1]), Double.parseDouble(at[2])),
                    (x, z) -> (int) own[0].ground(x, z, land.applyAsDouble(x + 0.5, z + 0.5)));
            int side = 2 * RuinView.REACH;
            int[] cells = new int[side * side * (RuinView.DEEP + RuinView.TALL)];
            for (int z = -RuinView.REACH; z < RuinView.REACH; z++) for (int x = -RuinView.REACH; x < RuinView.REACH; x++) {
                int top = (int) tower.ground(x, z, land.applyAsDouble(x + 0.5, z + 0.5)) - tower.base;
                BlockState cover = tower.cover(x, z);
                for (int y = -RuinView.DEEP; y <= top; y++) cells[RuinView.at(x, y, z)] = RuinView.colour(y < top ? Blocks.DIRT.defaultBlockState() : cover != null ? cover : Blocks.GRASS_BLOCK.defaultBlockState());
            }
            Map<BlockPos, BlockState> all = new HashMap<>();
            tower.each(all::put);
            all.forEach((p, s) -> { if (RuinView.inside(p.getX(), p.getY() - tower.base, p.getZ())) cells[RuinView.at(p.getX(), p.getY() - tower.base, p.getZ())] = s.isAir() ? 0 : RuinView.colour(s); });
            int floating = 0, wide = 0;
            for (var e : all.entrySet()) {
                BlockPos p = e.getKey();
                if (e.getValue().isAir()) continue;
                wide = Math.max(wide, (int) Math.ceil(Math.hypot(p.getX(), p.getZ())));
                boolean by = p.getY() - 1 <= (int) tower.ground(p.getX(), p.getZ(), land.applyAsDouble(p.getX() + 0.5, p.getZ() + 0.5));
                for (Direction d : Direction.values()) by |= all.containsKey(p.relative(d)) && !all.get(p.relative(d)).isAir();
                if (!by) floating++;
            }
            System.out.println(seed + " " + tower.plan() + ", blocks " + all.size() + ", reaches " + wide + ", floating " + floating + ", gaps " + tower.gaps().size());
            for (String view : views) {
                double[] v = java.util.Arrays.stream(view.split(",")).mapToDouble(Double::parseDouble).toArray();
                g.drawImage(RuinView.view(cells, tower.base, v), w * (n % columns), h * (n / columns), null);
                g.setColor(Color.BLACK);
                g.drawString(seed + "", w * (n % columns) + 6, h * (n / columns) + 14);
                n++;
            }
        }
        ImageIO.write(sheet, "png", new java.io.File(a[0]));
    }
}
