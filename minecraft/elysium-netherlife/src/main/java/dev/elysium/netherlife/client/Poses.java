package dev.elysium.netherlife.client;

import net.minecraft.util.Mth;

/** How each creature moves. Gaits, and the poses there were, after the mods they come from (tools/art.py); blows and tricks are new. */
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
        if (s.e > 0) r.turn("root", s.e, 0, 9 * Mth.sin(s.ageInTicks * 1.9f), 7 * Mth.sin(s.ageInTicks * 2.3f));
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

    // From here on a, b, c are the three things a creature does (see its class) and d is the blow itself, 1 to 0.

    private static final float STEP = 0.6662f;
    private static float gait(Rig.State s) { return Math.min(1, s.walkAnimationSpeed); }

    private static void legs(Rig r, Rig.State s, float much, String fore, String hind) {
        for (String n : fore.split(" ")) r.walk(n, STEP, much, false, 0, 0, s.walkAnimationPos, gait(s));
        for (String n : hind.split(" ")) r.walk(n, STEP, much, true, 0, 0, s.walkAnimationPos, gait(s));
    }

    /** a: screams, b: dives, c: lies on the ground. */
    static void vulture(Rig r, Rig.State s) {
        float age = s.ageInTicks, fly = 1 - s.c, beat = fly * (1 - s.b * 0.85f);
        r.turn("body", fly, 15, 0, 0).turn("neck", fly, -35, 0, 0).turn("head", fly, 25, 0, 0).turn("leftLeg", fly, 55, 0, 0).turn("rightLeg", fly, 55, 0, 0).turn("rightWing", fly, -70, -90, 0).turn("leftWing", fly, -70, 90, 0)
                .shift("rightWing", fly, 0, -2, -1).shift("leftWing", fly, 0, -2, -1).shift("body", fly, 0, 2, 0).shift("leftLeg", fly, 0, -3, 1).shift("rightLeg", fly, 0, -3, 1).shift("head", fly, 0, 3, -2);
        r.turn("body", s.a, -55, 0, 0).turn("neck", s.a, -35, 0, 0).turn("head", s.a, 90, 0, 0).turn("rightLeg", s.a, -100, 0, 0).turn("leftLeg", s.a, -100, 0, 0).shift("leftLeg", s.a, 0, 3, -2).shift("rightLeg", s.a, 0, 3, -2);
        r.turn("body", s.b, 30, 0, 0).turn("rightWing", s.b, 0, 0, 50).turn("leftWing", s.b, 0, 0, -50);
        float fast = s.a > 0.5f ? 0.9f : 0.4f;
        r.flap("rightWing", fast, 1, true, 0, 0, age, beat).flap("leftWing", fast, 1, false, 0, 0, age, beat).bob("body", fast * 0.5f, 1.6f, age, beat).walk("neck", 0.4f, 0.1f, false, 0, 0, age, fly).walk("head", 0.4f, 0.2f, true, 0, -0.1f, age, fly);
        r.turn("leftWing", s.c, 0, 0, 30 + 25 * Mth.sin(age * 0.9f)).turn("rightWing", s.c, 0, 0, -30 - 25 * Mth.cos(age * 0.8f)).turn("neck", s.c, 15, 0, 12 * Mth.sin(age * 0.5f));
        float heart = 1 + Math.min(1, s.kind * 0.5f) + 0.08f * Mth.sin(age * 0.3f);
        r.size("heart", heart, heart, heart);
    }

    static void vessel(Rig r, Rig.State s) {
        legs(r, s, 0.6f, "left_leg", "right_leg");
        r.walk("left_arm", STEP, 0.3f, true, 0, 0, s.walkAnimationPos, gait(s)).walk("right_arm", STEP, 0.3f, false, 0, 0, s.walkAnimationPos, gait(s)).look("head", s, 1);
        float tremble = Mth.sin(s.ageInTicks * 2.5f) * 2;
        r.turn("waist", s.a, -16, 0, tremble).turn("head", s.a, -18, tremble, 0).turn("left_arm", s.a, -165, 0, -14).turn("right_arm", s.a, -165, 0, 14);
        r.turn("waist", s.d, 42, 0, 0).turn("left_arm", s.d, -60, 0, 0).turn("right_arm", s.d, -60, 0, 0);
    }

    /** b: eats, c: sleeps. */
    static void voline(Rig r, Rig.State s) {
        legs(r, s, 1.4f, "leg_1 leg_4", "leg_2 leg_3");
        r.part("body").xRot -= Math.abs(Mth.cos(s.walkAnimationPos * 0.4662f)) * 0.9f * gait(s);
        r.turn("body", s.a, -55, 0, 0).turn("body", s.b, -20 + 18 * Mth.cos(s.ageInTicks), 0, 0).turn("body", s.d, 12, 0, 0);
        if (s.c > 0) { float breath = 1 + s.c * 0.06f * Mth.sin(s.ageInTicks * 0.08f); r.size("body", breath, breath, breath); for (int i = 1; i < 5; i++) r.size("leg_" + i, 1, 1 - s.c * 0.9f, 1); r.shift("body", s.c, 0, 1.8f, 0); }
    }

    /** b: something melts in it. */
    static void pyrno(Rig r, Rig.State s) {
        legs(r, s, 0.9f, "leg_1 leg_3", "leg_2 leg_4");
        r.look("head", s, 0.6f).flap("tail", 0.12f, 0.15f, false, 0, 0, s.ageInTicks, 1).flap("left_ear", 0.2f, 0.12f, false, 0, 0, s.ageInTicks, 1).flap("right_ear", 0.23f, 0.12f, true, 0, 0, s.ageInTicks, 1);
        r.turn("head", s.a, 32, 0, 0).shift("head", s.a, 0, 3, 1).turn("leg_1", s.a, 18 * Mth.sin(s.ageInTicks * 0.8f), 0, 0).turn("head", s.d, -48, 0, 0);
        float full = 1 + s.b * (0.05f + 0.04f * Mth.sin(s.ageInTicks * 0.5f));
        r.size("body", full, full, 1);
    }

    static void dwarf(Rig r, Rig.State s) {
        legs(r, s, 0.8f, "left_leg", "right_leg");
        r.walk("left_arm", STEP, 0.7f, true, 0, 0, s.walkAnimationPos, gait(s)).walk("right_arm", STEP, 0.7f, false, 0, 0, s.walkAnimationPos, gait(s)).walk("torso_2", STEP / 2, 0.15f, false, 0, 0, s.walkAnimationPos, gait(s)).look("head", s, 0.7f);
        r.turn("torso_2", s.a, -22, 0, 0).turn("left_arm", s.a, -155, 0, -12).turn("right_arm", s.a, -155, 0, 12).turn("jaw", s.a, 28, 0, 0).turn("head", s.a, 18, 0, 0);
        r.turn("torso_2", s.d, 42, 0, 0).turn("left_arm", s.d, -55, 0, 0).turn("right_arm", s.d, -55, 0, 0).turn("head", s.d, -20, 0, 0);
    }

    static void giant(Rig r, Rig.State s) {
        float at = s.walkAnimationPos, go = gait(s);
        r.walk("right_leg", 0.4f, 0.9f, true, 0, 0, at, go).walk("left_leg", 0.4f, 0.9f, false, 0, 0, at, go).walk("left_arm", 0.4f, 0.6f, true, 0, 0, at, go).walk("right_arm", 0.4f, 0.6f, false, 0, 0, at, go)
                .walk("torso_2", 0.3332f, 0.12f, false, 0, 0, at, go).look("head", s, 0.7f).walk("torso_2", 0.05f, 0.02f, false, 0, 0, s.ageInTicks, 1);
        r.turn("right_leg", s.a, 48, 0, 0).turn("right_leg_joint", s.a, 35, 0, 0).turn("torso", s.a, 10, -12, 0).turn("left_arm", s.a, -40, 0, 0).turn("right_arm", s.a, 30, 0, 0).turn("jaw", s.a, 20, 0, 0);
        r.turn("right_leg", s.d, -95, 0, 0).turn("torso", s.d, -16, 0, 0);
    }

    private static void wings(Rig r, Rig.State s, float open, String... wings) {
        r.part("left_shield").xRot += 1.2f * open; r.part("left_shield").yRot -= 0.4f * open; r.part("left_shield").zRot += 0.9f * open;
        r.part("right_shield").xRot += 1.2f * open; r.part("right_shield").yRot += 0.4f * open; r.part("right_shield").zRot -= 0.9f * open;
        float beat = Mth.cos(s.ageInTicks * 2.1f) * 0.47f + 1;
        for (String w : wings) { float side = w.startsWith("left") ? 1 : -1; r.part(w).xRot += beat * open; r.part(w).yRot += 0.45f * side * open; r.part(w).zRot += 0.25f * side * open; }
    }

    /** a: digs. */
    static void cerobeetle(Rig r, Rig.State s) {
        for (int i = 1; i < 4; i++) { r.flap("left_leg_" + i, 1.6662f, 0.7f, i == 2, 0, 0, s.walkAnimationPos, gait(s)).flap("right_leg_" + i, 1.6662f, 0.7f, i != 2, 0, 0, s.walkAnimationPos, gait(s)); }
        r.part("head").yRot += s.yRot * 0.35f * Mth.DEG_TO_RAD;
        r.turn("head", s.a, 26 + 12 * Mth.sin(s.ageInTicks * 0.9f), 16 * Mth.sin(s.ageInTicks * 0.45f), 0).shift("head", s.a, 0, 2, 0);
        r.turn("left_leg_1", s.a, 0, 30 * Mth.sin(s.ageInTicks), 0).turn("right_leg_1", s.a, 0, 30 * Mth.cos(s.ageInTicks), 0);
        wings(r, s, s.ground ? 0 : 1, "left_wing", "left_wing_2", "right_wing", "right_wing_2");
    }

    static void warpbeetle(Rig r, Rig.State s) {
        float go = gait(s);
        for (int i = 1; i < 4; i++) for (int side = -1; side < 2; side += 2) {
            var leg = r.part((side > 0 ? "left_leg_" : "right_leg_") + i);
            float at = s.walkAnimationPos * 1.1f - ((i == 2) == (side > 0) ? 4.4f : 0);
            leg.zRot -= side * Math.abs(Mth.cos(at)) * 1.3f * go;
            leg.yRot -= side * Mth.sin(at) * 0.8f * go;
        }
        r.look("head", s, 0.5f);
        wings(r, s, s.ground ? 0 : 1, "left_wing", "right_wing");
    }

    /** a: calls a vine up. */
    static void whisperer(Rig r, Rig.State s) {
        legs(r, s, 0.9f, "bipedLegLeft", "bipedLegRight");
        r.walk("bipedArmLeft", STEP, 0.7f, true, 0, 0, s.walkAnimationPos, gait(s)).walk("bipedArmRight", STEP, 0.7f, false, 0, 0, s.walkAnimationPos, gait(s)).look("bipedHeadBaseRotator", s, 1);
        float sway = Mth.sin(s.ageInTicks * 0.07f) * 3, shake = Mth.sin(s.ageInTicks * 1.7f) * 5;
        r.turn("bipedBody", 1, 0, sway, sway * 0.5f).turn("lowerLeftArm", 1, -14, 0, 0).turn("lowerRightArm", 1, -14, 0, 0);
        r.turn("bipedArmRight", s.a, -165, 0, 12 + shake).turn("bipedArmLeft", s.a, -35, 0, -38).turn("lowerLeftArm", s.a, -45, 0, 0).turn("bipedBody", s.a, -10, 0, 0).turn("bipedHead", s.a, -16, 0, 0);
        for (int i = 1; i < 5; i++) r.turn("petal" + i, s.a, 42, 0, 0);
    }

    /** a: how far up it is. The model is a tower; this is a switch of it. */
    static void vine(Rig r, Rig.State s) {
        float up = 0.01f + 0.14f * s.a, thick = 0.18f + 0.1f * s.a;
        r.size("everything", thick, up, thick);
        r.turn("everything", 1, Mth.sin(s.ageInTicks * 0.1f) * 5, 0, Mth.cos(s.ageInTicks * 0.13f) * 5);
    }

    /** a: about to shed. */
    static void shroomloin(Rig r, Rig.State s) {
        legs(r, s, 1.4f, "left_leg", "right_leg");
        r.walk("body", STEP, 0.25f, true, 0, 0, s.walkAnimationPos, gait(s)).walk("hat", STEP, 0.4f, true, 0, 0, s.walkAnimationPos, gait(s));
        r.turn("hat", s.a, 0, 0, 14 * Mth.sin(s.ageInTicks * 1.8f));
        float swell = 1 + s.a * 0.2f;
        r.size("hat", swell, swell, swell);
    }

    /** a: aims, b: darts. */
    static void glowsquito(Rig r, Rig.State s) {
        float beat = Mth.cos(2 * s.ageInTicks);
        r.part("left_wing").zRot += beat;
        r.part("right_wing").zRot -= beat;
        r.turn("stinger", s.a, -20, 0, 0).turn("butt", s.a, -25, 0, 0).turn("body", s.a, -12, 0, 0).turn("left_leg", 1, 12 + 6 * Mth.sin(s.ageInTicks * 0.3f), 0, 0).turn("right_leg", 1, 12 + 6 * Mth.cos(s.ageInTicks * 0.3f), 0, 0).turn("left_arm", s.b, 60, 0, 0).turn("right_arm", s.b, 60, 0, 0);
    }

    /** a: lid open, listening, b: in the air. */
    static void blindsight(Rig r, Rig.State s) {
        float at = s.walkAnimationPos, go = gait(s);
        r.walk("front_left_leg", STEP, 0.7f, false, 0, 0, at, go).walk("front_right_leg", STEP, 0.7f, true, 0, 0, at, go).walk("back_left_leg", STEP, 0.7f, true, 0, 0, at, go).walk("back_right_leg", STEP, 0.7f, false, 0, 0, at, go);
        r.turn("head", 1, 4 * Mth.sin(s.ageInTicks * 0.09f), 0, 0).turn("head", s.a, -48 + 4 * Mth.sin(s.ageInTicks * 1.4f), 0, 0).turn("head", s.b, -62, 0, 0);
        r.turn("back_left_leg", s.b, 50, 0, 0).turn("back_right_leg", s.b, 50, 0, 0).turn("all", s.b, -12, 0, 0).turn("head", s.d, 30, 0, 0).shift("all", s.a, 0, 1, 0);
    }

    /** a: crouches, b: leaps. */
    static void froststalker(Rig r, Rig.State s) {
        float at = s.walkAnimationPos, go = gait(s), age = s.ageInTicks;
        r.swing("tail1", 0.1f, 0.12f, false, 0, 0, age, 1).swing("tail2", 0.1f, 0.12f, false, -1.5f, 0, age, 1).swing("tail1", 0.7f, 0.3f, false, 0, 0, at, go).swing("tail2", 0.7f, 0.3f, false, -1.5f, 0, at, go);
        r.walk("legleft", 0.7f, 0.74f, false, 3, 0, at, go).walk("legright", 0.7f, 0.74f, true, 3, 0, at, go).walk("armleft", 0.7f, 0.74f, true, 2, 0, at, go).walk("armright", 0.7f, 0.74f, false, 2, 0, at, go).flap("neck", 0.7f, 0.2f, false, 4, 0, at, go).flap("head", 0.7f, 0.2f, true, 4, 0, at, go);
        r.turn("tail1", 1, -20, 0, 0).turn("tail2", 1, 10, 0, 0).look("head", s, 0.5f).look("neck", s, 0.4f);
        // shakes its spikes before it springs
        r.shift("body", s.a, 0, 3, 0).turn("body", s.a, 12, 11 * Mth.sin(age * 0.9f), 20 * Mth.sin(age * 0.9f)).turn("neck", s.a, -15, 0, -14 * Mth.sin(age * 0.9f)).turn("armleft", s.a, -30, 0, 0).turn("armright", s.a, -30, 0, 0).turn("legleft", s.a, -25, 0, 0).turn("legright", s.a, -25, 0, 0);
        r.turn("body", s.b, -45, 0, 0).turn("neck", s.b, 25, 0, 0).turn("head", s.b, 25, 0, 0).turn("armright", s.b, -50, 0, 40).turn("armleft", s.b, -50, 0, -40).turn("legright", s.b, -10, 0, 0).turn("legleft", s.b, -10, 0, 0).turn("tail1", s.b, 30, 0, 0).turn("jaw", s.b, 20, 0, 0).turn("jaw", s.d, 25, 0, 0);
    }

    /** a: the rods race, c: stunned. */
    static void banshee(Rig r, Rig.State s) {
        float age = s.ageInTicks;
        r.part("rod_orbit").zRot += age * 0.05f + s.a * age * 0.5f;
        float wide = 1 - s.a * 0.25f + s.d * 0.8f - s.c * 0.45f;
        r.size("rod_orbit", wide, wide, wide);
        r.turn("jaw", 1, 6 + 4 * Mth.sin(age * 0.08f), 0, 0).turn("jaw", s.a, 30, 0, 0).turn("jaw", s.d, 35, 0, 0).turn("body", s.a, -14, 0, 4 * Mth.sin(age * 2.2f)).turn("body", s.c, 28, 12 * Mth.sin(age * 0.5f), 0);
        r.bob("banshee", 0.1f, 1.5f, age, 1);
        r.part("body").xRot += s.xRot * 0.6f * Mth.DEG_TO_RAD;
    }

    /** c: a heap. */
    static void carcass(Rig r, Rig.State s) {
        r.look("head", s, 1 - s.c).walk("body", STEP, 0.25f, false, 0, 0, s.walkAnimationPos, gait(s)).walk("left_arm", STEP, 0.7f, true, 0, 0, s.walkAnimationPos, gait(s)).walk("right_arm", STEP, 0.7f, false, 0, 0, s.walkAnimationPos, gait(s));
        float lick = 1 + 0.1f * Mth.sin(s.ageInTicks * 0.6f);
        r.size("fire", lick, lick * (1 - s.c * 0.7f), lick);
        r.turn("left_arm", s.a, -130, 0, -10).turn("right_arm", s.a, -130, 0, 10).turn("left_arm", s.d, -70, 0, 0).turn("right_arm", s.d, -70, 0, 0);
        r.shift("head", s.c, 3, 18, -5).turn("head", s.c, 12, 35, 22).shift("body", s.c, 0, 14, 2).turn("body", s.c, 84, 12, 0).shift("left_arm", s.c, 3, 13, 0).turn("left_arm", s.c, 0, 30, -85).shift("right_arm", s.c, -4, 13, 3).turn("right_arm", s.c, 0, -25, 85);
    }

    /** a: claws, b: sinks, c: comes up. */
    static void embody(Rig r, Rig.State s) {
        float at = s.walkAnimationPos, go = gait(s);
        r.part("right_arm").xRot += Mth.sin(at) * 0.5f * go;
        r.part("left_arm").xRot -= Mth.sin(at) * 0.5f * go;
        r.part("body").zRot += Mth.sin(at) / 8 * go;
        r.look("head", s, 0.7f).shift("body", s.b, 0, 26, 0);
        float up = Math.max(s.a, s.c);
        r.turn("body", up, -28, 0, 0).turn("left_arm", up, -75, 0, -12).turn("right_arm", up, -75, 0, 12).turn("body", s.d, 25, 0, 0).turn("left_arm", s.d, -30, 0, 0).turn("right_arm", s.d, -30, 0, 0);
    }

    /** a: how steeply it climbs, in degrees. */
    static void serpent(Rig r, Rig.State s) {
        r.turn("head", 1, -s.a, 0, 0).walk("jaw", 0.05f, 0.06f, false, -1.2f, 0, s.ageInTicks, 1).turn("jaw", Math.clamp(Math.abs(s.a) / 45, 0, 1), 32, 0, 0);
    }

    /** a: runs. */
    static void stampede(Rig r, Rig.State s) {
        float at = s.walkAnimationPos * 0.55f, go = gait(s), age = s.ageInTicks;
        r.walk("left_leg", 1, 0.55f, false, 0, 0, at, go).walk("right_leg", 1, 0.55f, true, 0, 0, at, go);
        r.part("left_foot").xRot += Math.max(0, Mth.sin(at)) * 0.7f * go;
        r.part("right_foot").xRot += Math.max(0, -Mth.sin(at)) * 0.7f * go;
        r.part("stampede").y += Math.abs(Mth.sin(at)) * 2 * go;
        r.part("head").yRot += s.yRot * (s.ridden ? 0.1f : 0.5f) * Mth.DEG_TO_RAD;
        r.part("head").zRot += Mth.sin(at) * 0.12f * go;
        r.walk("jaw", 0.07f, 0.05f, false, 0, 0.05f, age, 1).flap("left_ear", 0.11f, 0.08f, false, 0, -0.1f, age, 1).flap("right_ear", 0.11f, 0.08f, true, 0, -0.1f, age, 1);
        r.turn("left_ear", s.a, 35, 0, -12).turn("right_ear", s.a, 35, 0, 12).turn("jaw", s.a, 10, 0, 0);
    }

    /** a: curls, b: rolls, c: hides. */
    static void roller(Rig r, Rig.State s) {
        float at = s.walkAnimationPos, go = gait(s), age = s.ageInTicks, curl = Math.max(s.a, Math.max(s.b, s.c)), walk = 1 - curl;
        r.shift("body", curl, 0, 6, 0);
        r.part("body").xRot += s.b * age * 0.75f;
        r.turn("body", s.a, -18 + 4 * Mth.sin(age * 1.5f), 0, 0);
        r.walk("right_leg", 1.2f, 1, false, 0, 0.2f, at, go * walk).walk("left_leg", 1.2f, 1, true, 0, 0.2f, at, go * walk).walk("left_arm", 0.15f, 0.3f, false, 1, -0.1f, age, walk).walk("right_arm", 0.15f, 0.3f, true, 1, 0.1f, age, walk).swing("tail", 0.15f, 0.3f, false, 1, 0, age, walk).look("head", s, 0.5f * walk);
        r.shift("head", curl, 0, 2, 5).turn("head", curl, 50, 0, 0).shift("tail", curl, 0, 0, -4).turn("tail", curl, -40, 0, 0);
        for (String n : new String[]{"left_arm", "right_arm", "left_leg", "right_leg"}) r.size(n, 1, 1 - curl * 0.85f, 1);
    }

    /** a: springs. */
    static void warphopper(Rig r, Rig.State s) {
        float age = s.ageInTicks;
        legs(r, s, 0.8f, "front_left right_hind", "front_right left_hind");
        r.look("head", s, 0.3f).flap("head", 0.157f, 0.035f, false, 0, 0, age, 1).flap("body", 0.157f, 0.04f, true, 0, 0, age, 1);
        r.walk("left_antenna", 0.157f, 0.14f, false, 0, 0, age, 1).walk("right_antenna", 0.157f, 0.14f, true, 0, 0, age, 1);
        r.turn("main", s.a, -14, 0, 0).turn("left_hind", s.a, 55, 0, 0).turn("right_hind", s.a, 55, 0, 0).turn("left_back", s.a, 60, 0, 0).turn("right_back", s.a, 60, 0, 0).turn("front_left", s.a, -42, 0, 0).turn("front_right", s.a, -42, 0, 0).turn("left_antenna", s.a, 45, 0, 0).turn("right_antenna", s.a, 45, 0, 0);
    }

    static void spectre(Rig r, Rig.State s) {
        float age = s.ageInTicks, fast = s.ridden ? 0.3f : 0.2f;
        r.swing("spine", fast, 0.03f, false, 0, 0, age, 1).swing("tail", fast, 0.42f, true, 3, 0, age, 1).flap("wing_left", fast, 0.51f, true, 7, 0, age, 1).flap("wing_right", fast, 0.51f, false, 7, 0, age, 1).walk("root", fast, 0.09f, true, 7.3f, 0, age, 1);
    }

    /** a: a lump, b: points, c: knows of nothing. */
    static void rootling(Rig r, Rig.State s) {
        float age = s.ageInTicks, up = 1 - s.a;
        legs(r, s, 1.1f, "left_leg", "right_leg");
        r.turn("body", up, 2 * Mth.sin(age * 0.11f), 0, 3 * Mth.sin(age * 0.07f)).flap("body", STEP, 0.14f * up, false, 0, 0, s.walkAnimationPos, gait(s));
        r.shift("body", s.a, 0, 9, 0).shift("body", s.b, 0, 2 + 2 * Mth.sin(age * 0.5f), 0).turn("body", s.b, 16, 0, 0).turn("body", s.c, 0, 24 * Mth.sin(age * 0.7f), 0);
        for (String l : new String[]{"left_leg", "right_leg"}) { r.size(l, 1, Math.max(0.01f, up), 1); r.shift(l, s.a, 0, 12, 0); }
        r.part("shut_eyes").visible = s.a > 0.4f || (age + s.bodyRot) % 90 < 4;
        r.part("mouth").visible = s.a < 0.4f;
    }

    /** a: both fists up, b: asleep. */
    static void guard(Rig r, Rig.State s) {
        float age = s.ageInTicks, awake = 1 - s.b;
        legs(r, s, 0.7f, "leftFoot", "rightFoot");
        r.walk("leftArm", STEP, 0.5f, true, 0, 0, s.walkAnimationPos, gait(s)).walk("rightArm", STEP, 0.5f, false, 0, 0, s.walkAnimationPos, gait(s)).look("head", s, 0.6f * awake);
        r.turn("chest", s.a, -14, 0, 0).turn("rightArm", s.a, -140, 0, 15).turn("leftArm", s.a, -140, 0, -15).turn("head", s.a, 20, 0, 0);
        r.turn("chest", s.d, 40, 0, 0).turn("rightArm", s.d, -50, 0, 0).turn("leftArm", s.d, -50, 0, 0);
        float breath = 2 * Mth.sin(age * 0.06f);
        r.shift("everything", s.b, 0, 7, 0).turn("pelvis", s.b, 25, 0, 0).turn("chest", s.b, 35 + breath, 0, 0).turn("rightArm", s.b, -45, 20, -20).turn("leftArm", s.b, -45, -20, 20).turn("head", s.b, 25 - breath, 0, 0);
        r.turn("everything", s.e, 0, 7 * Mth.sin(age * 1.9f), 5 * Mth.sin(age * 2.3f));
        float open = s.b > 0 ? 24 * s.b : 0;
        for (int i = 1; i < 5; i++) r.turn("petal" + i, open / 24, -24, 0, 0);
    }

    /** a: uncurled. */
    static void feeler(Rig r, Rig.State s) {
        float age = s.ageInTicks * 0.06f, curl = 40 - 31 * s.a;
        r.size("everything", 0.24f, 0.2f, 0.24f);
        for (int i = 1; i < 10; i++) r.turn("segment" + i, 1, (i < 2 ? 4 : curl * (0.5f + i * 0.08f)) + Mth.sin(age + i) * 4, 0, Mth.cos(age + i * 0.7f) * 5);
    }
}
