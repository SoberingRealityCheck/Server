package dev.elysium.netherlife.client;

import net.minecraft.util.Mth;

/** How each creature moves. Toad, dropbear and mosquito after Alex's Mobs, the moth after Infernal Expansion. */
final class Poses {
    /** a: tongue out, b: sitting, c: tongue's length in blocks. */
    static void toad(Rig r, Rig.State s) {
        float at = s.walkAnimationPos, go = Math.min(1, s.walkAnimationSpeed), age = s.ageInTicks;
        float glow = 0.75f + (Mth.cos(age * 0.2f) + 1) * 0.125f + s.a * 0.5f;
        r.size("right_gland", glow, glow, glow);
        r.size("left_gland", glow, glow, glow);
        r.size("tongue", 1 - s.a * 0.5f, 1, 1 + s.a * s.c * 1.5f);
        r.shift("right_eye", s.a, 0.1f, 1.5f, 0).shift("left_eye", s.a, -0.1f, 1.5f, 0).turn("head", s.a, -45, 0, 0).shift("head", s.a, 0, 0, -1.3f).turn("tongue", s.a, s.xRot - 5, 0, 0);
        for (String side : new String[]{"left_", "right_"})
            r.shift(side + "arm", s.b, 0, 1, 0).shift(side + "leg", s.b, 0, -2, 0).turn(side + "arm", s.b, 15, 0, 0).turn(side + "leg", s.b, 15, 0, 0);
        r.turn("body", s.b, -15, 0, 0);
        r.flap("body", 1.2f, 0.175f, false, 0, 0, at, go).swing("body", 1.2f, 0.175f, false, 1, 0, at, go)
                .walk("left_arm", 1.2f, 0.5f, false, -2.5f, -0.3f, at, go).walk("right_arm", 1.2f, 0.5f, true, -2.5f, 0.3f, at, go)
                .walk("right_leg", 1.2f, 0.5f, false, -2.5f, 0.1f, at, go).walk("left_leg", 1.2f, 0.5f, true, -2.5f, -0.1f, at, go);
        r.part("left_foot_pivot").xRot -= r.part("left_leg").xRot + r.part("body").xRot;
        r.part("right_foot_pivot").xRot -= r.part("right_leg").xRot + r.part("body").xRot;
        // the throat swells now and then
        float croak = Math.max(0, Mth.sin(age * 0.05f) - 0.6f) * 2.5f * (0.6f + 0.4f * Mth.sin(age * 0.9f));
        r.size("sac", 1 + croak * 0.05f, 1 + croak * 0.25f, 1 + croak * 0.1f);
    }

    /** a: upside down, b: dazed, c: growling, d: a swipe, 1 to 0. */
    static void dropbear(Rig r, Rig.State s) {
        float at = s.walkAnimationPos, go = Math.min(1, s.walkAnimationSpeed), age = s.ageInTicks;
        float side = s.a > 0.5f ? -1 : 1;
        r.turn("root", s.a, 0, 0, 180).shift("root", s.a, 0, -21, 0);
        r.walk("leg_left", 0.7f, 0.7f, false, 0, 0, at, go).walk("leg_right", 0.7f, 0.7f, true, 0, 0, at, go).walk("arm_right", 0.7f, 0.7f, false, 0, 0, at, go).walk("arm_left", 0.7f, 0.7f, true, 0, 0, at, go)
                .flap("front_body", 0.7f, 0.14f, false, -2, 0, at, go).flap("head", 0.7f, 0.14f, true, -2, 0, at, go).bob("body", 0.7f, 0.7f, at, go)
                .flap("ear_right", 0.2f, 0.1f, false, -1, 0, age, 1).flap("ear_left", 0.2f, 0.1f, true, -1, 0, age, 1);
        r.part("head").yRot += s.yRot * 0.9f * side * Mth.DEG_TO_RAD * (1 - s.b);
        r.part("head").xRot += s.xRot * 0.9f * side * Mth.DEG_TO_RAD * (1 - s.b);
        // jaws wide and shaking before it lets go
        float shake = Mth.sin(age * 2.2f) * 4;
        r.turn("jaw", s.c, 45 + shake, 0, 0).turn("head", s.c, -12, shake, 0).turn("arm_left", s.c, 0, 0, -25).turn("arm_right", s.c, 0, 0, 25);
        // flat on its belly, head rolling
        r.shift("body", s.b, 0, 7, 0).turn("leg_left", s.b, 60, 0, -50).turn("leg_right", s.b, 60, 0, 50).turn("arm_left", s.b, -30, 0, -75).turn("arm_right", s.b, -30, 0, 75)
                .turn("head", s.b, 15, Mth.sin(age * 0.25f) * 18, Mth.cos(age * 0.25f) * 14).turn("jaw", s.b, 18, 0, 0);
        float swipe = Mth.sin(s.d * Mth.PI);
        r.turn("arm_left", swipe, -80, 0, 20).turn("front_body", swipe, 0, -18, 0).turn("jaw", swipe, 35, 0, 0);
    }

    /** a: perched on someone, b: how full, 0 to 1. */
    static void mosquito(Rig r, Rig.State s) {
        float age = s.ageInTicks, fly = 1 - s.a;
        r.walk("antennaR", 0.5f, 0.075f, false, 0, 0.1f, age, 1).walk("antennaL", 0.5f, 0.075f, false, 0, 0.1f, age, 1);
        r.turn("body", s.a, -90, 180, 0).turn("head", s.a, 40, 0, 0).turn("mouth", s.a, 10, 0, 0);
        if (s.a > 0.5f) r.size("mouth", 1, 0.85f + Mth.sin(age) * 0.15f, 1);
        r.flap("wingL", 1.65f, 0.6f, true, 0, 0.2f, age, 0.25f + 0.75f * fly).flap("wingR", 1.65f, 0.6f, false, 0, 0.2f, age, 0.25f + 0.75f * fly);
        r.bob("body", 0.25f, 2.5f * fly, age, 1);
        int[] in = {30, 20, 5};
        for (int i = 0; i < 3; i++) {
            r.turn("legL" + (i + 1), s.a, 0, 0, 50).turn("legR" + (i + 1), s.a, 0, 0, -50).turn("legL" + (i + 1), fly, 0, -in[i], 60).turn("legR" + (i + 1), fly, 0, in[i], -60);
            r.flap("legL" + (i + 1), 0.5f, 0.25f, true, i, 0.1f, age, fly).flap("legR" + (i + 1), 0.5f, 0.25f, false, i, 0.1f, age, fly);
        }
        r.walk("tail", 0.5f, 0.075f, false, 0, -0.1f, age, fly);
        float fat = 1 + s.b * 0.6f;
        r.part("tail").xRot -= s.b * 0.2f;
        r.size("tail", fat, fat, 1 + s.b * 0.2f);
    }

    static void moth(Rig r, Rig.State s) {
        float beat = Mth.cos(0.75f * s.ageInTicks);
        r.part("left_wing").yRot = beat;
        r.part("right_wing").yRot = -beat;
        r.part("antenna").xRot = Mth.cos(0.2f * s.ageInTicks) * 0.2f;
        r.part("all").y += beat * 0.8f;
    }
}
