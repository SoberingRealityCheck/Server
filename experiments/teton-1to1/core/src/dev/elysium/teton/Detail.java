package dev.elysium.teton;

/** Invented relief between elevation samples. Deterministic, thread safe. */
public interface Detail {
    /**
     * Metres to add to the sampled elevation.
     * @param slope    rise over run of the sampled terrain (0 flat, 1 is 45 degrees)
     * @param altitude sampled elevation in metres
     * @param footprint width in blocks of the area this value stands for; leave out features smaller than this
     */
    double offset(double x, double z, double slope, double altitude, int footprint);
}
