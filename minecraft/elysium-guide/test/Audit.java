package dev.elysium.guide;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Puts every creature, every plant block and every plant of the region in front of the spyglass, one after another, and names
 * those it doesn't see or that have no page. Run through elysium-moments' test: run.py ... --with Audit.java, and in the script
 * "call dev.elysium.guide.Audit creatures|blocks|regions", or "bird worldalive:robin". Stand well above the ground first.
 */
public final class Audit {
    private static final int AWAY = 8;

    public static String run(ServerPlayer player, String what) {
        return switch (what) {
            case "creatures" -> creatures(player);
            case "blocks" -> blocks(player);
            case "regions" -> regions(player);
            case "bird none" -> { following = null; yield "stopped following"; }
            default -> { if (what.startsWith("bird ")) { release(what.substring(5)); yield "released " + what.substring(5); } throw new IllegalArgumentException(what); }
        };
    }

    // ---- World Alive's birds, on the client

    private static volatile net.minecraft.client.particle.Particle following;
    private static boolean listening;

    /** Lets one of World Alive's birds go ahead of the player, and keeps the crosshair on it. */
    private static void release(String species) {
        var mc = net.minecraft.client.Minecraft.getInstance();
        mc.execute(() -> {
            try {
                Class<?> all = Class.forName("pigcart.cosycritters.particle.BirdSpeciesManager"), kind = Class.forName("pigcart.cosycritters.particle.BirdSpecies");
                for (Object s : (java.util.Collection<?>) all.getMethod("getAll").invoke(null)) {
                    if (!String.valueOf(kind.getField("id").get(s)).equals(species)) continue;
                    Vec3 at = mc.player.getEyePosition().add(mc.player.getViewVector(1).multiply(1, 0, 1).normalize().scale(10));
                    var make = Class.forName("pigcart.cosycritters.particle.BirdParticle").getConstructor(net.minecraft.client.multiplayer.ClientLevel.class, double.class, double.class, double.class, kind);
                    following = (net.minecraft.client.particle.Particle) make.newInstance(mc.level, at.x, at.y + 1, at.z, s);
                    mc.particleEngine.add(following);
                }
            } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
            if (listening) return;
            listening = true;
            net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.START_CLIENT_TICK.register(c -> {
                if (following == null || c.player == null) return;
                if (!following.isAlive()) { System.out.println("[stage] the bird is gone"); following = null; return; }
                Vec3 to = following.getBoundingBox().getCenter().subtract(c.player.getEyePosition());
                c.player.setYRot((float) Math.toDegrees(Math.atan2(to.z, to.x)) - 90);
                c.player.setXRot((float) -Math.toDegrees(Math.atan2(to.y, to.horizontalDistance())));
            });
        });
    }

    private static Progress blank() { return new Progress("audit", Map.of(), List.of(), Map.of()); }

    private static Spyglass.Sighting look(ServerPlayer player, Progress progress) { return Spyglass.look(player, progress, null, null); }

    private static BlockPos ahead(ServerPlayer player) {
        player.setYRot(0);
        player.setXRot(0);
        player.setYHeadRot(0);
        return BlockPos.containing(player.getEyePosition().add(0, 0, AWAY));
    }

    private static String creatures(ServerPlayer player) {
        ServerLevel level = (ServerLevel) player.level();
        BlockPos at = ahead(player);
        Set<String> unseen = new TreeSet<>(), textless = new TreeSet<>(), wrong = new TreeSet<>();
        int n = 0;
        for (var type : BuiltInRegistries.ENTITY_TYPE) {
            String id = BuiltInRegistries.ENTITY_TYPE.getKey(type).toString();
            Entity e = null;
            try {
                e = type.create(level, EntitySpawnReason.COMMAND);
                if (!(e instanceof Mob mob) || Guide.unseen(id)) continue;
                n++;
                mob.setNoAi(true);
                e.setPos(at.getX() + 0.5, player.getEyeY() - e.getBbHeight() / 2, at.getZ() + e.getBbWidth() / 2);
                level.addFreshEntity(e);
                Spyglass.Sighting s = look(player, blank());
                if (s == null) unseen.add(id);
                else if (s.entity() != e.getId()) wrong.add(id + " as " + s.species().id());
                else if (s.species().text().isEmpty()) textless.add(id);
            } catch (RuntimeException x) {
                wrong.add(id + " " + x);
            } finally {
                if (e != null) e.discard();
            }
        }
        return n + " creatures. Not seen: " + unseen + ". Without text: " + textless + ". Other trouble: " + wrong;
    }

    private static String blocks(ServerPlayer player) {
        ServerLevel level = (ServerLevel) player.level();
        BlockPos at = ahead(player);
        Set<String> textless = new TreeSet<>(), other = new TreeSet<>();
        int n = 0, seen = 0;
        for (Block b : BuiltInRegistries.BLOCK) {
            if (b instanceof net.minecraft.world.level.block.EntityBlock) continue;      // machines and chests, not plants
            level.setBlock(at, b.defaultBlockState(), 2 | 16);
            Spyglass.Sighting s = b == Blocks.AIR ? null : look(player, blank());
            n++;
            if (s == null) {
                if (b.getClass().getSimpleName().matches(".*(Flower|Plant|Crop|Bush|Vine|Mushroom|Fungus|Moss|Kelp|Coral|Lily|Cactus|Roots|Sprouts|Petals|Fern|Sapling).*")) other.add(id(b) + "/" + b.getClass().getSimpleName());
                continue;
            }
            seen++;
            if (s.species().text().isEmpty()) textless.add(id(b));
        }
        level.setBlock(at, Blocks.AIR.defaultBlockState(), 2 | 16);
        return seen + " of " + n + " blocks are seen as plants. Without text: " + textless + ". Plant-like but not seen: " + other;
    }

    /** Every chapter's plants, each chapter standing in for the one of the land below. */
    private static String regions(ServerPlayer player) {
        BlockPos at = ahead(player);
        int eco = Regions.at(player.level(), at.getX(), at.getZ());
        Guide.Chapter own = Guide.CHAPTERS.get(eco);
        List<String> trouble = new ArrayList<>();
        int plants = 0;
        try {
            var cache = Guide.class.getDeclaredField("PLANT_BLOCKS");
            cache.setAccessible(true);
            for (Guide.Chapter c : List.copyOf(Guide.CHAPTERS.values())) {
                Guide.CHAPTERS.put(eco, new Guide.Chapter(eco, c.title(), c.text(), c.species()));
                ((Map<?, ?>) cache.get(null)).remove(eco);
                String out = region(player, eco);
                if (!out.isEmpty()) trouble.add(c.eco() + " " + out);
                plants += (int) c.species().stream().filter(s -> !s.animal()).count();
            }
            Guide.CHAPTERS.put(eco, own);
            ((Map<?, ?>) cache.get(null)).remove(eco);
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
        return plants + " plants in " + Guide.CHAPTERS.size() + " chapters. Trouble: " + trouble;
    }

    /** Builds a sample of each of the chapter's plants, and looks at it again and again until nothing new comes of it. */
    private static String region(ServerPlayer player, int eco) {
        ServerLevel level = (ServerLevel) player.level();
        BlockPos at = ahead(player);
        Guide.Chapter c = Guide.CHAPTERS.get(eco);
        Map<String, Integer> known = new HashMap<>();
        Set<String> missed = new TreeSet<>(), textless = new HashSet<>();
        List<Guide.Species> plants = c.species().stream().filter(s -> !s.animal()).toList();
        for (Guide.Species s : plants) {
            Map<BlockPos, String> sample = new HashMap<>();
            List<String> wood = new ArrayList<>(s.wood()), leaves = new ArrayList<>(s.leaves()), blocks = new ArrayList<>(s.blocks());
            if (!leaves.isEmpty() || !wood.isEmpty()) {
                for (int i = 0; i < leaves.size(); i++) sample.put(at.offset(i, 0, 0), leaves.get(i));
                for (int i = 0; i < wood.size(); i++) sample.put(at.offset(i, leaves.isEmpty() ? 0 : -1, 0), wood.get(i));
            } else for (int i = 0; i < blocks.size(); i++) sample.put(at.offset(i, 0, 0), blocks.get(i));
            sample.forEach((p, b) -> level.setBlock(p, state(b), 2 | 16));
            for (int i = 0; i < plants.size() && !known.containsKey(s.id()); i++) {
                Spyglass.Sighting seen = look(player, new Progress("audit", known, List.of(), Map.of()));
                if (seen == null || known.containsKey(seen.species().id())) break;
                known.put(seen.species().id(), eco);
            }
            if (!known.containsKey(s.id())) missed.add(s.id());
            if (s.text().isEmpty()) textless.add(s.id());
            sample.keySet().forEach(p -> level.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16));
        }
        return missed.isEmpty() && textless.isEmpty() ? "" : "not seen: " + missed + " without text: " + textless;
    }

    private static BlockState state(String id) { return BuiltInRegistries.BLOCK.getValue(Identifier.parse(id)).defaultBlockState(); }

    private static String id(Block b) { return BuiltInRegistries.BLOCK.getKey(b).toString(); }

    private Audit() {}
}
