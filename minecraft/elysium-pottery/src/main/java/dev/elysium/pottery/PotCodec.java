package dev.elysium.pottery;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.elysium.pottery.clay.Clay;
import dev.elysium.pottery.clay.Coat;
import dev.elysium.pottery.clay.Firing;
import dev.elysium.pottery.clay.Form;
import dev.elysium.pottery.clay.Glaze;
import dev.elysium.pottery.clay.Pot;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** How a pot is written down. */
public final class PotCodec {
    private static final Codec<byte[]> BYTES = Codec.BYTE_BUFFER.xmap(b -> { byte[] out = new byte[b.remaining()]; b.duplicate().get(out); return out; }, ByteBuffer::wrap);
    private static final Codec<Clay> CLAY = Codec.STRING.comapFlatMap(s -> {
        try { return DataResult.success(Clay.valueOf(s.toUpperCase(java.util.Locale.ROOT))); } catch (IllegalArgumentException e) { return DataResult.error(() -> "no such clay: " + s); }
    }, c -> c.name().toLowerCase(java.util.Locale.ROOT));
    public static final Codec<Glaze> GLAZE = RecordCodecBuilder.create(i -> i.group(
            Codec.FLOAT.optionalFieldOf("flux", 0f).forGetter(Glaze::flux), Codec.FLOAT.optionalFieldOf("ash", 0f).forGetter(Glaze::ash),
            Codec.FLOAT.optionalFieldOf("milk", 0f).forGetter(Glaze::milk), Codec.FLOAT.optionalFieldOf("iron", 0f).forGetter(Glaze::iron),
            Codec.FLOAT.optionalFieldOf("copper", 0f).forGetter(Glaze::copper), Codec.FLOAT.optionalFieldOf("cobalt", 0f).forGetter(Glaze::cobalt),
            Codec.FLOAT.optionalFieldOf("manganese", 0f).forGetter(Glaze::manganese), Codec.FLOAT.optionalFieldOf("craze", 0f).forGetter(Glaze::craze)).apply(i, Glaze::new));
    private static final Codec<Coat> COAT = RecordCodecBuilder.create(i -> i.group(
            GLAZE.fieldOf("glaze").forGetter(Coat::glaze), Codec.FLOAT.fieldOf("depth").forGetter(Coat::depth), Codec.FLOAT.optionalFieldOf("tilt", 0f).forGetter(Coat::tilt),
            Codec.FLOAT.optionalFieldOf("angle", 0f).forGetter(Coat::angle), Codec.FLOAT.optionalFieldOf("width", 1f).forGetter(Coat::width),
            Codec.BOOL.optionalFieldOf("inside", false).forGetter(Coat::inside), Codec.FLOAT.optionalFieldOf("thick", 1f).forGetter(Coat::thick)).apply(i, Coat::new));
    private static final Codec<Firing> FIRING = RecordCodecBuilder.create(i -> i.group(
            Codec.FLOAT.fieldOf("heat").forGetter(Firing::heat), Codec.FLOAT.fieldOf("smoke").forGetter(Firing::smoke),
            Codec.FLOAT.optionalFieldOf("ash", 0f).forGetter(Firing::ash), Codec.FLOAT.optionalFieldOf("flame", 0f).forGetter(Firing::flame)).apply(i, Firing::new));

    private static final Codec<Form> FORM = BYTES.comapFlatMap(b -> { Form f = read(b); return f == null ? DataResult.error(() -> "not a pot's shape") : DataResult.success(f); }, PotCodec::write);

    public static final Codec<Pot> CODEC = RecordCodecBuilder.<Pot>create(i -> i.group(
            FORM.fieldOf("form").forGetter(Pot::form),
            CLAY.optionalFieldOf("clay", Clay.BUFF).forGetter(Pot::clay), Codec.LONG.optionalFieldOf("seed", 0L).forGetter(Pot::seed),
            BYTES.optionalFieldOf("paint").forGetter(p -> p.paint().length == 0 ? Optional.empty() : Optional.of(pack(p.paint()))),
            COAT.sizeLimitedListOf(6).optionalFieldOf("glazes", List.of()).forGetter(Pot::coats), FIRING.optionalFieldOf("fired").forGetter(p -> Optional.ofNullable(p.firing())))
            .apply(i, (r, c, s, p, g, f) -> new Pot(r, c, s, p.map(PotCodec::unpack).orElse(new int[0]), List.copyOf(g), f.orElse(null))));
    public static final StreamCodec<RegistryFriendlyByteBuf, Pot> STREAM = ByteBufCodecs.fromCodecWithRegistries(CODEC);

    private PotCodec() {}

    /** The height, then wall and floor, the rim, the marks, the radii, and each handle. */
    public static byte[] write(Form f) {
        ByteBuffer out = ByteBuffer.allocate(4 + f.lift().length + f.marks().length + f.grid().length + f.handles().size() * (1 + 4 * Form.Handle.POINTS));
        out.put((byte) f.height()).put((byte) f.wall()).put((byte) Math.min(127, f.floor())).put((byte) f.handles().size()).put(f.lift()).put(f.marks()).put(f.grid());
        for (Form.Handle h : f.handles()) out.put((byte) h.turn()).put(h.points());
        return out.array();
    }
    /** Or null. Never trust a shape from outside: one too big for its texture, or folded in on itself, could stop the game. */
    public static Form read(byte[] data) {
        if (data.length < 4) return null;
        ByteBuffer in = ByteBuffer.wrap(data);
        int h = in.get(), wall = in.get(), floor = in.get(), handles = in.get();
        if (h < 3 || h > Form.TALLEST || wall < 4 || wall > 48 || floor < 8 || handles < 0 || handles > 2 || data.length != 4 + Form.SIDES + (h + 1) * (1 + Form.SIDES) + handles * (1 + 4 * Form.Handle.POINTS)) return null;
        byte[] lift = new byte[Form.SIDES], marks = new byte[h + 1], grid = new byte[(h + 1) * Form.SIDES];
        in.get(lift).get(marks).get(grid);
        for (byte b : lift) if (Math.abs(b) > 10) return null;
        for (byte b : marks) if (b < 0 || b > 15) return null;
        for (byte b : grid) if (b < Form.NARROWEST || b > Form.WIDEST) return null;
        List<Form.Handle> on = new ArrayList<>();
        for (int i = 0; i < handles; i++) {
            int turn = in.get() & 255;
            byte[] p = new byte[4 * Form.Handle.POINTS];
            in.get(p);
            for (int k = 0; k < p.length; k++) if (k % 4 > 1 ? p[k] < 2 || p[k] > 32 : p[k] < (k % 4 == 1 ? -128 : 0)) return null;
            on.add(new Form.Handle(turn, p));
        }
        return new Form(grid, lift, marks, wall, floor, List.copyOf(on));
    }

    /** A list of the colours used, then one byte a texel: number of colours, each as ARGB, then places in the list, 0 for bare. */
    public static byte[] pack(int[] paint) {
        List<Integer> used = new ArrayList<>();
        byte[] at = new byte[paint.length];
        for (int i = 0; i < paint.length; i++) {
            if (paint[i] >>> 24 == 0) continue;
            int k = used.indexOf(paint[i]);
            if (k < 0) { if (used.size() == 255) k = nearest(used, paint[i]); else { k = used.size(); used.add(paint[i]); } }
            at[i] = (byte) (k + 1);
        }
        ByteBuffer out = ByteBuffer.allocate(1 + 4 * used.size() + at.length).put((byte) used.size());
        for (int c : used) out.putInt(c);
        return out.put(at).array();
    }
    public static int[] unpack(byte[] data) {
        if (data.length == 0) return new int[0];
        ByteBuffer in = ByteBuffer.wrap(data);
        int n = in.get() & 255;
        if (in.remaining() < 4 * n) return new int[0];
        int[] colors = new int[n + 1];
        for (int i = 1; i <= n; i++) colors[i] = in.getInt();
        int[] out = new int[Math.min(8192, in.remaining())];
        for (int i = 0; i < out.length; i++) out[i] = colors[Math.min(n, in.get() & 255)];
        return out;
    }
    private static int nearest(List<Integer> used, int c) {
        int best = 0, least = Integer.MAX_VALUE;
        for (int i = 0; i < used.size(); i++) {
            int u = used.get(i), d = 0;
            for (int k = 0; k < 32; k += 8) { int e = (u >> k & 255) - (c >> k & 255); d += e * e; }
            if (d < least) { least = d; best = i; }
        }
        return best;
    }
}
