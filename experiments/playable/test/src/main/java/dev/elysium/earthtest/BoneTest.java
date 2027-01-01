package dev.elysium.earthtest;

import dev.elysium.atlas.bonfire.Bonfire;
import dev.elysium.atlas.bonfire.ReturnBone;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The way-home bone between two players, one an operator and one not: -Dearthtest.bones=true. Items come from /give and
 * blocks are used through the packets a client sends.
 */
public final class BoneTest extends SurvivalTest {
    private record Sailor(String name, ServerPlayer body, EmbeddedChannel line) {}

    @Override public void onInitialize() {
        if (System.getProperty("earthtest") == null || !Boolean.getBoolean("earthtest.bones")) return;
        start(this::bones);
    }
    @Override boolean wanted() { return true; }

    /** What the game last wrote above the hotbar. */
    private volatile String said = "";

    @Override void answer(Object sent) {
        if (sent instanceof net.minecraft.network.protocol.game.ClientboundSystemChatPacket line && line.overlay()) said = line.content().getString();
        super.answer(sent);
    }

    private void refusal(BlockPos fire, String want) {
        said = "";
        hold(Items.BONE);
        click(fire);
        ticks(10);
        check("told: " + want, said.equals(want), "'" + said + "' " + bag());
    }

    private Sailor board(String name) {
        ServerPlayer body = join(name);
        return new Sailor(name, body, wire);
    }

    private void be(Sailor who) { player = who.body(); wire = who.line(); ticks(5); }

    private void click(BlockPos on) {
        on(() -> {
            player.connection.handleUseItemOn(new ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(on), Direction.UP, on, false), 0));
            return null;
        });
        ticks(10);
    }

    /** Takes what there is of an item into the main hand, or empties the hand for null. */
    private void hold(Item item) {
        on(() -> {
            var bag = player.getInventory();
            for (int i = 0; i < 36; i++) {
                if (item == null ? bag.getItem(i).isEmpty() : bag.getItem(i).is(item)) {
                    if (i < 9) bag.setSelectedSlot(i);
                    else {
                        var was = bag.getItem(bag.getSelectedSlot());
                        bag.setItem(bag.getSelectedSlot(), bag.getItem(i));
                        bag.setItem(i, was);
                    }
                    break;
                }
            }
            return null;
        });
    }

    private int count(Item item) { return on(() -> player.getInventory().countItem(item)); }

    private String bag() {
        return on(() -> player.getInventory().getNonEquipmentItems().stream().filter(s -> !s.isEmpty()).map(Object::toString).toList().toString());
    }

    private void bones() {
        Sailor captain = board("Captain"), friend = board("Friend");
        be(captain);
        run("op Captain");
        run("gamemode survival @a");
        BlockPos spawn = on(() -> level().getRespawnData().pos());
        BlockPos one = new BlockPos(spawn.getX() + 4, spawn.getY() + 8, spawn.getZ() + 4), two = one.offset(40, 0, 0);
        for (Sailor who : new Sailor[] {captain, friend}) {
            BlockPos fire = who == captain ? one : two;
            be(who);
            goTo(fire.offset(0, 0, 2));
            pad(fire, 4, 5);
            section(who.name() + " kindles", () -> {
                set(fire, Blocks.CAMPFIRE);
                goTo(fire.offset(0, 0, 2));
                run("clear " + who.name());
                run("give " + who.name() + " minecraft:blaze_powder");         // Raw Estus: Matcha turns it to ash
                ticks(60);
                check("raw Estus becomes ash", count(Items.GLOWSTONE_DUST) >= 1, bag());
                run("give " + who.name() + " minecraft:glowstone_dust 1");
                ticks(10);
                hold(Items.GLOWSTONE_DUST);
                click(fire);
                check("kindled", at(fire).is(Bonfire.KINDLED), at(fire) + " " + bag());
            });
        }
        for (Sailor who : new Sailor[] {friend, captain}) {
            BlockPos fire = who == captain ? two : one;            // each at the other's fire
            be(who);
            section(who.name() + " chars at the other's fire", () -> {
                goTo(fire.offset(0, 0, 2));
                run("clear " + who.name());
                run("give " + who.name() + " minecraft:bone 3");
                ticks(10);
                refusal(fire, "Charring a bone takes one more Estus Ash");
                run("give " + who.name() + " minecraft:glowstone_dust 2");
                ticks(10);
                hold(Items.BONE);
                click(fire);
                check("a charred bone", count(ReturnBone.CHARRED) == 1, bag() + " at " + at(fire));
                refusal(fire, "You already carry a bone");
                BlockPos plain = fire.offset(2, 0, 0);
                set(plain, Blocks.CAMPFIRE);
                refusal(plain, "Only a kindled, golden fire will char a bone");
                set(plain, Blocks.AIR);
            });
            section(who.name() + " goes home", () -> {
                goTo(fire.offset(0, 0, 200));
                hold(ReturnBone.CHARRED);
                on(() -> {
                    player.connection.handleUseItem(new ServerboundUseItemPacket(InteractionHand.MAIN_HAND, 0, 0, 0));
                    return null;
                });
                ticks(20);
                check("the bone is being held", on(() -> player.isUsingItem()), bag());
                until(600, () -> player.distanceToSqr(Vec3.atBottomCenterOf(fire)) < 16);
                check("still aboard", on(() -> !player.isRemoved()), player.getRemovalReason());
                ticks(20);
                double far = on(() -> Math.sqrt(player.distanceToSqr(Vec3.atBottomCenterOf(fire))));
                check("home", far < 4, far);
                check("burnt out", count(ReturnBone.BURNT) == 1, bag());
            });
        }
    }
}
