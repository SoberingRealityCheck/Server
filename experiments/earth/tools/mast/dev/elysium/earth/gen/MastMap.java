package dev.elysium.earth.gen;

/** The summits that have an old tower in worlds of the seeds given, as lines of seed, x, z and metres commanded. */
public final class MastMap {
    public static void main(String[] args) {
        for (String seed : args) for (var s : EarthMasts.chosen(Long.parseLong(seed))) System.out.println(seed + "\t" + s.getX() + "\t" + s.getZ() + "\t" + s.getY());
    }
}
