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
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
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
        /** In rising air: how fast the movement keys drift you, and how much of its old speed goes each tick. */
        public double updraftDrift = 0.12, updraftBrake = 0.18;
        /** How much of the speed above top speed drains each tick, on top of ordinary drag. */
        public double overDrag = 0.025;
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
    private static boolean caught;
    private static final TagKey<Block> VENTS = TagKey.create(Registries.BLOCK,
            Identifier.fromNamespaceAndPath("elysium_thermal", "updraft_vents"));
    private static double leftRising;
    /** Sideways speed we set last tick, and upward speed thrown in from outside that is still being spent. */
    private static double leftFlat, zoom;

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
            // slung into the air: fly on the way you are already going, and keep the climb
            heading = speed > cruise ? yawOf(v) : p.getYRot();
            zoom = Math.max(v.y, 0);
            leftFlat = speed;
            wind = new Wind(p);
            client.getSoundManager().play(wind);
            bumped = false;
            caught = false;
            leftRising = v.y;
            if (settings.hintsLeft > 0) {
                settings.hintsLeft--;
                save();
                p.sendOverlayMessage(Component.translatable("hint.elysium_thermal.glide"));
            }
        }
        // anything that moved us faster than we left ourselves (grapple, blast, knock) is kept, not overwritten
        double flat = v.horizontalDistance();
        if (flat > leftFlat + 0.07 && flat > speed) {
            speed = flat;
            heading = yawOf(v);
        }
        if (v.y > 0.1 && v.y > leftRising + 0.1) zoom = v.y;
        if (p.verticalCollision) zoom = 0;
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
        if (inRisingAir(p, v.y)) {
            hang(p, v, carbon);
            return;
        }

        boolean steering = p.input.keyPresses.forward() || climb < 0;
        double target = steering ? cruise : 0;
        speed -= gravity * Math.sin(climb);
        // above cruise, drag bleeds speed off; below it, the sink pays for picking it back up
        speed += (target - speed) * (speed > target ? settings.drag : recovery);
        // top speed is where the glider settles, not a wall: anything above it drains away
        if (speed > topSpeed) speed = Math.max(topSpeed, speed - (speed - topSpeed) * settings.overDrag);
        speed = Math.max(speed, 0);

        double vy = speed * Math.sin(climb) - settings.sink;
        double horizontal = speed * Math.cos(climb);
        if (zoom > 0) {
            // ballistic until gravity and drag have used it up; diving spends it sooner
            zoom = zoom * 0.98 - settings.gravity - (climb < 0 ? 0.1 : 0);
            if (zoom > vy) vy = zoom;
            else zoom = 0;
        }
        leftRising = vy;
        leftFlat = horizontal;
        double rad = Math.toRadians(heading);
        p.setDeltaMovement(-Math.sin(rad) * horizontal, vy, Math.cos(rad) * horizontal);
    }

    /**
     * The one rule for every updraft. You are caught when the glider mod counts the air as rising (cores, fire,
     * lava), or when something has pushed you upward since the last tick, which covers vents and whatever else
     * throws air without telling anyone. You stay caught for as long as you are still going up, so normal gliding
     * comes back at the top.
     */
    private static boolean inRisingAir(LocalPlayer p, double vy) {
        // a push counts only over a vent, so a grapple or a blast is momentum and not an updraft
        boolean pushed = vy > 0.02 && vy > leftRising + 0.03 && overVent(p);
        caught = caught ? vy > 0.03 : pushed || ask(updraft, p) && vy > -0.06;
        return caught;
    }

    /** A vent's draught is wider than its block, so look under the player and a little to each side. */
    private static boolean overVent(LocalPlayer p) {
        var box = p.getBoundingBox().inflate(0.5, 0, 0.5);
        for (var at : BlockPos.betweenClosed(Mth.floor(box.minX), p.getBlockY() - 50, Mth.floor(box.minZ),
                Mth.floor(box.maxX), p.getBlockY(), Mth.floor(box.maxZ))) {
            if (p.level().getBlockState(at).is(VENTS)) return true;
        }
        return false;
    }

    private static float yawOf(Vec3 v) {
        return (float) Math.toDegrees(Math.atan2(-v.x, v.z));
    }

    /** Held in the updraft: forward speed bleeds away, you go nearly straight up, and the keys drift you. */
    private static void hang(LocalPlayer p, Vec3 v, boolean carbon) {
        var keys = p.input.keyPresses;
        double ahead = (keys.forward() ? 1 : 0) - (keys.backward() ? 1 : 0);
        double right = (keys.right() ? 1 : 0) - (keys.left() ? 1 : 0);
        double rad = Math.toRadians(p.getYRot());
        Vec3 want = new Vec3(-Math.sin(rad) * ahead - Math.cos(rad) * right, 0,
                Math.cos(rad) * ahead - Math.sin(rad) * right);
        if (want.lengthSqr() > 0) want = want.normalize().scale(settings.updraftDrift * (carbon ? 1.5 : 1));
        Vec3 flat = new Vec3(v.x, 0, v.z).lerp(want, settings.updraftBrake);
        // carried on into the glide that follows
        speed = flat.horizontalDistance();
        heading = p.getYRot();
        double up = Math.max(v.y, -settings.sink);
        leftRising = up;
        leftFlat = flat.horizontalDistance();
        zoom = 0;
        p.setDeltaMovement(flat.x, up, flat.z);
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
