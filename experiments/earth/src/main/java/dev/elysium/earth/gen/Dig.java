package dev.elysium.earth.gen;

import dev.elysium.earth.town.Decay;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.DoubleBinaryOperator;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A small house of the after age that the soil has covered, to be found and brushed out. Over its walls the grass has
 * dried, as it does over real ones, so the rooms show as pale lines from a height; on one side the ground has slumped and
 * lays its layers bare. From the top: soil, the floor with what was left on it, clean earth, one thin black line with
 * gold in it, and a piece of an old world floor. The line is the same in every dig.
 *
 * <p>The seed draws the rooms, what each was for and how the house ended, and the finds of all rooms follow from that
 * ending. Four of them are the sherds of one pot, which shows it.
 */
final class Dig extends Ruin {
    static final int WIDE = 34;
    /** How the house ended, and the pot that tells of it, side by side. */
    enum End {
        BURNT("shelter danger burn mourner"), LEFT("shelter friend explorer heartbreak"), STAYED("sheaf plenty heart skull");
        final String[] pot;
        End(String pot) { this.pot = pot.split(" "); }
        String id() { return name().toLowerCase(Locale.ROOT); }
    }
    enum Use { HEARTH, STORE, WORK, SLEEP; String id() { return name().toLowerCase(Locale.ROOT); } }

    /** A room: round where {@code half} is 0, else as long again by that much each way along {@code way}. */
    private record Room(double x, double z, double radius, double half, double way, Use use, int from) {
        double off(double px, double pz) {
            double dx = px - x, dz = pz - z, along = Math.clamp(dx * Math.cos(way) + dz * Math.sin(way), -half, half);
            return Math.hypot(dx - along * Math.cos(way), dz - along * Math.sin(way)) - radius;
        }
    }
    /** A brushable block, and the table its find comes from. */
    record Find(int x, int y, int z, String table) {}

    private static final double WALL = 1.25;
    private static final BlockState DIRT = Blocks.DIRT.defaultBlockState(), COARSE = Blocks.COARSE_DIRT.defaultBlockState(), GRAVEL = Blocks.GRAVEL.defaultBlockState(), STRAW = Blocks.DIRT_PATH.defaultBlockState(),
            CLEAN = Blocks.PACKED_MUD.defaultBlockState(), LINE = Blocks.BLACKSTONE.defaultBlockState(), FLECK = Blocks.GILDED_BLACKSTONE.defaultBlockState(),
            CHAR = Blocks.POLISHED_BASALT.defaultBlockState(), OLD_WALL = named("light_gray_concrete"), OLD_JOINT = named("gray_concrete");
    private static final Block[] TOOLS = {Blocks.LOOM, Blocks.SMITHING_TABLE, Blocks.CAULDRON, Blocks.STONECUTTER, Blocks.CARTOGRAPHY_TABLE, Blocks.FLETCHING_TABLE};

    final End end;
    private final List<Room> rooms = new ArrayList<>();
    /** Graves beside the house: place and direction. */
    private final double[][] graves;
    /** Height of the after age's floor, of the black line and of the old world's floor. */
    final int floor, line, old;
    /** The way to the slump, its lip's distance, and its depth. */
    private final double slump, lip, deep;
    /** Direction of the outer door, from the first room. */
    private final double door;
    private final List<Find> finds = new ArrayList<>();

    /** Whether the rooms are drawn as if dug out to the floor, for pictures. */
    private final boolean open;

    Dig(int x, int z, long seed, boolean open, Noise noise, Decay decay, DoubleBinaryOperator land) {
        super(x, z, WIDE, seed, 0, noise, decay, land);
        this.open = open;
        RandomSource r = RandomSource.create(it.unimi.dsi.fastutil.HashCommon.mix(seed ^ 0x444947L));
        end = End.values()[r.nextInt(3)];
        floor = base - 4 - r.nextInt(2); line = floor - 4; old = line - 3;
        rooms.add(new Room(x + 0.5, z + 0.5, 3.6 + 1.4 * r.nextDouble(), r.nextInt(3) == 0 ? 0 : 1 + 2.5 * r.nextDouble(), Math.PI * r.nextDouble(), Use.HEARTH, -1));
        int more = 1 + r.nextInt(3);
        List<Use> uses = new ArrayList<>(List.of(Use.STORE, Use.WORK, Use.SLEEP));
        for (int i = 2; i > 0; i--) java.util.Collections.swap(uses, i, r.nextInt(i + 1));
        for (int tries = 0; rooms.size() <= more && tries < 60; tries++) {
            int from = r.nextInt(rooms.size());
            Room by = rooms.get(from);
            double a = 2 * Math.PI * r.nextDouble(), radius = 2.4 + 1.3 * r.nextDouble(), d = 0;
            // Walk out from the other room until the two share one wall.
            while (by.off(by.x + d * Math.cos(a), by.z + d * Math.sin(a)) < radius + WALL - 0.3) d += 0.25;
            Room next = new Room(by.x + d * Math.cos(a), by.z + d * Math.sin(a), radius, 0, 0, uses.get(rooms.size() - 1), from);
            boolean clear = Math.hypot(next.x - x, next.z - z) + radius < 15;
            for (Room o : rooms) if (o != by && o.off(next.x, next.z) < radius + WALL + 0.6) clear = false;
            if (clear) rooms.add(next);
        }
        double a = 0, best = -1;
        // The slump is where the rooms are not; the door on the way to neither.
        for (int k = 0; k < 24; k++) { double t = k * Math.PI / 12, far = 1e9; for (Room o : rooms) far = Math.min(far, o.off(x + 14 * Math.cos(t), z + 14 * Math.sin(t))); if (far > best) { best = far; a = t; } }
        slump = a; door = a + (r.nextBoolean() ? 1 : -1) * (0.9 + 0.5 * r.nextDouble());
        double edge = 0;
        while (off(x + 0.5 + edge * Math.cos(a), z + 0.5 + edge * Math.sin(a)) < -0.4 && edge < 20) edge += 0.25;
        lip = edge; deep = base - old + 1.5;
        graves = new double[end == End.STAYED ? 1 + r.nextInt(3) : end == End.BURNT ? r.nextInt(2) : 0][];
        for (int i = 0, tries = 0; i < graves.length && tries < 200; tries++) {
            double t = 2 * Math.PI * r.nextDouble(), d = 7 + 9 * r.nextDouble(), gx = x + 0.5 + d * Math.cos(t), gz = z + 0.5 + d * Math.sin(t);
            boolean clear = off(gx, gz) > 3.6 && off(gx, gz) < 7 && fallen(gx, gz) == 0;
            for (int k = 0; k < i; k++) if (Math.hypot(graves[k][0] - gx, graves[k][1] - gz) < 4) clear = false;
            if (clear || tries == 199) graves[i++] = new double[]{gx, gz, Math.PI * r.nextDouble()};
        }
        for (int i = 0; i < graves.length; i++) if (graves[i] == null) graves[i] = new double[]{x + 100, z, 0};
    }

    /** Blocks outside the nearest room; negative within one. */
    private double off(double px, double pz) { double off = 1e9; for (Room o : rooms) off = Math.min(off, o.off(px, pz)); return off; }

    private boolean way(double px, double pz) {
        for (Room o : rooms) {
            double fx = o.x, fz = o.z, tx, tz;
            if (o.from < 0) { tx = fx + 12 * Math.cos(door); tz = fz + 12 * Math.sin(door); }
            else { tx = rooms.get(o.from).x; tz = rooms.get(o.from).z; }
            double len = Math.hypot(tx - fx, tz - fz), along = ((px - fx) * (tx - fx) + (pz - fz) * (tz - fz)) / len, aside = Math.abs((px - fx) * (tz - fz) - (pz - fz) * (tx - fx)) / len;
            if (along > 0 && along < len && aside < 0.95) return true;
        }
        return false;
    }

    /** Whether a wall's stones lie under a column. */
    private boolean walled(int px, int pz) { double off = off(px + 0.5, pz + 0.5); return off >= 0 && off < WALL && !way(px + 0.5, pz + 0.5); }

    /** The share of the slump's whole depth by which the ground has gone at a column. */
    private double fallen(double px, double pz) {
        double dx = px - x - 0.5, dz = pz - z - 0.5, u = dx * Math.cos(slump) + dz * Math.sin(slump) - lip, w = Math.abs(-dx * Math.sin(slump) + dz * Math.cos(slump) + 1.6 * noise.at(px, pz, 7, 811));
        // An egg of ground, steep against the house and easy to walk down from the far side.
        double q = Math.hypot(w / 6.5, (u - 4) / (u < 4 ? 4.4 : 13));
        return q >= 1 ? 0 : Math.clamp((1 - q) * (u < 4 ? 2 : 1.35), 0, 1);
    }

    @Override double ground(int px, int pz, double natural) { return open && off(px + 0.5, pz + 0.5) < WALL ? Math.min(floor, buried(px, pz, natural)) : buried(px, pz, natural); }

    private int turf(int px, int pz) { return (int) buried(px, pz, land.applyAsDouble(px + 0.5, pz + 0.5)); }

    /** The ground as the soil lay before anyone dug. */
    private double buried(int px, int pz, double natural) {
        double gone = fallen(px + 0.5, pz + 0.5);
        return gone == 0 ? natural : Math.round(natural - deep * gone);
    }

    /** What lies at a height, under turf, or null where the land is as it was. */
    private BlockState layer(int px, int y, int pz) {
        double off = off(px + 0.5, pz + 0.5), ragged = off + 1.6 * noise.at(px, pz, 5, 801), speck = noise.hash(px * 31L + y, pz, 802);
        int sag = noise.at(px, pz, 9, 803) > 0.35 ? 1 : 0, l = line - sag;
        if (y == l && ragged < 11) return speck < 0.045 ? FLECK : LINE;
        if (ragged > 9) return null;
        if (y > floor) return speck < 0.16 ? COARSE : speck < 0.2 ? stone.rubble() : DIRT;
        if (y == floor) return off < 0 ? floor(px, pz, speck) : off < WALL ? stone.wall()[0] : COARSE;
        if (y > l) return CLEAN;
        if (y > old) return y == old + 1 && off < 7 && noise.hash(px, pz, 804) < 0.1 ? GRAVEL : speck < 0.3 ? stone.rubble() : speck < 0.55 ? Blocks.ANDESITE.defaultBlockState() : Blocks.TUFF.defaultBlockState();
        if (y == old) return Math.floorMod(px, 5) == 0 || Math.floorMod(pz, 5) == 0 ? OLD_JOINT : speck < 0.12 ? Blocks.TUFF.defaultBlockState() : Blocks.SMOOTH_STONE.defaultBlockState();
        return null;
    }

    private BlockState floor(int px, int pz, double speck) {
        if (end == End.BURNT && noise.even(px, pz, 5, 805) < 0.55) return speck < 0.5 ? CHAR : LINE;
        return speck < 0.2 ? CLEAN : paving(px, pz);
    }

    @Override BlockState cover(int px, int pz) {
        double off = off(px + 0.5, pz + 0.5), gone = fallen(px + 0.5, pz + 0.5);
        if (open && off < WALL) return layer(px, dug(px, pz), pz);
        if (gone > 0.12) { BlockState bare = layer(px, dug(px, pz), pz); return bare != null ? bare : gone > 0.3 ? COARSE : null; }
        boolean dry = decay.dust() > 0.6;
        // Thin soil over stone dries first; the deep earth in the rooms stays green longest.
        if (off > -0.35 && off < WALL + 0.3 && !way(px + 0.5, pz + 0.5)) return noise.hash(px, pz, 806) < 0.95 ? dry ? GRAVEL : STRAW : null;
        for (double[] g : graves) if (grave(g, px, pz) < 1) return dry ? COARSE : Blocks.PODZOL.defaultBlockState();
        return off < 0 && !dry ? Blocks.GRASS_BLOCK.defaultBlockState() : null;
    }

    private static double grave(double[] g, int px, int pz) {
        double dx = px + 0.5 - g[0], dz = pz + 0.5 - g[1];
        return Math.hypot((dx * Math.cos(g[2]) + dz * Math.sin(g[2])) / 2, (-dx * Math.sin(g[2]) + dz * Math.cos(g[2])) / 1.1);
    }

    @Override double trees(int px, int pz) { return Math.clamp((Math.hypot(px - x, pz - z) - 20) / 10, 0, 1); }
    @Override boolean covers(int px, int pz) { return off(px, pz) < 4 || fallen(px, pz) > 0; }
    @Override int summit() { return base + 8; }
    @Override protected boolean black(int px, int y, int pz) { return false; }
    @Override String plan() { return "buried house " + end.id() + ", rooms " + rooms.stream().map(o -> o.use.id()).toList() + " floor " + floor + " line " + line + " old floor " + old + " graves " + graves.length + " slump at " + (int) Math.toDegrees(slump) + " lip " + (int) lip; }
    /** Every brushable block, in the order the seed laid them. */
    List<Find> finds() { blocks(); return finds; }

    @Override protected Masonry build() {
        RandomSource r = RandomSource.create(seed ^ 0x46494E44L);
        Masonry pile = new Masonry(base);
        int reach = 28;
        for (int px = x - reach; px <= x + reach; px++) for (int pz = z - reach; pz <= z + reach; pz++) {
            int top = dug(px, pz);
            for (int y = old; y < top; y++) { BlockState of = layer(px, y, pz); if (of != null) pile.put(px, y, pz, of); }
            if (!walled(px, pz)) continue;
            top = turf(px, pz);
            // Walls end somewhere under the turf; here and there one still shows.
            double left = noise.even(px, pz, 6, 807);
            int up = left > 0.93 ? top + 1 : left > 0.86 ? top : top - 1 - (int) (2.4 * (1 - left));
            for (int y = floor + 1; y <= up; y++) pile.put(px, y, pz, wall(px, y, pz, 8));
        }
        List<List<String>> lists = new ArrayList<>();
        for (int i = 0; i < rooms.size(); i++) lists.add(new ArrayList<>());
        for (int i = 0; i < 4; i++) lists.get(i % rooms.size()).add("sherd/" + end.pot[i]);
        for (int i = 0; i < rooms.size(); i++) {
            String table = end.id() + "/" + rooms.get(i).use.id();
            for (int k = 0; k < (rooms.size() > 2 ? 1 : 2) - (end == End.LEFT && i > 0 && r.nextInt(3) == 0 ? 1 : 0); k++) lists.get(i).add(table);
        }
        for (int i = 0; i < rooms.size(); i++) furnish(pile, r, rooms.get(i), lists.get(i));
        for (double[] g : graves) {
            int gx = (int) Math.floor(g[0]), gz = (int) Math.floor(g[1]), top = dug(gx, gz);
            for (int px = gx - 3; px <= gx + 3; px++) for (int pz = gz - 3; pz <= gz + 3; pz++) if (grave(g, px, pz) < 1) for (int y = floor + 1; y < top; y++) pile.put(px, y, pz, COARSE);
            find(pile, gx, floor + 1, gz, "grave");
            int hx = (int) Math.floor(g[0] + 2.6 * Math.cos(g[2])), hz = (int) Math.floor(g[1] + 2.6 * Math.sin(g[2]));
            for (int y = floor + 1; y <= dug(hx, hz) + 1; y++) pile.put(hx, y, hz, stone.worn());
        }
        // The old world under it all: the foot of a wall, and what fell beside it.
        double run = r.nextDouble() * Math.PI, sx = Math.cos(run), sz = Math.sin(run), bend = 0.03 + 0.05 * r.nextDouble();
        for (double t = -11; t <= 11; t += 0.4) {
            int px = (int) Math.floor(x + t * sx - bend * t * t * sz), pz = (int) Math.floor(z + t * sz + bend * t * t * sx);
            if (off(px, pz) < 7 && dug(px, pz) > old + 2) for (int k = 1; k <= 1 + (noise.hash(px, pz, 808) < 0.6 ? 1 : 0); k++) pile.put(px, old + k, pz, OLD_WALL);
        }
        for (int i = 0, n = 2 + r.nextInt(2), tries = 0; i < n && tries < 80; tries++) {
            int px = x + r.nextInt(17) - 8, pz = z + r.nextInt(17) - 8;
            if (dug(px, pz) > line && !pile.get(px, old + 1, pz).is(OLD_WALL.getBlock()) && find(pile, px, old + 1, pz, "old_world")) i++;
        }
        return pile.finish(this::dug);
    }

    /** What stood in a room, and a scatter of loose gravel on its floor with the finds in it. */
    private void furnish(Masonry pile, RandomSource r, Room room, List<String> tables) {
        int mx = (int) Math.floor(room.x), mz = (int) Math.floor(room.z), y = floor + 1;
        switch (room.use) {
            case HEARTH -> { for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) pile.put(mx + dx, dx == 0 && dz == 0 ? floor : y, mz + dz, dx == 0 && dz == 0 ? CHAR : Math.abs(dx) + Math.abs(dz) == 2 ? DIRT : stone.worn()); }
            case STORE -> { for (int k = 0; k < 7; k++) { double a = k * Math.PI / 5; pile.put((int) Math.floor(room.x + (room.radius - 1) * Math.cos(a)), y, (int) Math.floor(room.z + (room.radius - 1) * Math.sin(a)), Blocks.MUD_BRICKS.defaultBlockState()); } }
            case WORK -> pile.put(mx, y, mz, TOOLS[r.nextInt(TOOLS.length)].defaultBlockState());
            case SLEEP -> { double a = r.nextDouble() * 2 * Math.PI; for (int k = 0; k < 2; k++) pile.put((int) Math.floor(room.x + (room.radius - 1.2) * Math.cos(a + 0.6 * k)), y, (int) Math.floor(room.z + (room.radius - 1.2) * Math.sin(a + 0.6 * k)), Blocks.HAY_BLOCK.defaultBlockState()); }
        }
        for (int i = 0, tries = 0; i < tables.size() && tries < 200; tries++) {
            double a = r.nextDouble() * 2 * Math.PI, d = (room.radius - 0.7) * Math.sqrt(r.nextDouble()), along = room.half * (2 * r.nextDouble() - 1);
            int px = (int) Math.floor(room.x + d * Math.cos(a) + along * Math.cos(room.way)), pz = (int) Math.floor(room.z + d * Math.sin(a) + along * Math.sin(room.way));
            BlockState there = pile.get(px, y, pz);
            if (there == null ? !open || room.off(px + 0.5, pz + 0.5) > -0.3 : !(there.is(Blocks.DIRT) || there.is(Blocks.COARSE_DIRT) || there.is(Blocks.GRAVEL)) || !find(pile, px, y, pz, tables.get(i))) continue;
            i++;
            for (int k = 0; k < 4; k++) {
                int qx = px + r.nextInt(3) - 1, qz = pz + r.nextInt(3) - 1;
                BlockState by = pile.get(qx, y, qz);
                if ((by == null ? open : by.is(Blocks.DIRT) || by.is(Blocks.COARSE_DIRT)) && room.off(qx + 0.5, qz + 0.5) < 0) pile.put(qx, y, qz, GRAVEL);
            }
        }
    }

    private boolean find(Masonry pile, int px, int y, int pz, String table) {
        if (y >= turf(px, pz) || pile.get(px, y, pz) != null && pile.get(px, y, pz).is(Blocks.SUSPICIOUS_GRAVEL)) return false;
        pile.put(px, y, pz, Blocks.SUSPICIOUS_GRAVEL.defaultBlockState());
        CompoundTag tag = new CompoundTag();
        tag.putString("id", "minecraft:brushable_block");
        tag.putString("LootTable", "elysium_earth:archaeology/" + table);
        tag.putLong("LootTableSeed", (long) (noise.hash(px * 31L + y, pz, 809) * Long.MAX_VALUE));
        pile.tag(px, y, pz, tag);
        finds.add(new Find(px, y, pz, table));
        return true;
    }
}
