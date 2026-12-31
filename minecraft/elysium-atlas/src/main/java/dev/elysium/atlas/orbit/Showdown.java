package dev.elysium.atlas.orbit;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

/**
 * The station's last stand: what the old world's machines throw at whoever climbs it. Each fighting hall has three
 * waves, and the last of the upper hall is the showdown. The machines come from their own mods
 * (elysium-sentry, elysium-robots, elysium-robots-next); without one of them a vanilla stand-in fights in its place.
 */
final class Showdown {
    /** A machine, where in the hall it appears (a share of the radius) and how many, for one player and per extra. */
    private record Squad(Kind kind, double out, int many, double perExtra) {}

    private enum Kind {
        DRONE("elysium_sentry:drone", EntityTypes.SKELETON),
        SENTINEL("elysium_robots:sentinel", EntityTypes.STRAY),
        WALKER("elysium_robots:walker", EntityTypes.RAVAGER),
        MITE("elysium_robots:mite", EntityTypes.SILVERFISH),
        LINEMAN("elysium_robots:lineman", EntityTypes.SPIDER);

        final Identifier id;
        final EntityType<? extends Mob> standIn;

        Kind(String id, EntityType<? extends Mob> standIn) {
            this.id = Identifier.parse(id);
            this.standIn = standIn;
        }

        @SuppressWarnings("unchecked")
        EntityType<? extends Mob> type() {
            return BuiltInRegistries.ENTITY_TYPE.getOptional(id).<EntityType<? extends Mob>>map(t -> (EntityType<? extends Mob>) t).orElse(standIn);
        }
    }

    private static Squad squad(Kind kind, double out, int many, double perExtra) { return new Squad(kind, out, many, perExtra); }

    /** By hall from the lowest, then by wave. */
    private static final List<List<List<Squad>>> HALLS = List.of(
            List.of(    // departures: the gate line
                    List.of(squad(Kind.DRONE, 0.5, 3, 1)),
                    List.of(squad(Kind.SENTINEL, 0.8, 3, 0.5), squad(Kind.DRONE, 0.4, 2, 0.5)),
                    List.of(squad(Kind.WALKER, 0.5, 1, 0.5), squad(Kind.MITE, 0.6, 2, 0.5), squad(Kind.DRONE, 0.4, 2, 0.5))),
            List.of(    // the draw: the works that fed on the captive, and everything guarding them
                    List.of(squad(Kind.SENTINEL, 0.8, 3, 0.5), squad(Kind.LINEMAN, 0.38, 1, 0.5), squad(Kind.DRONE, 0.5, 1, 1)),
                    List.of(squad(Kind.WALKER, 0.5, 2, 0.5), squad(Kind.MITE, 0.6, 2, 0.5)),
                    List.of(squad(Kind.WALKER, 0.55, 2, 0.5), squad(Kind.SENTINEL, 0.82, 3, 0.5), squad(Kind.LINEMAN, 0.38, 2, 0.5),
                            squad(Kind.DRONE, 0.4, 1, 1), squad(Kind.MITE, 0.3, 3, 0.5))));

    static int waves(int hall) { return HALLS.get(hall).size(); }

    /** Sends one wave into the hall whose floor the vent at {@code vent} stands on. */
    static List<Mob> send(ServerLevel level, BlockPos vent, int hall, int wave, List<Player> players) {
        RandomSource r = level.getRandom();
        int radius = StationGen.hallRadius(hall), extra = players.size() - 1;
        boolean showdown = hall == HALLS.size() - 1 && wave == HALLS.get(hall).size() - 1;
        List<Mob> sent = new ArrayList<>();
        for (Squad squad : HALLS.get(hall).get(wave)) {
            EntityType<? extends Mob> type = squad.kind.type();
            int many = squad.many + (int) Math.ceil(squad.perExtra * extra) + (squad.kind == Kind.DRONE ? r.nextInt(2) : 0);
            double turn = r.nextDouble() * Math.PI * 2;
            for (int i = 0; i < many; i++) {
                BlockPos at = stand(level, vent, type, turn + i * Math.PI * 2 / many, squad.out * radius, radius - 3, players);
                if (at == null) continue;
                // from a "trial spawner" a drone knows it is in a room: low, close and short bursts
                Mob foe = type.spawn(level, at, EntitySpawnReason.TRIAL_SPAWNER);
                if (foe == null) continue;
                foe.addTag(LiftVent.FOE);
                foe.setPersistenceRequired();
                raise(foe, Attributes.FOLLOW_RANGE, 2.0 * radius);
                if (showdown && squad.kind == Kind.WALKER) {
                    raise(foe, Attributes.MAX_HEALTH, foe.getMaxHealth() * 1.5);
                    foe.setHealth(foe.getMaxHealth());
                }
                sent.add(foe);
            }
        }
        return sent;
    }

    private static void raise(Mob foe, net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> what, double to) {
        AttributeInstance a = foe.getAttribute(what);
        if (a != null && a.getBaseValue() < to) a.setBaseValue(to);
    }

    /** A clear spot on the hall's floor near the bearing and distance asked for, away from the players. */
    private static BlockPos stand(ServerLevel level, BlockPos vent, EntityType<?> type, double bearing, double out, int wall, List<Player> players) {
        RandomSource r = level.getRandom();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int tries = 0; tries < 200; tries++) {
            // further from what was asked for the longer it takes
            double slack = tries / 40.0, a = bearing + (r.nextDouble() - 0.5) * (0.3 + slack), d = Math.min(wall, out + (r.nextDouble() - 0.5) * (4 + 8 * slack));
            p.set((int) Math.round(d * Math.cos(a)), vent.getY(), (int) Math.round(d * Math.sin(a)));
            for (int dy = 0; dy <= 2; dy++, p.move(0, 1, 0)) {
                if (level.getBlockState(p.below()).isAir()) continue;
                AABB box = type.getDimensions().makeBoundingBox(p.getX() + 0.5, p.getY(), p.getZ() + 0.5);
                if (!level.noCollision(box.inflate(0.2, 0, 0.2))) continue;
                BlockPos at = p.immutable();
                if (players.stream().anyMatch(q -> q.blockPosition().distSqr(at) < 144)) break;
                return at;
            }
        }
        return null;
    }
}
