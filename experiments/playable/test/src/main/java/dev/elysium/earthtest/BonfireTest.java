package dev.elysium.earthtest;

import dev.elysium.atlas.bonfire.Bonfire;
import dev.elysium.atlas.bonfire.KindledCampfireBlock;
import dev.elysium.atlas.bonfire.ReturnBone;
import dev.elysium.atlas.bonfire.Travel;
import dev.elysium.atlas.gate.Gates;
import dev.elysium.atlas.gate.TearBlock;
import java.util.Comparator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.entity.CampfireBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The bonfire: -Dearthtest.bonfire=true. A campfire is kindled by a stand-in player near the spawn, its embers are held
 * against the nearest sleeping gate, that gate is woken, and they must turn to the next.
 */
public final class BonfireTest extends SurvivalTest {
    @Override public void onInitialize() {
        if (System.getProperty("earthtest") == null || !Boolean.getBoolean("earthtest.bonfire")) return;
        start(this::bonfire);
    }
    @Override boolean wanted() { return true; }

    private void use(BlockPos on, ItemStack stack) {
        on(() -> {
            player.setItemInHand(InteractionHand.MAIN_HAND, stack);
            return player.gameMode.useItemOn(player, level(), stack, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(on), Direction.UP, on, false));
        });
    }

    /** The lean a fire at {@code at} ought to have towards a gate. */
    private int sector(BlockPos at, Gates.Gate g) {
        return on(() -> {
            BlockPos tear = Gates.world().tear(g);
            double dx = (tear != null ? tear.getX() : g.x()) - at.getX(), dz = (tear != null ? tear.getZ() : g.z()) - at.getZ();
            return Math.floorMod((int) Math.round(Math.atan2(dz, dx) / (Math.PI / 8)), 16) + 1;
        });
    }

    private Gates.Gate sleeping(BlockPos at) {
        long before = System.currentTimeMillis();
        var found = on(() -> Gates.nearestAsleep(server, at.getX(), at.getZ()));
        Gates.Gate g = found.join();
        log("nearest sleeping gate " + g + " at " + (g == null ? -1 : (int) Math.hypot(g.x() - at.getX(), g.z() - at.getZ())) + " blocks, found in " + (System.currentTimeMillis() - before) + " ms");
        return g;
    }

    private int lean(BlockPos at) { return at(at).getOptionalValue(KindledCampfireBlock.LEAN).orElse(-1); }

    private void bonfire() {
        player = join("Keeper");
        run("gamemode survival");
        if (Boolean.getBoolean("earthtest.cold")) {     // for a tile service that answers slowly and an empty tile folder
            section("out of a gate nobody has been near", () -> {
                BlockPos spawn = on(() -> level().getRespawnData().pos());
                back(on(() -> Gates.world().about(spawn.getX() - 100_000, spawn.getZ() - 100_000, spawn.getX() + 100_000, spawn.getZ() + 100_000)).stream()
                        .filter(g -> Math.hypot(g.x() - spawn.getX(), g.z() - spawn.getZ()) > 20_000).findFirst().orElseThrow());
            });
            return;
        }
        BlockPos spawn = on(() -> level().getRespawnData().pos());
        BlockPos fire = new BlockPos(spawn.getX() + 12, on(() -> cubes().generator().surfaceY(spawn.getX() + 12, spawn.getZ())) + 2, spawn.getZ());
        goTo(fire.offset(0, 0, 3));
        pad(fire, 5, 6);

        section("kindling", () -> {
            set(fire, Blocks.CAMPFIRE);
            ticks(5);
            use(fire, new ItemStack(Items.BEEF));
            check("beef goes on the fire", on(() -> ((CampfireBlockEntity) level().getBlockEntity(fire)).getItems().stream().anyMatch(s -> s.is(Items.BEEF))), at(fire));
            use(fire, new ItemStack(Items.STICK));
            check("a stick does nothing", at(fire).is(Blocks.CAMPFIRE), at(fire));
            set(fire.east(2), Blocks.SOUL_CAMPFIRE);
            use(fire.east(2), new ItemStack(Items.GLOWSTONE_DUST, 1));
            check("a soul fire will not take it", at(fire.east(2)).is(Blocks.SOUL_CAMPFIRE), at(fire.east(2)));
            use(fire, new ItemStack(Items.GLOWSTONE_DUST, 3));
            check("Estus Ash kindles it", at(fire).is(Bonfire.KINDLED) && at(fire).getValue(CampfireBlock.LIT), at(fire));
            check("one is used up", on(() -> player.getMainHandItem().getCount()) == 2, on(() -> player.getMainHandItem()));
            check("the beef still cooks", on(() -> level().getBlockEntity(fire) instanceof CampfireBlockEntity c && c.getItems().stream().anyMatch(s -> s.is(Items.BEEF))), "");
            check("nothing was thrown out", about(ItemEntity.class, 8, i -> i.getItem().is(Items.BEEF)).isEmpty(), "");
            check("still a campfire to the game", at(fire).is(net.minecraft.tags.BlockTags.CAMPFIRES), "");
        });

        Gates.Gate[] first = new Gates.Gate[1];
        section("the embers lean", () -> {
            first[0] = sleeping(fire);
            int want = sector(fire, first[0]);
            check("towards the nearest sleeping gate", until(200, () -> level().getBlockState(fire).getValue(KindledCampfireBlock.LEAN) != 0) && lean(fire) == want, "lean " + lean(fire) + ", want " + want);
            ticks(660);
            check("the beef is cooked", !about(ItemEntity.class, 8, i -> i.getItem().is(Items.COOKED_BEEF)).isEmpty() || on(() -> player.getInventory().hasAnyMatching(s -> s.is(Items.COOKED_BEEF))), "");
        });

        section("out and relit", () -> {
            BlockState lit = at(fire);
            on(() -> level().setBlockAndUpdate(fire, lit.setValue(CampfireBlock.LIT, false)));
            ticks(10);
            use(fire, new ItemStack(Items.FLINT_AND_STEEL));
            check("flint and steel light it again, still kindled", at(fire).is(Bonfire.KINDLED) && at(fire).getValue(CampfireBlock.LIT), at(fire));
            var drops = on(() -> Block.getDrops(level().getBlockState(fire), level(), fire, level().getBlockEntity(fire)));
            check("broken, it gives back a campfire", drops.size() == 1 && drops.getFirst().is(Items.CAMPFIRE), drops);
        });

        section("the gate wakes", () -> {
            var gates = ((dev.elysium.earth.gen.EarthGenerator) on(() -> cubes().generator())).gates();
            goTo(new BlockPos(first[0].x(), on(() -> cubes().generator().surfaceY(first[0].x(), first[0].z())) + 2, first[0].z()));
            BlockPos tear = on(() -> gates.tear(first[0]));
            goTo(tear.south(4));
            for (int ash = 0; ash < 12 && !on(() -> level().getBlockState(tear).getValue(TearBlock.OPEN)); ash++) use(tear, new ItemStack(Items.GLOWSTONE_DUST));
            check("woken", on(() -> level().getBlockState(tear).getValue(TearBlock.OPEN)), at(tear));
            Gates.Gate next = sleeping(fire);
            check("another is nearest asleep", !next.equals(first[0]), next);
            goTo(fire.offset(0, 0, 3));
            int want = sector(fire, next);
            boolean turned = until(260, () -> level().getBlockState(fire).getValue(KindledCampfireBlock.LEAN) == want);
            check("the embers turn to it", turned, "lean " + lean(fire) + ", want " + want);
        });

        section("riders made with new land", () -> {
            // As a strider's rider that already sits on something: made on a worker, far from anything loaded.
            var nether = server.getLevel(net.minecraft.world.level.Level.NETHER);
            int[] loaded = new int[1];
            for (int n = 0; n < 200; n++) {
                BlockPos at = new BlockPos(200_000 + n * 64, 70, 200_000);
                var made = java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                    var type = net.minecraft.world.entity.EntitySpawnReason.CHUNK_GENERATION;
                    var rider = net.minecraft.world.entity.EntityTypes.ZOMBIFIED_PIGLIN.create(nether, type);
                    var seat = net.minecraft.world.entity.EntityTypes.CHICKEN.create(nether, type);
                    var strider = net.minecraft.world.entity.EntityTypes.STRIDER.create(nether, type);
                    for (var one : java.util.List.of(rider, seat, strider)) one.snapTo(at.getX(), at.getY(), at.getZ(), 0, 0);
                    return rider.startRiding(seat, true, false) && rider.startRiding(strider, true, false) && rider.getVehicle() == strider && seat.getPassengers().isEmpty();
                });
                if (!made.get(60, java.util.concurrent.TimeUnit.SECONDS)) loaded[0] += 1000;
                if (on(() -> nether.getChunkSource().getChunkNow(at.getX() >> 4, at.getZ() >> 4) != null)) loaded[0]++;
            }
            check("change mounts without asking for the live world", loaded[0] == 0, loaded[0]);
        });

        section("through the gate", () -> {
            run("gamemode creative @a");       // four blocks south of the tear may be rock
            BlockPos tear = on(() -> Gates.world().tear(first[0]));
            goTo(tear.south(4));
            passes("in", tear);
            back(first[0]);
            run("gamemode survival @a");
        });

        resting(fire);
    }

    /** Out of the Nether through a gate, opened from below if it sleeps. */
    private void back(Gates.Gate g) {
        var nether = server.getLevel(net.minecraft.world.level.Level.NETHER);
        run("gamemode creative @a");       // it may stand in rock here
        on(() -> player.teleportTo(nether, g.haltX() + 0.5, 80, g.haltZ() + 4.5, java.util.Set.of(), 0, 0, true));
        ticks(60);
        BlockPos down = on(() -> BlockPos.betweenClosedStream(new BlockPos(g.haltX(), 30, g.haltZ()), new BlockPos(g.haltX(), 120, g.haltZ()))
                .filter(q -> nether.getBlockState(q).is(TearBlock.TEAR)).findFirst().map(BlockPos::immutable).orElse(null));
        check("its halt stands", down != null, g);
        on(() -> { for (int ash = 0; ash < 12 && !nether.getBlockState(down).getValue(TearBlock.OPEN); ash++) Gates.offer(nether, down); return null; });
        check("its tear is open below", on(() -> nether.getBlockState(down).getValue(TearBlock.OPEN)), "");
        passes("out", down);
        BlockPos up = on(() -> Gates.world().tear(g));
        check("beside its own tear", on(() -> up != null && player.blockPosition().closerThan(up, 12) && !player.isInWall()), on(player::blockPosition) + " tear " + up);
    }

    /** Walks into an open tear and waits for the other side; the world must go on meanwhile. */
    private void passes(String way, BlockPos tear) {
        var from = on(() -> (net.minecraft.server.level.ServerLevel) player.level());
        ticks(320);             // the rest after an earlier trip
        worst = 0;
        long start = System.currentTimeMillis();
        on(() -> player.teleportTo(from, tear.getX() + 0.5, tear.getY(), tear.getZ() + 0.5, java.util.Set.of(), 0, 0, true));
        boolean moved = until(2400, () -> player.level() != from);
        long took = System.currentTimeMillis() - start, stop = worst;
        check("the way " + way + " leads through", moved, took + " ms");
        check("the world goes on meanwhile", stop < 1500, "longest stop " + stop + " ms");
    }

    private void perish() {
        player = on(() -> {
            var made = server.getPlayerList().respawn(player, false, net.minecraft.world.entity.Entity.RemovalReason.KILLED);
            made.connection.player = made;          // the caller's job: in the game the packet handler does it
            made.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket());
            return made;
        });
        ticks(40);
    }

    private double from(BlockPos at) { return on(() -> Math.sqrt(player.distanceToSqr(Vec3.atBottomCenterOf(at)))); }

    private BlockPos wakesAt() { return on(() -> player.getRespawnConfig() == null ? null : player.getRespawnConfig().respawnData().pos()); }

    private boolean has(net.minecraft.world.item.Item item) { return on(() -> player.getInventory().hasAnyMatching(s -> s.is(item))); }

    private void resting(BlockPos fire) {
        BlockPos bed = fire.offset(-4, 0, 4);
        section("resting", () -> {
            run("gamemode survival @a");
            goTo(fire.offset(0, 0, 2));
            on(() -> {
                player.setRespawnPosition(new net.minecraft.server.level.ServerPlayer.RespawnConfig(net.minecraft.world.level.storage.LevelData.RespawnData.of(
                        level().dimension(), bed, 0, 0), true), false);
                return null;
            });
            use(fire, ItemStack.EMPTY);
            check("an empty hand rests: the player wakes here", fire.equals(wakesAt()), wakesAt());
            goTo(fire.offset(0, 0, 40));
            perish();
            check("after dying, by the fire", from(fire) < 3.5, from(fire));
            BlockState lit = at(fire);
            on(() -> level().setBlockAndUpdate(fire, lit.setValue(CampfireBlock.LIT, false)));
            perish();
            check("the fire out, back to the bed", from(bed) < 3.5 && bed.equals(wakesAt()), wakesAt() + " " + from(bed));
            on(() -> level().setBlockAndUpdate(fire, lit));
        });

        section("the way-home bone", () -> {
            goTo(fire.offset(0, 0, 2));
            on(() -> {
                player.getInventory().clearContent();
                player.getInventory().setItem(5, new ItemStack(Items.GLOWSTONE_DUST, 3));
                return null;
            });
            use(fire, new ItemStack(Items.BONE));
            check("a bone chars for one Estus Ash", has(ReturnBone.CHARRED) && on(() -> player.getInventory().countItem(Items.GLOWSTONE_DUST)) == 2, on(() -> player.getMainHandItem()));
            use(fire, new ItemStack(Items.BONE));
            check("only one bone", on(() -> player.getInventory().countItem(ReturnBone.CHARRED)) == 1, "");
            var keeper = player;
            var line = wire;            // join() moves this to the newcomer
            for (String name : new String[] {"Friend", "Stranger"}) {
                player = join(name);
                run("gamemode survival " + name);
                goTo(fire.offset(0, 0, 2));
                on(() -> {
                    player.getInventory().clearContent();
                    player.getInventory().setItem(5, new ItemStack(Items.GLOWSTONE_DUST, 3));          // not slot 0: the bone goes there
                    return null;
                });
                use(fire, new ItemStack(Items.BONE));
                check(name + " can char a bone too", has(ReturnBone.CHARRED), on(() -> player.getMainHandItem()) + " ash " + on(() -> player.getInventory().countItem(Items.GLOWSTONE_DUST)) + " at " + on(player::blockPosition) + " fire " + at(fire));
                var gone = player;
                on(() -> { server.getPlayerList().remove(gone); return null; });
            }
            player = keeper;
            wire = line;
            BlockPos away = fire.offset(0, 0, 300);
            goTo(new BlockPos(away.getX(), on(() -> cubes().generator().surfaceY(away.getX(), away.getZ())) + 2, away.getZ()));
            int slot = on(() -> player.getInventory().findSlotMatchingItem(new ItemStack(ReturnBone.CHARRED)) );
            ItemStack bone = on(() -> {
                ItemStack found = ItemStack.EMPTY;
                for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
                    ItemStack s = player.getInventory().getItem(i);
                    if (s.is(ReturnBone.CHARRED)) { found = s.copy(); player.getInventory().setItem(i, ItemStack.EMPTY); }
                }
                player.setItemInHand(InteractionHand.MAIN_HAND, found);
                return found;
            });
            check("it remembers its fire", ReturnBone.fire(bone).map(fire::equals).orElse(false), ReturnBone.fire(bone));
            on(() -> player.gameMode.useItem(player, level(), player.getMainHandItem(), InteractionHand.MAIN_HAND));
            ticks(100);
            check("held, it is still working", on(() -> player.isUsingItem()), "");
            on(() -> player.hurtServer(level(), level().damageSources().generic(), 1));
            ticks(130);
            check("a blow breaks it off", from(fire) > 250 && on(() -> player.getMainHandItem().is(ReturnBone.CHARRED)), from(fire));
            on(() -> player.gameMode.useItem(player, level(), player.getMainHandItem(), InteractionHand.MAIN_HAND));
            ticks(230);
            check("held ten seconds, home", from(fire) < 3.5, from(fire));
            check("and burnt out", has(ReturnBone.BURNT) && !has(ReturnBone.CHARRED), on(() -> player.getMainHandItem()));
            on(() -> {          // carried, not held: an empty hand is what rests
                for (int i = 0; i < 9; i++) {
                    if (player.getInventory().getItem(i).is(ReturnBone.BURNT)) {
                        player.getInventory().setItem(20, player.getInventory().getItem(i).copy());
                        player.getInventory().setItem(i, ItemStack.EMPTY);
                    }
                }
                return null;
            });
            use(fire, ItemStack.EMPTY);
            check("resting relights it", has(ReturnBone.CHARRED) && !has(ReturnBone.BURNT), "");
            use(fire, new ItemStack(Items.IRON_SHOVEL));
            check("a shovel still puts a bonfire out", !at(fire).getValue(CampfireBlock.LIT), at(fire));
        });

        section("travel between bonfires", () -> {
            BlockPos far = fire.offset(0, 0, 400);
            BlockPos other = new BlockPos(far.getX(), on(() -> cubes().generator().surfaceY(far.getX(), far.getZ())) + 1, far.getZ());
            goTo(other.offset(0, 0, 2));
            on(() -> {
                level().setBlockAndUpdate(other.below(), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
                return level().setBlockAndUpdate(other, net.minecraft.world.level.block.Blocks.CAMPFIRE.defaultBlockState());
            });
            use(other, new ItemStack(Items.GLOWSTONE_DUST));
            check("a fire you kindle is remembered", on(() -> Travel.fires(player).contains(other)), on(() -> Travel.fires(player)));
            goTo(fire.offset(0, 0, 2));         // first: the far ground is not loaded
            on(() -> level().setBlockAndUpdate(fire, at(fire).setValue(CampfireBlock.LIT, true)));
            check("no travel while the dragon lives", !on(() -> Travel.open(player, level(), fire)), "");
            run("kill @e[type=ender_dragon]");
            on(() -> {
                var end = server.getLevel(net.minecraft.world.level.Level.END).getDragonFight();
                try {
                    var slain = end.getClass().getDeclaredField("hasPreviouslyKilledDragon");
                    slain.setAccessible(true);
                    slain.setBoolean(end, true);
                } catch (ReflectiveOperationException e) {
                    throw new IllegalStateException(e);
                }
                return null;
            });
            check("after it, the fires are offered", on(() -> Travel.open(player, level(), fire) && player.containerMenu != player.inventoryMenu), "");
            Runnable pick = () -> on(() -> {
                Travel.open(player, level(), fire);
                player.containerMenu.clicked(0, 0, net.minecraft.world.inventory.ContainerInput.PICKUP, player);
                return null;
            });
            on(() -> {
                player.getInventory().clearContent();
                return null;
            });
            pick.run();
            ticks(20);
            check("no fare, no trip", from(fire) < 3.5, from(fire));
            on(() -> {
                player.getInventory().setItem(20, new ItemStack(Items.BLAZE_ROD, 2));
                return null;
            });
            pick.run();
            until(1200, () -> player.distanceToSqr(Vec3.atBottomCenterOf(other)) < 12);          // held until the land is ready
            ticks(20);
            check("picking one goes there", from(other) < 3.5, from(other));
            check("for one Stabilized Estus", on(() -> player.getInventory().countItem(Items.BLAZE_ROD)) == 1, on(() -> player.getInventory().getItem(20)));
            goTo(fire.offset(0, 0, 2));
            on(() -> level().removeBlock(fire, false));
            check("a broken fire is not travelled to", !on(() -> Travel.go(player, fire)), "");
        });
    }
}
