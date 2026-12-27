import dev.elysium.map.SketchPainter;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Map;
import javax.imageio.ImageIO;

/**
 * Draws the gate and warp tower icons for maps that are not sketched (the Nether), in the sketch's own hand.
 * After build.sh: java -cp .build/classes:.build/annotations.jar tools/Marks.java ../elysium-atlas/src/main/resources/assets/elysium_atlas/textures/atlas/marker
 */
public final class Marks {
	public static void main(String[] args) throws Exception {
		for (var mark : Map.of("gate", SketchPainter.Sign.GATE, "warp_tower", SketchPainter.Sign.TOWER).entrySet()) {
			BufferedImage image = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
			image.setRGB(0, 0, 64, 64, SketchPainter.drawing(mark.getValue(), 64, 1), 0, 64);
			ImageIO.write(image, "png", new File(args[0], mark.getKey() + ".png"));
		}
	}
}
