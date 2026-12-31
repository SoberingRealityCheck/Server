package dev.elysium.combat.client;

/** On the game client: a jab clicked a moment too early, waiting for the arm to come back. */
public interface QueuedJab {
    void elysium$tickJab();
}
