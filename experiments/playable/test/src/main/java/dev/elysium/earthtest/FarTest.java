package dev.elysium.earthtest;

import com.mojang.authlib.GameProfile;
import dev.elysium.earth.Land;
import io.netty.channel.embedded.EmbeddedChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.config.PrepareSpawnTask;
import net.minecraft.server.players.NameAndId;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Players spread over the continent: -Dearthtest.far=x,z;x,z;... names a place for each. All are online at once, and at
 * each the ground, light, creatures, building and saving are checked. Then two of them meet and part again.
 */
public final class FarTest extends SurvivalTest {
    private static final String PLACES = System.getProperty("earthtest.far", "");

    private static final class Guest {
        final String name;
        final BlockPos place;
        ServerPlayer player;
        EmbeddedChannel wire;
        BlockPos pad;
        Guest(String name, BlockPos place) { this.name = name; this.place = place; }
    }

    private final List<Guest> guests = new ArrayList<>();
    private long slowest;

    @Override public void onInitialize() {
        String mode = System.getProperty("earthtest");
        if (mode == null || PLACES.isEmpty()) return;
        String[] places = PLACES.split(";");
        for (int i = 0; i < places.length; i++) {
            String[] at = places[i].split(",");
            guests.add(new Guest("Guest" + (i + 1), new BlockPos(Integer.parseInt(at[0].trim()), 0, Integer.parseInt(at[1].trim()))));
        }
        start(mode.equals("play") ? this::play : this::reload);
    }

    /** Server thread, each tick: every guest's connection. */
    @Override void pump() {
        ServerPlayer mine = player;
        for (Guest guest : guests) {
            if (guest.player == null) continue;
            player = guest.player;
            for (Object sent; (sent = guest.wire.readOutbound()) != null; ) answer(sent);
            player.connection.tick();
            if (player.isAlive()) player.connection.handleMovePlayer(new ServerboundMovePlayerPacket.Pos(player.position(), true, false));
        }
        player = mine;
        slowest = Math.max(slowest, server.getCurrentSmoothedTickTime() > 0 ? server.getTickTimesNanos()[(server.getTickCount()) % 100] : 0);
    }

    private void enter(Guest guest) {
        // The game's own way in, which finds a newcomer a place to stand and puts others where they left.
        GameProfile profile = new GameProfile(UUID.nameUUIDFromBytes(guest.name.getBytes()), guest.name);
        PrepareSpawnTask way = on(() -> { PrepareSpawnTask task = new PrepareSpawnTask(server, new NameAndId(profile)); task.start(packet -> {}); return task; });
        if (!until(2400, way::tick)) throw new IllegalStateException(guest.name + " cannot get in");
        on(() -> {
            Connection connection = new Connection(PacketFlow.SERVERBOUND);
            guest.wire = new EmbeddedChannel(connection);
            guest.player = way.spawnPlayer(connection, CommonListenerCookie.createInitial(profile, false));
            way.close();
            guest.player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
            return null;
        });
        player = guest.player;
        run("gamemode creative");
    }

    /** Takes a guest somewhere and says how long it was until the land stood there and until creatures moved. */
    private void travel(Guest guest, BlockPos to) {
        long start = System.nanoTime(), from = tick;
        on(() -> { guest.player.teleportTo(level(), to.getX() + 0.5, to.getY(), to.getZ() + 0.5, Set.of(), 0, 0, true); return null; });
        boolean land = until(1200, () -> cubes().readyAround(to));
        long ground = ms(start);
        boolean live = until(1200, () -> level().isPositionEntityTicking(to));
        check(guest.name + " finds land at " + to.toShortString(), land, ground + " ms");
        check(guest.name + " finds creatures moving there", live, ms(start) + " ms, " + (tick - from) + " ticks, a tick takes " + on(() -> server.getAverageTickTimeNanos() / 1_000_000) + " ms");
    }

    private static long ms(long start) { return (System.nanoTime() - start) / 1_000_000; }

    /** Which code answers the live level's biomes, and how long one answer takes. */
    private void timeBiomes() {
        on(() -> {
            var source = net.minecraft.world.level.biome.BiomeManager.class.getDeclaredField("noiseBiomeSource");
            source.setAccessible(true);
            log("     biomes come from " + source.get(level().getBiomeManager()).getClass().getName());
            var random = new java.util.Random(1);
            for (int round = 0; round < 3; round++) {
                BlockPos[] at = new BlockPos[20000];
                for (int i = 0; i < at.length; i++) at[i] = guests.get(i % guests.size()).pad.offset(random.nextInt(128) - 64, random.nextInt(64) - 40, random.nextInt(128) - 64);
                long start = System.nanoTime(); int seen = 0;
                for (BlockPos pos : at) seen += level().getBiome(pos).hashCode() & 1;
                long blended = System.nanoTime();
                for (BlockPos pos : at) seen += level().getNoiseBiome(pos.getX() >> 2, pos.getY() >> 2, pos.getZ() >> 2).hashCode() & 1;
                long plain = System.nanoTime();
                for (BlockPos pos : at) seen += level().getBlockState(pos).hashCode() & 1;
                long block = System.nanoTime();
                log("     a biome takes " + (blended - start) / at.length + " ns, unblended " + (plain - blended) / at.length + " ns, a block " + (block - plain) / at.length + " ns" + (seen < 0 ? "!" : ""));
            }
            return null;
        });
    }

    private BlockPos ground(BlockPos at) {
        var land = cubes().generator(); // off the server thread, which must not wait for downloads
        return Land.await(land, () -> at.atY(Math.max(land.surfaceY(at.getX(), at.getZ()), land.waterY(at.getX(), at.getZ())) + 1));
    }

    private boolean near(ServerPlayer who, BlockPos pos, double reach) { return who.position().closerThan(Vec3.atCenterOf(pos), reach); }

    @Override void play() {
        section("spawn", () -> {
            run0("difficulty hard");
            for (Guest guest : guests) enter(guest);
            for (Guest guest : guests) check(guest.name + " starts on the ground", on(() -> level().getBlockState(guest.player.blockPosition().below()).isSolid() && !guest.player.isInWall()), on(guest.player::blockPosition));
            check("all are online", on(() -> server.getPlayerList().getPlayerCount()) == guests.size(), guests.size());
        });
        for (Guest guest : guests) section(guest.name + " settles in", () -> {
            player = guest.player;
            guest.pad = ground(guest.place).above(2);
            log("     " + cubes().generator().describe(guest.pad));
            travel(guest, guest.pad);
            pad(guest.pad, 12, 12);
        });
        for (Guest guest : guests) section(guest.name + " lives there", () -> { player = guest.player; live(guest); });
        section("all at night", () -> {
            midnight();
            for (Guest guest : guests) {
                player = guest.player;
                run("gamemode survival");
                run("effect give @s minecraft:resistance infinite 4 true");
            }
            ticks(300);
            for (Guest guest : guests) {
                player = guest.player;
                List<Mob> monsters = about(Mob.class, 128, m -> m.getType().getCategory() == MobCategory.MONSTER);
                check("monsters come to " + guest.name, !monsters.isEmpty(), monsters.size());
                check(guest.name + " is where they were", on(() -> guest.player.isAlive() && near(guest.player, guest.pad, 16)), on(guest.player::blockPosition));
            }
            log("     a tick takes " + on(() -> server.getAverageTickTimeNanos() / 1_000_000) + " ms with everyone apart, the slowest took " + slowest / 1_000_000 + " ms");
            timeBiomes();
            // Once the land in sight is made, what is left is what the server pays for good. Making land ahead of time saves only the rest.
            for (int minute = 1; minute <= Integer.getInteger("earthtest.far.minutes", 4); minute++) {
                ticks(1200);
                log("     " + minute + " min later a tick takes " + on(() -> server.getAverageTickTimeNanos() / 1_000_000) + " ms");
            }
            for (Guest guest : guests) { player = guest.player; run("gamemode creative"); }
            noon();
        });
        section("meet and part", () -> {
            Guest host = guests.getFirst(), visitor = guests.getLast();
            travel(visitor, host.pad);
            check("they see each other", on(() -> level().getEntitiesOfClass(ServerPlayer.class, new AABB(host.pad).inflate(16)).size()) == 2, "");
            check("the visitor's own land is let go", until(1200, () -> !cubes().isLoaded(visitor.pad)), visitor.pad.toShortString());
            travel(visitor, visitor.pad);
            check("what the visitor built is still there", at(visitor.pad.below()).is(Blocks.STONE) && barrel(visitor), at(visitor.pad.below()));
        });
        section("things to find again", () -> {
            run0("save-all flush");
            StringBuilder pads = new StringBuilder();
            for (Guest guest : guests) pads.append(guest.pad.getX()).append(' ').append(guest.pad.getY()).append(' ').append(guest.pad.getZ()).append('\n');
            Files.writeString(Path.of("fartest.txt"), pads);
        });
    }

    private void run0(String command) { on(() -> { server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command); return null; }); }

    private boolean barrel(Guest guest) {
        return on(() -> level().getBlockEntity(guest.pad.offset(-5, 0, 0)) instanceof BarrelBlockEntity barrel && barrel.countItem(Items.EMERALD) == 7);
    }

    private void live(Guest guest) {
        BlockPos pad = guest.pad;
        long start = System.nanoTime();
        check("the land is lit", until(1200, () -> cubes().lightReady(pad)), ms(start) + " ms");
        check("sky light", on(() -> level().getBrightness(LightLayer.SKY, pad)) == 15, on(() -> { StringBuilder b = new StringBuilder().append(level().getBrightness(LightLayer.SKY, pad)); for (int up = 0, n = 0; up < 96 && n < 4; up++) { var there = level().getBlockState(pad.above(up)); if (!there.isAir()) { n++; b.append(", ").append(up).append(" above: ").append(there.getBlock()); } } return b; }));
        set(pad.offset(5, 0, 5), Blocks.TORCH);
        long lit = System.nanoTime();
        check("a torch lights", until(1200, () -> level().getBrightness(LightLayer.BLOCK, pad.offset(5, 0, 7)) == 12), on(() -> level().getBrightness(LightLayer.BLOCK, pad.offset(5, 0, 7))) + " after " + ms(lit) + " ms");
        set(pad.offset(-6, 1, -6), Blocks.WATER);
        check("water flows", until(200, () -> !level().getFluidState(pad.offset(-4, 0, -6)).isEmpty()), at(pad.offset(-4, 0, -6)));
        set(pad.offset(-6, 1, -6), Blocks.AIR);
        set(pad.offset(-6, 6, 6), Blocks.SAND);
        check("sand falls", until(200, () -> level().getBlockState(pad.offset(-6, 0, 6)).is(Blocks.SAND)), at(pad.offset(-6, 0, 6)));
        set(pad.offset(-5, 0, 0), Blocks.BARREL);
        run("item replace block " + (pad.getX() - 5) + " " + pad.getY() + " " + pad.getZ() + " container.0 with minecraft:emerald 7");
        check("a barrel holds things", barrel(guest), "");
        // Blocks a creature stands on and walks into, at coordinates where floats are coarse.
        Mob zombie = on(() -> EntityTypes.ZOMBIE.spawn(level(), pad.offset(9, 0, 0), EntitySpawnReason.COMMAND));
        noon();
        run("gamemode survival");
        run("effect give @s minecraft:resistance infinite 4 true");
        double from = on(() -> (double) zombie.distanceTo(guest.player));
        check("a zombie walks up", until(300, () -> zombie.distanceTo(guest.player) < 2.5), String.format("%.1f to %.1f blocks", from, on(() -> zombie.distanceTo(guest.player))));
        on(() -> { zombie.discard(); return null; });
        run("gamemode creative");
        on(() -> { Cow cow = EntityTypes.COW.create(level(), EntitySpawnReason.COMMAND); cow.snapTo(pad.getX() + 0.5, pad.getY(), pad.getZ() - 4.5); cow.setNoAi(true); cow.setPersistenceRequired();
            cow.setCustomName(net.minecraft.network.chat.Component.literal("Bess")); return level().addFreshEntity(cow); });
        var animals = about(Mob.class, 160, m -> m.getType().getCategory() == MobCategory.CREATURE && !m.hasCustomName());
        log("     animals " + on(() -> animals.stream().map(m -> m.getType().toShortString()).sorted().distinct().toList()) + ", biome " + on(() -> level().getBiome(pad).getRegisteredName()));
    }

    @Override void reload() throws Exception {
        List<String> saved = Files.readAllLines(Path.of("fartest.txt"));
        section("after a restart", () -> {
            for (int i = 0; i < guests.size(); i++) {
                Guest guest = guests.get(i);
                String[] at = saved.get(i).split(" ");
                guest.pad = new BlockPos(Integer.parseInt(at[0]), Integer.parseInt(at[1]), Integer.parseInt(at[2]));
                enter(guest);
            }
            for (Guest guest : guests) {
                check(guest.name + " comes back where they left", on(() -> near(guest.player, guest.pad, 16)), on(guest.player::blockPosition) + " left " + guest.pad.toShortString());
                check(guest.name + "'s land is there", until(1200, () -> cubes().readyAround(guest.pad)) && at(guest.pad.below()).is(Blocks.STONE) && barrel(guest), at(guest.pad.below()));
                check(guest.name + "'s cow is there", until(400, () -> !level().getEntitiesOfClass(Cow.class, new AABB(guest.pad).inflate(16), e -> e.hasCustomName()).isEmpty()), "");
            }
        });
    }
}
