package dev.elysium.thermal.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.phys.Vec3;

/**
 * Prototype: dive and swoop for Reliable Gliders. Look down to trade height for speed, level out to keep it,
 * look up to trade it back. Drag takes a cut of every trade, so no sequence of moves gains height.
 *
 * Player movement belongs to the client, so this is all here; a server only sees the positions.
 * Settings: config/elysium_glide.json. Speeds are blocks per tick (x20 for blocks per second).
 */
public final class Glide {
    public static final class Settings {
        public boolean enabled = true;
        public double gravity = 0.04;
        public double drag = 0.01;
        /** 0 = follow Reliable Gliders' horizontal_speed, which the server sends to every player. */
        public double cruise = 0;
        /** Fastest dive, as a multiple of cruise. */
        public double topRatio = 2.2;
        public double sink = 0.05;
        /** The carbon fiber glider, as multiples of the plain one: level speed, then dive and climb acceleration. */
        public double carbonSpeed = 2.0;
        public double carbonDive = 1.6;
        /** Degrees of view tilt ignored before a glide starts to dive or climb. */
        public double deadZone = 12, carbonDeadZone = 6;
        /** How many more glides start with the how-to line above the hotbar. */
        public int hintsLeft = 3;
    }

    private static Settings settings = new Settings();
    private static double cruise = 0.2, topSpeed = 0.44;
    private static Method gliding, updraft, configGet, gliderStack;
    private static java.lang.reflect.Field speedField;
    private static boolean active;
    private static double speed;
    private static float heading;
    private static Wind wind;
    private static boolean bumped;

    static void load() {
        Path file = FabricLoader.getInstance().getConfigDir().resolve("elysium_glide.json");
        Gson gson = new GsonBuilder().setPrettyPrinting().create();
        try {
            if (Files.exists(file)) {
                Settings read = gson.fromJson(Files.readString(file), Settings.class);
                if (read != null) settings = read;
            } else {
                Files.writeString(file, gson.toJson(settings));
            }
        } catch (IOException | RuntimeException e) {
            System.err.println("[elysium_thermal] bad elysium_glide.json, using defaults: " + e);
        }
        try {
            gliding = Class.forName("com.evandev.reliable_gliders.api.GlidingState").getMethod("wasGliding", Player.class);
            gliderStack = Class.forName("com.evandev.reliable_gliders.api.GlidingState").getMethod("getGliderStack", Player.class);
            updraft = Class.forName("com.evandev.reliable_gliders.item.GliderItem").getMethod("hasUpdraft", Player.class);
            Class<?> config = Class.forName("com.evandev.reliable_gliders.config.ModConfig");
            configGet = config.getMethod("get");
            speedField = config.getField("horizontalSpeed");
        } catch (ReflectiveOperationException e) {
            gliding = null;
        }
    }

    static boolean enabled() {
        return settings.enabled && gliding != null;
    }

    /** Level-flight speed in blocks per tick, from the glider settings the server sends. */
    static double cruise() {
        return settings.cruise > 0 ? settings.cruise : gliding == null ? 0.2 : 0.198 * gliderSpeed();
    }

    private static void save() {
        try {
            Files.writeString(FabricLoader.getInstance().getConfigDir().resolve("elysium_glide.json"),
                    new GsonBuilder().setPrettyPrinting().create().toJson(settings));
        } catch (IOException e) {
            System.err.println("[elysium_thermal] could not save elysium_glide.json: " + e);
        }
    }

    /** Flying into a wall at speed: a soft thump and a puff, no damage. */
    private static void bump(LocalPlayer p) {
        var r = p.getRandom();
        p.playSound(SoundEvents.PLAYER_SMALL_FALL, 0.8F, 0.6F + r.nextFloat() * 0.2F);
        p.playSound(SoundEvents.WOOL_HIT, 1.0F, 0.5F + r.nextFloat() * 0.2F);
        Vec3 ahead = p.getLookAngle();
        for (int i = 0; i < 6 + r.nextInt(5); i++) {
            p.level().addParticle(ParticleTypes.POOF, p.getX() + ahead.x * 0.5 + r.nextGaussian() * 0.25,
                    p.getY() + 1 + r.nextGaussian() * 0.35, p.getZ() + ahead.z * 0.5 + r.nextGaussian() * 0.25, 0, 0.02, 0);
        }
    }

    private static boolean ask(Method m, Player p) {
        try {
            return (boolean) m.invoke(null, p);
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }

    /** How far past cruise the player is, 0 to 1. Drives the wind and the view. */
    public static float rush() {
        if (!active) return 0;
        return (float) Mth.clamp((speed - cruise) / (topSpeed - cruise), 0, 1);
    }

    /** The upgraded glider is the same item with a mark that elysium-gear's smithing recipe puts on it. */
    private static boolean isCarbon(Player p) {
        try {
            ItemStack stack = (ItemStack) gliderStack.invoke(null, p);
            CustomData data = stack.get(DataComponents.CUSTOM_DATA);
            return data != null && data.copyTag().getBooleanOr("elysium_carbon", false);
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }

    private static double gliderSpeed() {
        try {
            Object config = configGet.invoke(null);
            return (double) speedField.get(config);
        } catch (ReflectiveOperationException e) {
            return 1.0;
        }
    }

    static void tick(Minecraft client) {
        LocalPlayer p = client.player;
        if (!settings.enabled || gliding == null || !ask(gliding, p) || p.onGround() || p.isPassenger()) {
            active = false;
            return;
        }
        // air control adds its own push on top of ours each tick (about 0.02 times horizontal_speed)
        cruise = settings.cruise > 0 ? settings.cruise : 0.198 * gliderSpeed();
        boolean carbon = isCarbon(p);
        // the push doesn't grow with the upgrade, so add back the share of it the multiplier would miss
        if (carbon) cruise = cruise * settings.carbonSpeed + (settings.carbonSpeed - 1) * 0.02 * gliderSpeed();
        double gravity = settings.gravity * (carbon ? settings.carbonDive : 1);
        double deadZone = carbon ? settings.carbonDeadZone : settings.deadZone;
        topSpeed = cruise * Math.max(1.1, settings.topRatio);
        // recovery below cruise is paid by the sink; keep it under that, or slow flight would make free energy
        double recovery = Math.min(0.03, 3.2 * gravity * settings.sink / (cruise * cruise));
        Vec3 v = p.getDeltaMovement();
        if (!active) {
            active = true;
            speed = v.horizontalDistance();
            heading = p.getYRot();
            wind = new Wind(p);
            client.getSoundManager().play(wind);
            bumped = false;
            if (settings.hintsLeft > 0) {
                settings.hintsLeft--;
                save();
                p.sendOverlayMessage(Component.translatable("hint.elysium_thermal.glide"));
            }
        }
        if (p.horizontalCollision) {
            if (!bumped && speed > cruise * 1.2) bump(p);
            bumped = true;
            speed = Math.min(speed, 0.1);
        } else if (speed > cruise * 0.8) {
            bumped = false;
        }
        heading += Mth.wrapDegrees(p.getYRot() - heading) * (carbon ? 0.35F : 0.25F);

        // the path follows the view: a small dead zone, so looking at the ground ahead stays level
        double pitch = p.getXRot();
        double climb = Math.toRadians(pitch > deadZone ? -Math.min(pitch - deadZone, 60)
                : pitch < -deadZone ? Math.min(-pitch - deadZone, 30) : 0);
        if (climb > 0) climb *= Mth.clamp((speed - cruise * 0.9) / (cruise * 0.5), 0, 1);
        // in rising air the view is free: looking down at the thing you threw must not dive you out of it
        boolean rising = ask(updraft, p);
        if (rising) climb = 0;

        boolean steering = p.input.keyPresses.forward() || climb < 0;
        double target = steering ? cruise : 0;
        speed -= gravity * Math.sin(climb);
        // above cruise, drag bleeds speed off; below it, the sink pays for picking it back up
        speed += (target - speed) * (speed > target ? settings.drag : recovery);
        speed = Mth.clamp(speed, 0, topSpeed);

        double vy = speed * Math.sin(climb) - settings.sink;
        double horizontal = speed * Math.cos(climb);
        if (rising) vy = Math.max(v.y, vy);
        double rad = Math.toRadians(heading);
        p.setDeltaMovement(-Math.sin(rad) * horizontal, vy, Math.cos(rad) * horizontal);
    }

    /** A second wind layer over the glider's own, heard only above cruise. */
    private static final class Wind extends AbstractTickableSoundInstance {
        private final LocalPlayer player;

        Wind(LocalPlayer player) {
            super(SoundEvents.ELYTRA_FLYING, SoundSource.PLAYERS, SoundInstance.createUnseededRandom());
            this.player = player;
            this.looping = true;
            this.delay = 0;
            this.volume = 0.01F;
        }

        @Override
        public void tick() {
            if (player.isRemoved() || !active || wind != this) {
                stop();
                return;
            }
            x = player.getX();
            y = player.getY();
            z = player.getZ();
            volume = 0.01F + 0.7F * rush();
            pitch = 0.9F + 0.5F * rush();
        }
    }
}
