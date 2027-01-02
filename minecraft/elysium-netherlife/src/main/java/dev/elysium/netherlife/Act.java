package dev.elysium.netherlife;

/** Where a creature is in what it is doing, and how it strikes. */
public final class Act {
    /** Client: how far into each of its three poses it is, and when it last struck. */
    public final Ease[] poses = {new Ease(6), new Ease(6), new Ease(6)};
    public int swiped = -100, twitched = -100;
    /** Ticks since it began what it is doing, and until it may start something again. */
    public int age, rest = 40;
    /** A blow: from how near, over how wide an angle, how hard, how far it throws; the ticks of warning, and the pause after. */
    double reach = 2.6, arc = 100, damage = 4, push = 0.4, up = 0.15, pace = 1;
    int windup = 16, cool = 30;
}
