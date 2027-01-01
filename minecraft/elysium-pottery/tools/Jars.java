import dev.elysium.pottery.clay.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.*;
import javax.imageio.ImageIO;

/** The jars the brushes stand in: four of our own pots, seen from the side. Jars OUT.png, used by bench_art.py. */
public class Jars {
    public static void main(String[] a) throws Exception {
        String[][] g = {{"white", "cobalt"}, {"honey", "copper"}, {"cream", "hare"}, {"jun", "plum"}};
        BufferedImage out = new BufferedImage(4 * 56, 64, BufferedImage.TYPE_INT_ARGB);
        for (int i = 0; i < 4; i++) {
            byte[] r = {8, 10, 11, 11, 12, 12, 12, 11, 10, 9, 10};
            Pot p = new Pot(Form.even(r), i % 2 == 0 ? Clay.BUFF : Clay.RED, 300 + i, new int[0], List.of(Sheet.dip(g[i][0], .86, .04, .2, true), Sheet.dip(g[i][1], .4, .06, .5, false)), new Firing(.85f, .1f, .1f, .3f));
            out.getGraphics().drawImage(Sheet.draw(p, 2, 4, .39, .0, 56, 64), i * 56, 0, null);
        }
        ImageIO.write(out, "png", new File(a[0]));
    }
}
