package dev.elysium.moments;

import dev.elysium.guide.Study;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/**
 * Rare things worth being there for: real behaviour of real animals, in the place, season and hour it belongs to. Nothing here
 * runs or exists unless a player is near, and nothing is kept in the save. It needs the 1:1 world, which knows its ecoregions.
 */
public final class ElysiumMoments implements ModInitializer {
    public static final String ID = "elysium_moments";
    public static EntityType<Elk> ELK;
    public static EntityType<Pronghorn> PRONGHORN;
    public static EntityType<Crane> CRANE;
    public static EntityType<CraneFlock> CRANE_FLOCK;

    public static Identifier id(String path) { return Identifier.fromNamespaceAndPath(ID, path); }

    private static <T extends Entity> EntityType<T> add(String name, EntityType.Builder<T> b) {
        var key = ResourceKey.create(Registries.ENTITY_TYPE, id(name));
        return Registry.register(BuiltInRegistries.ENTITY_TYPE, key, b.noSave().build(key));
    }

    @Override
    public void onInitialize() {
        // MISC: they are placed, not spawned, so they take no room in the animal cap and never despawn on their own.
        ELK = add("elk", EntityType.Builder.of(Elk::new, MobCategory.MISC).sized(1.3f, 1.9f).eyeHeight(1.85f).clientTrackingRange(16));
        PRONGHORN = add("pronghorn", EntityType.Builder.of(Pronghorn::new, MobCategory.MISC).sized(0.8f, 1.15f).eyeHeight(1.15f).clientTrackingRange(14).updateInterval(2));
        CRANE = add("crane", EntityType.Builder.of(Crane::new, MobCategory.MISC).sized(0.55f, 1.3f).eyeHeight(1.25f).clientTrackingRange(12));
        CRANE_FLOCK = add("crane_flock", EntityType.Builder.<CraneFlock>of(CraneFlock::new, MobCategory.MISC).sized(34, 6).eyeHeight(2).clientTrackingRange(26).updateInterval(4).fireImmune());
        FabricDefaultAttributeRegistry.register(ELK, Elk.attributes());
        FabricDefaultAttributeRegistry.register(PRONGHORN, Pronghorn.attributes());
        FabricDefaultAttributeRegistry.register(CRANE, Crane.attributes());
        Sounds.register();

        // The Field Guide: which page each belongs on. The scenes themselves are extras and complete nothing.
        Study.alias(ELK, "elysium_fauna:deer/elk", "naturalist:deer");
        Study.alias(PRONGHORN, "elysium_moments:pronghorn", "elysium_moments:pronghorn");
        Study.alias(CRANE, "elysium_moments:crane", "elysium_moments:crane");
        Study.alias(CRANE_FLOCK, "elysium_moments:crane", "elysium_moments:crane");

        ServerTickEvents.END_LEVEL_TICK.register(level -> {
            if (level.dimension() != Level.OVERWORLD) return;
            Stags.tick(level);
            Herd.tick(level);
            Roosts.tick(level);
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> { Stags.clear(); Herd.clear(); Roosts.clear(); });
        CommandRegistrationCallback.EVENT.register((dispatcher, ctx, env) -> dispatcher.register(Commands.literal("moment")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.literal("elk").executes(c -> elk(c.getSource(), false)))
                .then(Commands.literal("rivals").executes(c -> elk(c.getSource(), true)))
                .then(Commands.literal("pronghorn").executes(c -> herd(c.getSource())))
                .then(Commands.literal("cranes").executes(c -> flock(c.getSource(), false))
                        .then(Commands.literal("landing").executes(c -> flock(c.getSource(), true)))
                        .then(Commands.literal("roost").executes(c -> roost(c.getSource())))
                        .then(Commands.literal("feeding").executes(c -> feeding(c.getSource()))))
                .then(Commands.literal("drift").executes(c -> drift(c.getSource())))
                .then(Commands.literal("startle").executes(c -> startle(c.getSource())))));
    }

    // ---- /moment: stages one ahead of whoever asks, whatever the season, for a look at it

    private static Vec3 ahead(CommandSourceStack s, double far) {
        return s.getPosition().add(Vec3.directionFromRotation(0, s.getRotation().y).scale(far));
    }

    private static int say(CommandSourceStack s, String text, int n) {
        if (n == 0) s.sendFailure(Component.literal("No room for that here"));
        else s.sendSuccess(() -> Component.literal(text), true);
        return n;
    }

    private static int elk(CommandSourceStack s, boolean rivals) {
        Vec3 at = ahead(s, 32);
        Elk bull = Stags.stand(s.getLevel(), (int) at.x, (int) at.z, 8);
        if (bull != null && rivals) {
            Elk other = Stags.stand(s.getLevel(), (int) at.x + 9, (int) at.z + 4, 8);
            if (other != null) bull.meet(other);
        }
        return say(s, rivals ? "Two bull elk" : "A bull elk", bull == null ? 0 : 1);
    }

    private static int herd(CommandSourceStack s) {
        Vec3 at = ahead(s, 62);
        RandomSource r = s.getLevel().getRandom();
        Herd h = null;
        for (int i = 0; i < 12 && h == null; i++) h = Herd.place(s.getLevel(), (int) at.x + r.nextInt(1 + i * 4) - i * 2, (int) at.z + r.nextInt(1 + i * 4) - i * 2, 14 + r.nextInt(18), false);
        int size = h == null ? 0 : h.size();
        return say(s, "A herd of " + size + " pronghorn", size);
    }

    private static int flock(CommandSourceStack s, boolean landing) {
        ServerLevel level = s.getLevel();
        Vec3 at = ahead(s, 60);
        BlockPos p = Country.top(level, (int) at.x, (int) at.z, Double.isNaN(Country.height(level, (int) at.x, (int) at.z)) ? at.y : Country.height(level, (int) at.x, (int) at.z));
        return say(s, "A flock of cranes", p == null || CraneFlock.place(level, p, 220 + level.getRandom().nextInt(200), landing) == null ? 0 : 1);
    }

    /** Goes to where they really sleep, in the weeks they are here. */
    private static int roost(CommandSourceStack s) {
        BlockPos at = Roosts.nearest(s.getLevel(), s.getPosition());
        if (at == null) { s.sendFailure(Component.literal("No cranes sleep near here in these weeks")); return 0; }
        if (s.getEntity() != null) s.getEntity().teleportTo(at.getX() + 70, at.getY() + 25, at.getZ());
        return say(s, "Cranes sleep at " + at.toShortString(), 1);
    }

    private static int feeding(CommandSourceStack s) {
        Vec3 at = ahead(s, 24);
        return say(s, "Cranes feeding", Roosts.group(s.getLevel(), (int) at.x, (int) at.z, 6, false));
    }

    /** Has roosting cranes leave the way they do on most mornings. */
    private static int drift(CommandSourceStack s) {
        int n = 0;
        for (CraneFlock f : s.getLevel().getEntitiesOfClass(CraneFlock.class, AABB.ofSize(s.getPosition(), 400, 200, 400))) { f.drift(60); n++; }
        return say(s, "They go a few at a time", n);
    }

    /** Sets off whatever is standing about. */
    private static int startle(CommandSourceStack s) {
        int n = 0;
        AABB near = AABB.ofSize(s.getPosition(), 400, 200, 400);
        for (CraneFlock f : s.getLevel().getEntitiesOfClass(CraneFlock.class, near)) { f.leave(); n++; }
        for (Crane c : s.getLevel().getEntitiesOfClass(Crane.class, near)) { c.flush(s.getPosition()); n++; }
        for (Pronghorn p : s.getLevel().getEntitiesOfClass(Pronghorn.class, near)) if (p.herd != null) { p.herd.startle(s.getPosition(), 16); n++; }
        for (Elk e : s.getLevel().getEntitiesOfClass(Elk.class, near)) { e.bugle(); n++; }
        return say(s, "Startled " + n, n);
    }
}
