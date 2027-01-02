import com.mojang.authlib.GameProfile;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

import java.util.*;

/** Stand-in players at -Dcensus=x,y,z;... (or -Dcensus=biome;biome..., the nearest of each to -Dcensus.from=x,z) in the Nether of a real world: who spawns about each of them, minute by minute, and the cost. */
public class Census implements ModInitializer {
    private final List<FakePlayer> players = new ArrayList<>();
    private int t;
    private long began;

    private static void follow(Entity e, String what) {
        var id = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType());
        if (id.getNamespace().equals("elysium_netherlife") && id.getPath().equals(System.getProperty("census.follow"))) System.out.println("[trial] " + id.getPath() + " " + e.getId() + " " + what + " at " + e.blockPosition().toShortString() + " age " + e.tickCount);
    }

    /** The nearest place of this biome one can stand in, or failing that, its lava. */
    private static String[] find(ServerLevel level, String biome) {
        String[] from = System.getProperty("census.from", "0,0").split(",");
        // where there is most ground to stand on, of the nearest and a few places about
        String[] best = null;
        int most = -1;
        for (int way = 0; way < 9; way++) {
            int far = way == 0 ? 0 : 500;
            var at = level.findClosestBiome3d(b -> b.unwrapKey().get().identifier().toString().equals(biome), new BlockPos(Integer.parseInt(from[0]) + (int) (far * Math.cos(way * 0.785)), 45, Integer.parseInt(from[1]) + (int) (far * Math.sin(way * 0.785))), 4000, 32, 64);
            if (at == null) return null;
            int n = 0;
            BlockPos stand = at.getFirst();
            for (int r = 0; r < 48; r += 8) for (int i = 0; i < 8; i++) {
                BlockPos c = at.getFirst().offset((int) (r * Math.cos(i * 0.785)), 0, (int) (r * Math.sin(i * 0.785)));
                level.getChunk(c);
                for (int y = 25; y < 110; y++) {
                    BlockPos p = c.atY(y);
                    if (!level.getBlockState(p).isAir() || !level.getBlockState(p.above()).isAir() || !level.getBlockState(p.below()).isFaceSturdy(level, p.below(), net.minecraft.core.Direction.UP) || !level.getBiome(p).unwrapKey().get().identifier().toString().equals(biome)) continue;
                    if (n++ == 0) stand = p;
                    break;
                }
            }
            if (n > most) { most = n; best = new String[]{"" + stand.getX(), "" + stand.getY(), "" + stand.getZ()}; }
        }
        return best;
    }

    @Override
    public void onInitialize() {
        int minutes = Integer.getInteger("census.minutes", 20);
        // -Dcensus.follow=dropbear tells each one's coming and going
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents.ENTITY_LOAD.register((e, l) -> follow(e, "came"));
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents.ENTITY_UNLOAD.register((e, l) -> follow(e, "went " + e.getRemovalReason()));
        // -Dcensus.none=true: none of ours, to see what they cost
        if (Boolean.getBoolean("census.none")) net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents.ENTITY_LOAD.register((e, l) -> { if (BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getNamespace().equals("elysium_netherlife")) e.discard(); });
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STARTED.register(s -> System.out.println("[trial] block states " + net.minecraft.world.level.block.Block.BLOCK_STATE_REGISTRY.size() + " of 524288"));
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            ServerLevel level = server.getLevel(Level.NETHER);
            if (++t == 20) {
                for (String p : System.getProperty("census").split(";")) {
                    String[] a = p.split(",");
                    if (a.length == 1) a = find(level, p);
                    if (a == null) { System.out.println("[trial] no " + p); continue; }
                    FakePlayer f = new FakePlayer(level, new GameProfile(UUID.nameUUIDFromBytes(p.getBytes()), "c" + players.size())) {};
                    f.setGameMode(GameType.CREATIVE);
                    f.snapTo(Integer.parseInt(a[0]) + 0.5, Integer.parseInt(a[1]), Integer.parseInt(a[2]) + 0.5, 0, 0);
                    level.addNewPlayer(f);
                    players.add(f);
                }
            }
            if (t == 100) { began = System.nanoTime(); server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "tick sprint " + minutes * 1200); }
            if (t <= 100 || (t - 100) % 2400 != 0) return;
            for (FakePlayer f : players) {
                Map<String, Integer> n = new TreeMap<>();
                StringBuilder where = new StringBuilder();
                for (Entity e : level.getEntities((Entity) null, new AABB(f.blockPosition()).inflate(72, 120, 72), x -> true)) {
                    var id = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType());
                    if (!id.getNamespace().equals("elysium_netherlife")) continue;
                    n.merge(id.getPath(), 1, Integer::sum);
                    if (("toad dropbear guard rootling".contains(id.getPath())) && t - 100 >= minutes * 1200) {
                        BlockPos b = e.blockPosition();
                        where.append(' ').append(id.getPath()).append('@').append(b.toShortString().replace(", ", "/")).append(" on ").append(BuiltInRegistries.BLOCK.getKey(level.getBlockState(b.below()).getBlock()).getPath())
                                .append(" under ").append(BuiltInRegistries.BLOCK.getKey(level.getBlockState(BlockPos.containing(e.getX(), e.getBoundingBox().maxY + 0.3, e.getZ())).getBlock()).getPath());
                    }
                }
                System.out.println("[trial] minute " + (t - 100) / 1200 + " " + f.blockPosition().toShortString() + " " + level.getBiome(f.blockPosition()).unwrapKey().get().identifier().getPath() + " " + n + where);
            }
            if (t - 100 >= minutes * 1200) {
                System.out.printf("[trial] %.1f ms a tick%n[trial] RESULT PASS%n", (System.nanoTime() - began) / 1e6 / (t - 100));
                server.halt(false);
            }
        });
    }
}
