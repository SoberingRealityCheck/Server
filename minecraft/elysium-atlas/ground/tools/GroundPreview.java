import dev.elysium.atlas.GroundRules;
import java.io.DataInputStream;
import java.io.BufferedInputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/** Runs GroundRules over a grid from preview.py: writes kind, tree cover (percent) and rock index per cell. */
class GroundPreview {
    public static void main(String[] a) throws Exception {
        GroundRules rules;
        try (var r = Files.newBufferedReader(Path.of(a[0]))) {
            rules = new GroundRules(r, Long.parseLong(a[1]));
        }
        try (var in = new DataInputStream(new BufferedInputStream(Files.newInputStream(Path.of(a[2])), 1 << 20))) {
            int w = in.readInt();
            int h = in.readInt();
            double cell = in.readDouble();
            double latitude = in.readDouble();
            byte[] out = new byte[w * h * 3];
            for (int i = 0; i < w * h; i++) {
                double x = (i % w) * cell;
                double z = (i / w) * cell;
                double height = in.readFloat();
                var g = rules.at(x, z, latitude, height, in.readFloat(), in.readFloat(), 1e6, 1e6, false);
                out[3 * i] = (byte) g.kind().ordinal();
                out[3 * i + 1] = (byte) Math.min(200, 100 * g.trees());
                out[3 * i + 2] = (byte) (g.top() == null ? 0 : (g.top().hashCode() & 127));
            }
            Files.write(Path.of(a[3]), out);
        }
    }
}
