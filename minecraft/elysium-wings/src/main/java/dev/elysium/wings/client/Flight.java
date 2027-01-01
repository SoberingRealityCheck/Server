package dev.elysium.wings.client;

import dev.elysium.wings.ElysiumWings;
import dev.elysium.wings.Hover;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * How everyone's wings and body move, once a tick, worked out from how they really move, so others see the same. Only
 * the hovering itself is sent. Angles are radians: bank is positive to the right, lean is positive head first.
 */
public final class Flight {
    public static final RenderStateDataKey<Frame> KEY = RenderStateDataKey.create(() -> "elysium_wings:flight");
    /** Beats a second. Slow enough to see at 30 frames a second, which a real dragonfly's 30 would not be. */
    private static final float BEATS = 5.2F, HARDER = 1.6F;

    /**
     * hover and glide: how far into each, 0 to 1; with neither the wings are folded. beat: the phase of the front pair.
     * effort: 0 sinking, 0.5 holding still, 1 climbing. room: whether armour pushes the wings out from the back.
     */
    public record Frame(float hover, float glide, float beat, float effort, float bank, float lean, float trail, float sway, float bob, boolean room) {}

    private static final class Body {
        float hover, glide, beat, effort = 0.5F, bank, lean, trail, bankV, leanV;
        float hoverO, glideO, beatO, effortO, bankO, leanO, trailO;
        final float swayRate, swayAt;
        int unseen;

        Body(Avatar who) {
            RandomSource r = RandomSource.create(who.getUUID().getLeastSignificantBits());
            swayRate = 0.07F + r.nextFloat() * 0.03F;
            swayAt = r.nextFloat() * Mth.TWO_PI;
        }
    }

    private static final Map<Avatar, Body> SEEN = new HashMap<>();

    private Flight() {}

    public static boolean hovering(Avatar who) {
        // your own screen needn't wait for the server
        if (who instanceof LocalPlayer p) return p.getAbilities().flying && !p.isSpectator() && Hover.worn(p);
        return ((AttachmentTarget) who).getAttachedOrElse(ElysiumWings.HOVERING, false);
    }

    static void tick(Minecraft mc) {
        if (mc.level == null) SEEN.clear();
        if (mc.level == null || mc.isPaused()) return;
        for (Iterator<Map.Entry<Avatar, Body>> it = SEEN.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Avatar, Body> e = it.next();
            if (e.getKey().isRemoved() || e.getKey().level() != mc.level || ++e.getValue().unseen > 40) it.remove();
            else step(e.getKey(), e.getValue());
        }
    }

    private static void step(Avatar p, Body b) {
        b.hoverO = b.hover; b.glideO = b.glide; b.beatO = b.beat; b.effortO = b.effort;
        b.bankO = b.bank; b.leanO = b.lean; b.trailO = b.trail;
        boolean hovering = hovering(p), gliding = p.isFallFlying();
        b.hover = Mth.approach(b.hover, hovering ? 1 : 0, hovering ? 0.25F : 0.14F);
        b.glide = Mth.approach(b.glide, gliding ? 1 : 0, gliding ? 0.2F : 0.14F);

        float dx = (float) (p.getX() - p.xo), dy = (float) (p.getY() - p.yo), dz = (float) (p.getZ() - p.zo);
        if (dx * dx + dy * dy + dz * dz > 16) dx = dy = dz = 0;          // moved by a command or a gate
        float sin = Mth.sin(p.yBodyRot * Mth.DEG_TO_RAD), cos = Mth.cos(p.yBodyRot * Mth.DEG_TO_RAD);
        float ahead = dz * cos - dx * sin, right = -dx * cos - dz * sin;
        b.effort += (Mth.clamp(0.5F + dy * 1.5F + Math.abs(ahead) * 0.3F, 0, 1) - b.effort) * 0.25F;
        b.beat += Mth.TWO_PI * BEATS / 20 * Mth.lerp(b.effort, 0.75F, HARDER);
        if (b.beat > 1000 * Mth.TWO_PI) {
            b.beat -= 1000 * Mth.TWO_PI;
            b.beatO -= 1000 * Mth.TWO_PI;
        }
        // a soft spring: it goes a little past and settles, so starting and stopping have some weight
        b.leanV = (b.leanV + (Mth.clamp(ahead * 1.05F, -0.3F, 0.8F) - b.lean) * 0.1F) * 0.74F;
        b.bankV = (b.bankV + (Mth.clamp(right * 0.6F, -0.35F, 0.35F) - b.bank) * 0.1F) * 0.74F;
        b.lean += b.leanV;
        b.bank += b.bankV;
        b.trail += (Mth.clamp(ahead * 1.4F, 0, 1) - b.trail) * 0.15F;
    }

    public static Frame of(EntityRenderState state) { return ((FabricRenderState) state).getData(KEY); }

    /** Null without the wings on. */
    public static Frame read(Avatar who, float partial) {
        if (!Hover.worn(who)) return null;
        Body b = SEEN.computeIfAbsent(who, Body::new);
        b.unseen = 0;
        float hover = Mth.lerp(partial, b.hoverO, b.hover), age = who.tickCount + partial;
        float sway = Mth.sin(age * b.swayRate * 2 + b.swayAt), bob = Mth.sin(age * b.swayRate + b.swayAt) * 0.05F;
        boolean room = who instanceof Player && !who.getItemBySlot(EquipmentSlot.CHEST).isEmpty() && !who.getItemBySlot(EquipmentSlot.CHEST).is(ElysiumWings.WINGS);
        return new Frame(hover, Mth.lerp(partial, b.glideO, b.glide), Mth.lerp(partial, b.beatO, b.beat), Mth.lerp(partial, b.effortO, b.effort),
                Mth.lerp(partial, b.bankO, b.bank) * hover, Mth.lerp(partial, b.leanO, b.lean) * hover, Mth.lerp(partial, b.trailO, b.trail), sway, bob * hover, room);
    }
}
