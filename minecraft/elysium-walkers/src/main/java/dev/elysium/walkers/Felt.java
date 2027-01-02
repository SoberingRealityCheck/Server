package dev.elysium.walkers;

/** What pulls and pushes on a body besides gravity and its own legs: balloons, propellers, levitite, air. */
public interface Felt {
    /** The upward push since the last call, as an impulse. */
    double elysium_walkers$lift();
}
