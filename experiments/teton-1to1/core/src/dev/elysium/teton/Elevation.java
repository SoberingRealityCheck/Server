package dev.elysium.teton;

/** Ground truth elevation in metres. Thread safe. Coordinates are block x/z (1 block = 1 m). */
public interface Elevation {
    double height(double x, double z);
    /** Whether open water covers this point; its surface is then at {@link #height}. */
    boolean water(double x, double z);
}
