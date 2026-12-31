package dev.elysium.walkers.client.ponder;

import com.zurrtum.create.catnip.math.Pointing;
import com.zurrtum.create.client.ponder.api.PonderPalette;
import com.zurrtum.create.client.ponder.api.element.ElementLink;
import com.zurrtum.create.client.ponder.api.element.ParrotElement;
import com.zurrtum.create.client.ponder.api.element.ParrotPose;
import com.zurrtum.create.client.ponder.api.element.TextElementBuilder;
import com.zurrtum.create.client.ponder.api.scene.SceneBuilder;
import com.zurrtum.create.client.ponder.api.scene.SceneBuildingUtil;
import com.zurrtum.create.client.ponder.api.scene.Selection;
import com.zurrtum.create.client.ponder.foundation.PonderScene;
import dev.elysium.walkers.ElysiumWalkers;
import dev.elysium.walkers.LegJointBlock;
import dev.elysium.walkers.LinkBlock;
import dev.elysium.walkers.Rig;
import net.minecraft.client.KeyMapping;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.parrot.Parrot;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.phys.Vec3;

/**
 * The stories told in Ponder. Builds come from tools/gen_ponder.py; walkers in them look north and are moved by {@link Rig}.
 * A click is shown 7 ticks before it does something, and a text stays about 10 ticks shorter than the pause after it, as in Create's own.
 */
final class Scenes {
    private static TextElementBuilder say(SceneBuilder scene, int ticks, Vec3 at, String text, Object... more) {
        return scene.overlay().showText(ticks).text(text, more).pointAt(at).placeNearTarget();
    }
    private static String key(String name) { return KeyMapping.get("key.elysium_walkers." + name).getTranslatedKeyMessage().getString(); }

    private static void click(SceneBuilder scene, Vec3 at, Pointing from, int ticks, ItemStack with, boolean sneaking) {
        var hint = scene.overlay().showControls(at, from, ticks).rightClick();
        if (!with.isEmpty()) hint.withItem(with);
        if (sneaking) hint.whileSneaking();
        scene.idle(7);
    }
    private static void click(SceneBuilder scene, Vec3 at, Pointing from, int ticks) { click(scene, at, from, ticks, ItemStack.EMPTY, false); }

    /** A parrot in the pilot's seat, turned with the walker. */
    private static ElementLink<ParrotElement> pilot(SceneBuilder scene, BlockPos seat) {
        return scene.special().createBirb(Vec3.atBottomCenterOf(seat).add(0, 0.45, 0), () -> new ParrotPose() {
            @Override public void tick(PonderScene s, Parrot parrot, Vec3 at) { }
        });
    }

    static void building(SceneBuilder scene, SceneBuildingUtil util) {
        var select = util.select(); var at = util.vector(); var world = scene.world();
        BlockPos core = new BlockPos(3, 6, 2);
        scene.title("building_a_walker", "Building a Walker");
        scene.configureBasePlate(0, 0, 7);
        scene.scaleSceneView(0.8F);
        scene.setSceneOffsetY(-1.5F);
        scene.showBasePlate();
        Rig rig = new Rig(scene, core, select.layersFrom(1), false);
        scene.idle(10);
        world.showSection(select.fromTo(2, 5, 2, 4, 5, 4), Direction.DOWN);
        scene.idle(5);
        world.showSection(select.fromTo(2, 6, 2, 4, 7, 4).substract(select.position(core)), Direction.DOWN);
        scene.idle(10);
        world.showSection(select.position(core), Direction.SOUTH);
        scene.idle(10);
        say(scene, 70, at.blockSurface(core, Direction.NORTH), "A Connector Block makes whatever it is built into the body of a Walker").attachKeyFrame();
        scene.idle(80);
        for (int x : new int[]{1, 5}) {
            for (int y = 5; y >= 1; y--) {
                world.showSection(select.position(x, y, 3), y == 5 ? x == 1 ? Direction.EAST : Direction.WEST : Direction.UP);
                scene.idle(4);
            }
            scene.idle(4);
        }
        scene.idle(6);
        scene.overlay().showOutline(PonderPalette.GREEN, "hip", select.position(1, 5, 3), 70);
        scene.overlay().showOutline(PonderPalette.GREEN, "knee", select.position(1, 3, 3), 70);
        say(scene, 70, at.blockSurface(new BlockPos(1, 5, 3), Direction.WEST), "A leg needs two Leg Joints, one as its hip and one as its knee...").colored(PonderPalette.GREEN).attachKeyFrame();
        scene.idle(80);
        say(scene, 60, at.blockSurface(new BlockPos(1, 1, 3), Direction.WEST), "...and a foot at the end").colored(PonderPalette.GREEN);
        scene.idle(70);
        say(scene, 60, at.blockSurface(new BlockPos(1, 4, 3), Direction.WEST), "Anything can go in between. Longer legs take longer steps");
        scene.idle(70);
        click(scene, at.topOf(core), Pointing.DOWN, 40);
        rig.stand();
        scene.effects().indicateSuccess(core);
        scene.idle(10);
        say(scene, 60, at.topOf(core), "Right-click the Connector Block to put the Walker on its feet").attachKeyFrame();
        scene.idle(30);
        rig.go(0, 0, 0.8);
        scene.idle(30);
        rig.go(0, 0, -0.8);
        scene.idle(38);
        rig.stop();
        scene.idle(35);
        click(scene, at.topOf(core), Pointing.DOWN, 40);
        rig.takeApart();
        scene.idle(10);
        say(scene, 70, at.topOf(core), "Right-click it again to turn everything back into blocks, for repairs and changes").attachKeyFrame();
        scene.idle(80);
        click(scene, at.topOf(core), Pointing.DOWN, 40, ItemStack.EMPTY, true);
        world.modifyBlock(core, s -> s.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING, Direction.EAST), false);
        scene.idle(5);
        say(scene, 70, at.blockSurface(core, Direction.NORTH), "Sneak and Right-click to choose which way is forward");
        scene.idle(80);
        scene.markAsFinished();
    }

    static void signals(SceneBuilder scene, SceneBuildingUtil util) {
        var select = util.select(); var at = util.vector(); var world = scene.world();
        BlockPos core = new BlockPos(5, 5, 7), back = core.south(), right = core.east(), left = core.west();
        scene.title("walkers_and_redstone", "Steering a Walker with Redstone");
        scene.configureBasePlate(0, 0, 11);
        scene.scaleSceneView(0.75F);
        scene.showBasePlate();
        Rig rig = new Rig(scene, core, select.layersFrom(1), false);
        scene.idle(10);
        world.showSection(select.layers(1, 4), Direction.UP);
        scene.idle(10);
        world.showSection(select.position(core), Direction.DOWN);
        scene.idle(10);
        for (BlockPos p : new BlockPos[]{back, left, right}) { world.showSection(select.position(p), Direction.DOWN); scene.idle(4); }
        scene.idle(11);
        click(scene, at.topOf(core), Pointing.DOWN, 30);
        rig.stand();
        scene.idle(30);
        say(scene, 70, at.blockSurface(core, Direction.NORTH), "Without a pilot, a Walker listens to the Redstone beside its Connector Block").attachKeyFrame();
        scene.idle(80);
        lever(scene, rig, back);
        rig.go(0.8, 0, 0);
        scene.idle(5);
        rig.say(scene, 60, core, PonderPalette.GREEN, "A signal at its back makes it walk").attachKeyFrame();
        scene.idle(58);
        lever(scene, rig, back);
        rig.stop();
        scene.idle(30);
        rig.say(scene, 60, core, null, "At its front, it walks backwards. The stronger the signal, the faster it goes");
        scene.idle(70);
        lever(scene, rig, right);
        rig.go(0, 0, 0.9);
        scene.idle(5);
        rig.say(scene, 60, core, PonderPalette.GREEN, "A signal at one side makes it turn towards the other").attachKeyFrame();
        scene.idle(50);
        lever(scene, rig, right);
        rig.stop();
        scene.idle(25);
        lever(scene, rig, left);
        rig.go(0, 0, -0.9);
        scene.idle(50);
        lever(scene, rig, left);
        rig.stop();
        scene.idle(25);
        rig.say(scene, 70, core, null, "So a clock, a sensor or a line of Repeaters can drive it");
        scene.idle(80);
        scene.markAsFinished();
        lever(scene, rig, back);
        rig.go(-0.8, 0, 0);
        scene.idle(60);
        rig.stop();
    }

    /** Throws a lever on a Walker that may have walked away from where it was built. */
    private static void lever(SceneBuilder scene, Rig rig, BlockPos lever) {
        lever(scene, lever);
        scene.addInstruction(s -> {
            if (!s.getLevel().getBlockState(lever).getValue(LeverBlock.POWERED)) return;
            var random = s.getLevel().getRandom();
            Vec3 at = rig.seen(lever, Vec3.atCenterOf(lever), 1);
            for (int i = 0; i < 14; i++) s.getLevel().addParticle(net.minecraft.core.particles.DustParticleOptions.REDSTONE,
                at.x + (random.nextDouble() - 0.5) * 0.9, at.y + random.nextDouble() * 0.5, at.z + (random.nextDouble() - 0.5) * 0.9, 0, 0, 0);
        });
    }

    private static void lever(SceneBuilder scene, BlockPos lever) {
        scene.world().modifyBlock(lever, s -> s.cycle(LeverBlock.POWERED), false);
    }

    static void modes(SceneBuilder scene, SceneBuildingUtil util) {
        var select = util.select(); var at = util.vector(); var world = scene.world();
        BlockPos core = new BlockPos(2, 7, 3), hip = new BlockPos(2, 6, 2), knee = new BlockPos(2, 4, 2);
        scene.title("leg_joint_modes", "How Leg Joints Move");
        scene.configureBasePlate(0, 0, 5);
        scene.scaleSceneView(0.85F);
        scene.setSceneOffsetY(-1.5F);
        scene.showBasePlate();
        Rig rig = new Rig(scene, core, select.layersFrom(1), true);
        scene.idle(5);
        world.showSection(select.fromTo(1, 1, 4, 3, 7, 4), Direction.DOWN);
        scene.idle(5);
        world.showSection(select.fromTo(2, 7, 2, 2, 7, 3), Direction.SOUTH);
        scene.idle(10);
        for (int y = 6; y >= 2; y--) { world.showSection(select.position(2, y, 2), Direction.UP); scene.idle(3); }
        scene.idle(18);
        rig.stand();
        rig.hand(0, t -> new Vec3(Math.sin(t * 1.8) * 1.1, 0.7 - 0.3 * Math.cos(t * 1.8), Math.cos(t * 1.8) * 1.1 - 0.2));
        say(scene, 80, at.blockSurface(hip, Direction.WEST), "Limbs bend at their Leg Joints. A new one bends and swivels: right for a hip").attachKeyFrame();
        scene.idle(100);
        rig.hand(0, null);
        scene.idle(20);
        click(scene, at.blockSurface(hip, Direction.NORTH), Pointing.RIGHT, 40);
        mode(scene, hip, LegJointBlock.Mode.HINGE);
        rig.refit();
        scene.idle(5);
        rig.hand(0, t -> new Vec3(0, 0.6 - 0.4 * Math.cos(t * 2.2), Math.sin(t * 2.2) * -1.5));
        say(scene, 70, at.blockSurface(hip, Direction.WEST), "Right-click it to make it a hinge, which only bends").attachKeyFrame();
        scene.idle(90);
        rig.hand(0, null);
        scene.idle(20);
        click(scene, at.blockSurface(hip, Direction.NORTH), Pointing.RIGHT, 40);
        mode(scene, hip, LegJointBlock.Mode.SWIVEL);
        rig.bendLeg(0, 1, -60);
        rig.refit();
        scene.idle(5);
        rig.twist(0, 0, t -> 55 * Math.sin(t * 1.8));
        say(scene, 70, at.blockSurface(hip, Direction.WEST), "Once more makes it a swivel, which only turns").attachKeyFrame();
        scene.idle(100);
        rig.twist(0, 0, null);
        say(scene, 80, at.blockSurface(knee, Direction.WEST), "Hinges make good knees, and a swivel turns whatever is mounted on it");
        scene.idle(90);
        scene.markAsFinished();
    }

    private static void mode(SceneBuilder scene, BlockPos joint, LegJointBlock.Mode mode) {
        scene.world().modifyBlock(joint, s -> s.setValue(LegJointBlock.MODE, mode), false);
    }

    static void shapes(SceneBuilder scene, SceneBuildingUtil util) {
        var select = util.select(); var at = util.vector(); var world = scene.world();
        BlockPos core = new BlockPos(5, 8, 4);
        scene.title("leg_shapes", "Shaping Legs");
        scene.configureBasePlate(0, 0, 11);
        scene.scaleSceneView(0.65F);
        scene.setSceneOffsetY(-1);
        scene.showBasePlate();
        Rig rig = new Rig(scene, core, select.layersFrom(1), true);
        scene.idle(5);
        world.showSection(select.layersFrom(7).add(select.fromTo(0, 1, 4, 0, 6, 4)).add(select.fromTo(10, 1, 4, 10, 6, 4)), Direction.DOWN);
        scene.idle(10);
        int[] xs = {2, 5, 8};
        for (int x : xs) {
            world.showSection(select.fromTo(x, 1, 2, x, 6, 5), Direction.UP);
            scene.idle(5);
        }
        scene.idle(15);
        rig.stand();
        say(scene, 70, at.blockSurface(new BlockPos(5, 7, 4), Direction.NORTH), "A leg bends the way it was built").attachKeyFrame();
        scene.idle(70);
        String[] texts = {"A straight leg bends like your own, with its knee to the front",
                "Build the knee ahead or behind, and it folds that way",
                "With a third joint just above the foot it has an ankle, which keeps the foot level"};
        BlockPos[] knees = {new BlockPos(2, 4, 4), new BlockPos(5, 4, 3), new BlockPos(8, 3, 4)};
        for (int i = 0; i < 3; i++) {
            scene.overlay().showOutline(PonderPalette.GREEN, "joint" + i, select.position(knees[i]), 30);
            scene.idle(15);
            rig.hand(i, t -> new Vec3(0, 0.75 - 0.75 * Math.cos(t * 2.4), -1.1 * Math.sin(t * 2.4)));
            say(scene, 80, at.blockSurface(new BlockPos(xs[i], 5, 4), Direction.WEST), texts[i]).colored(PonderPalette.GREEN).attachKeyFrame();
            scene.idle(105);
            rig.hand(i, null);
            scene.idle(15);
        }
        say(scene, 80, at.blockSurface(new BlockPos(5, 6, 4), Direction.WEST), "Two legs stride, three step one by one, four trot, and six go in threes");
        for (int i = 0; i < 3; i++) { double late = i * 0.9; rig.hand(i, t -> new Vec3(0, 0.6 - 0.6 * Math.cos(t * 2.4 - late), -0.9 * Math.sin(t * 2.4 - late))); }
        scene.idle(90);
        scene.markAsFinished();
    }

    static void feet(SceneBuilder scene, SceneBuildingUtil util) {
        var select = util.select(); var at = util.vector(); var world = scene.world();
        BlockPos core = new BlockPos(5, 6, 7);
        Selection body = select.fromTo(2, 1, 6, 8, 6, 10), prop = select.fromTo(5, 1, 8, 5, 4, 8);
        scene.title("walker_feet", "Feet and Rough Ground");
        scene.configureBasePlate(0, 0, 11);
        scene.scaleSceneView(0.65F);
        scene.showBasePlate();
        Rig rig = new Rig(scene, core, body, false);
        scene.idle(10);
        world.showSection(body.copy().substract(prop), Direction.DOWN);
        scene.idle(20);
        BlockPos[] feet = {new BlockPos(3, 1, 7), new BlockPos(7, 1, 7), new BlockPos(3, 1, 9), new BlockPos(7, 1, 9)};
        for (int i = 0; i < 4; i++) scene.overlay().showOutline(PonderPalette.GREEN, "foot" + i, select.position(feet[i]), 80);
        say(scene, 80, at.blockSurface(feet[0], Direction.WEST), "Every leg ends in a foot. All four kinds carry a Walker equally well, so pick by looks").colored(PonderPalette.GREEN).attachKeyFrame();
        scene.idle(90);
        world.showSection(prop, Direction.UP);
        scene.idle(15);
        scene.overlay().showOutline(PonderPalette.RED, "prop", prop, 80);
        say(scene, 80, at.blockSurface(new BlockPos(5, 2, 8), Direction.WEST), "Nothing else may touch the ground, or the land counts as part of the Walker and it won't get up").colored(PonderPalette.RED).attachKeyFrame();
        scene.idle(90);
        for (int y = 4; y >= 1; y--) { world.destroyBlock(new BlockPos(5, y, 8)); scene.idle(3); }
        scene.idle(15);
        click(scene, at.topOf(core), Pointing.DOWN, 30);
        rig.stand();
        scene.idle(20);
        for (int z = 4; z >= 0; z--) { world.showSection(select.fromTo(0, 1, z, 10, 2, z), Direction.DOWN); scene.idle(4); }
        scene.idle(15);
        rig.go(0.55, 0, 0);
        rig.say(scene, 80, core, null, "Each foot looks for its own footing, so it climbs steps and crosses rubble that would stop wheels").attachKeyFrame();
        scene.idle(105);
        rig.stop();
        scene.idle(30);
        rig.say(scene, 80, core, null, "Several feet side by side make one wide foot, which stands more steadily");
        scene.idle(90);
        scene.markAsFinished();
    }

    static void piloting(SceneBuilder scene, SceneBuildingUtil util) {
        var select = util.select(); var at = util.vector(); var world = scene.world();
        BlockPos seat = new BlockPos(5, 7, 7), core = new BlockPos(5, 7, 8);
        scene.title("piloting", "Piloting a Walker");
        scene.configureBasePlate(0, 0, 11);
        scene.scaleSceneView(0.6F);
        scene.setSceneOffsetY(-1.5F);
        scene.showBasePlate();
        Rig rig = new Rig(scene, core, select.layersFrom(1), false);
        scene.idle(10);
        world.showSection(select.layersFrom(1).substract(select.position(seat)), Direction.DOWN);
        scene.idle(15);
        world.showSection(select.position(seat), Direction.DOWN);
        scene.idle(20);
        rig.stand();
        scene.idle(15);
        click(scene, at.topOf(seat), Pointing.DOWN, 40);
        ElementLink<ParrotElement> bird = pilot(scene, seat);
        rig.carry(bird, seat);
        scene.idle(5);
        say(scene, 60, at.blockSurface(seat, Direction.WEST), "Right-click the Pilot Controls to take the helm").attachKeyFrame();
        scene.idle(70);
        rig.go(0.75, 0, 0);
        rig.say(scene, 70, seat, PonderPalette.GREEN, "Walk, turn and sprint with the keys you walk with yourself").attachKeyFrame();
        scene.idle(50);
        rig.go(0.5, 0, 0.9);
        scene.idle(45);
        rig.go(0.4, 0, -0.9);
        scene.idle(45);
        rig.stop();
        scene.idle(30);
        rig.say(scene, 70, seat, null, "Hold jump to crouch, and let go to leap");
        rig.hull(-0.25, 15);
        scene.idle(40);
        rig.hull(0, 3);
        rig.leap(1.35);
        scene.idle(50);
        rig.say(scene, 70, seat, null, "%1$s and %2$s change gear, for a careful step or a run", key("gear_down"), key("gear_up")).attachKeyFrame();
        rig.go(-0.35, 0, 0);
        scene.idle(45);
        rig.go(-1, 0, 0);
        scene.idle(35);
        rig.stop();
        scene.idle(30);
        rig.say(scene, 70, seat, null, "%1$s switches between turning and walking sideways", key("crab")).attachKeyFrame();
        rig.go(0, 0.9, 0);
        scene.idle(38);
        rig.go(0, -0.9, 0);
        scene.idle(38);
        rig.stop();
        scene.idle(25);
        rig.say(scene, 80, seat, null, "Leave your seat with the walk key held, and it walks on by itself");
        scene.idle(20);
        rig.go(0.5, 0, 0);
        scene.idle(15);
        rig.carry(null, seat);
        scene.special().hideElement(bird, Direction.UP);
        scene.idle(55);
        rig.stop();
        scene.idle(30);
        scene.markAsFinished();
    }

    static void byHand(SceneBuilder scene, SceneBuildingUtil util) {
        var select = util.select(); var at = util.vector(); var world = scene.world();
        BlockPos seat = new BlockPos(5, 6, 8), core = new BlockPos(5, 6, 7);
        scene.title("moving_limbs", "Moving Limbs by Hand, and Parking");
        scene.configureBasePlate(0, 0, 11);
        scene.scaleSceneView(0.65F);
        scene.showBasePlate();
        Rig rig = new Rig(scene, core, select.layersFrom(1), false);
        scene.idle(10);
        world.showSection(select.fromTo(0, 1, 6, 10, 7, 10), Direction.DOWN);
        scene.idle(10);
        for (int z = 5; z >= 2; z--) { world.showSection(select.fromTo(5, 3, z, 5, 7, z), Direction.SOUTH); scene.idle(4); }
        scene.idle(18);
        rig.stand();
        rig.carry(pilot(scene, seat), seat);
        rig.push(0, 0, 0, -3);
        scene.idle(20);
        say(scene, 70, at.blockSurface(new BlockPos(5, 6, 5), Direction.WEST), "Joints without a foot at the end make an arm, which hangs loose and swings").attachKeyFrame();
        scene.idle(80);
        rig.hand(0, t -> new Vec3(Math.sin(t * 1.3) * 2.4, 1.2 + Math.sin(t * 2.1) * 1.1, -3.6 + 0.5 * Math.cos(t * 1.3)));
        say(scene, 90, at.blockSurface(new BlockPos(5, 6, 5), Direction.WEST), "From the seat, hold %1$s to %2$s to take hold of a limb. It reaches where you look", key("limb_1"), key("limb_4")).colored(PonderPalette.GREEN).attachKeyFrame();
        scene.idle(120);
        rig.hand(0, null);
        scene.idle(25);
        rig.hand(1, t -> new Vec3(-0.9 + 0.4 * Math.sin(t * 2), 1.3 + 0.35 * Math.sin(t * 3), -1.3));
        rig.say(scene, 80, new BlockPos(3, 3, 6), PonderPalette.GREEN, "Arms come first, then legs. A leg lifts only while others stand");
        scene.idle(90);
        rig.hand(1, null);
        scene.idle(25);
        rig.hull(-0.35, 40);
        rig.say(scene, 70, seat, null, "%1$s and %2$s raise and lower the hull", key("raise"), key("lower")).attachKeyFrame();
        scene.idle(80);
        scene.overlay().showOutline(PonderPalette.BLUE, "parked", select.fromTo(3, 1, 6, 7, 1, 9), 70);
        rig.say(scene, 80, seat, PonderPalette.BLUE, "All the way down, the legs lock and it is parked, until you raise it again");
        scene.idle(90);
        rig.hull(0, 30);
        scene.idle(40);
        scene.markAsFinished();
    }

    static void posing(SceneBuilder scene, SceneBuildingUtil util) {
        var select = util.select(); var at = util.vector(); var world = scene.world();
        BlockPos core = new BlockPos(4, 5, 6), shoulder = new BlockPos(4, 8, 1), elbow = new BlockPos(4, 6, 1), upper = new BlockPos(4, 7, 1);
        ItemStack tool = new ItemStack(ElysiumWalkers.POSITIONER);
        scene.title("limb_positioner", "Posing Arms with the Limb Positioner");
        scene.configureBasePlate(0, 0, 9);
        scene.scaleSceneView(0.65F);
        scene.setSceneOffsetY(-2);
        scene.showBasePlate();
        Rig rig = new Rig(scene, core, select.layersFrom(1), false);
        scene.idle(10);
        world.showSection(select.fromTo(0, 1, 2, 8, 9, 8).add(select.position(4, 9, 1)), Direction.DOWN);
        scene.idle(10);
        for (int y = 8; y >= 4; y--) { world.showSection(select.position(4, y, 1), Direction.UP); scene.idle(3); }
        scene.idle(18);
        rig.stand();
        rig.push(0, 0.6, 0, -4.5);
        scene.idle(15);
        say(scene, 70, at.blockSurface(upper, Direction.WEST), "An arm hangs loose, and swings with every step").attachKeyFrame();
        scene.idle(80);
        rig.push(0, 0, 0, -2);
        scene.idle(8);
        click(scene, at.blockSurface(upper, Direction.NORTH), Pointing.RIGHT, 40, tool, false);
        rig.hold(0, true);
        scene.effects().indicateSuccess(upper);
        scene.idle(5);
        say(scene, 70, at.blockSurface(upper, Direction.WEST), "Right-click it with a Limb Positioner and it holds still, just as it is").attachKeyFrame();
        scene.idle(80);
        for (int i = 0; i < 4; i++) {
            click(scene, at.blockSurface(shoulder, Direction.NORTH), Pointing.RIGHT, 12, tool, false);
            rig.bend(0, 0, 15);
            if (i == 0) say(scene, 80, at.blockSurface(shoulder, Direction.WEST), "Right-click one of its joints to bend it, 15 degrees at a time").colored(PonderPalette.GREEN).attachKeyFrame();
            scene.idle(13);
        }
        scene.idle(20);
        for (int i = 0; i < 4; i++) {
            click(scene, at.blockSurface(elbow, Direction.NORTH).add(0, 1.4, -1.7), Pointing.RIGHT, 12, tool, true);
            rig.bend(0, 1, -15);
            if (i == 0) say(scene, 80, at.blockSurface(elbow, Direction.WEST).add(0, 1.4, -1.7), "Sneak to bend it back").colored(PonderPalette.GREEN);
            scene.idle(13);
        }
        scene.idle(30);
        rig.go(0, 0, 0.6);
        rig.say(scene, 80, core, null, "It keeps the pose while the Walker moves: for a crane, a lamp or a ladder").attachKeyFrame();
        scene.idle(45);
        rig.go(0, 0, -0.6);
        scene.idle(45);
        rig.stop();
        scene.idle(25);
        click(scene, at.blockSurface(upper, Direction.NORTH).add(0, 0.5, -0.8), Pointing.RIGHT, 30, tool, false);
        rig.hold(0, false);
        say(scene, 60, at.blockSurface(upper, Direction.WEST), "Right-click between the joints again to let it swing");
        scene.idle(70);
        scene.markAsFinished();
    }

    static void remote(SceneBuilder scene, SceneBuildingUtil util) {
        var select = util.select(); var at = util.vector(); var world = scene.world();
        BlockPos seat = new BlockPos(6, 5, 8), core = new BlockPos(6, 5, 10);
        ItemStack tool = new ItemStack(ElysiumWalkers.REMOTE);
        scene.title("remote_controller", "Driving from Afar");
        scene.configureBasePlate(0, 0, 13);
        scene.scaleSceneView(0.6F);
        scene.showBasePlate();
        Rig rig = new Rig(scene, core, select.layersFrom(1), false);
        scene.idle(10);
        world.showSection(select.layersFrom(1), Direction.DOWN);
        scene.idle(20);
        rig.stand();
        scene.idle(20);
        click(scene, at.topOf(seat), Pointing.DOWN, 40, tool, false);
        scene.effects().indicateSuccess(seat);
        scene.idle(5);
        say(scene, 80, at.blockSurface(seat, Direction.WEST), "Right-click the Pilot Controls of a standing Walker with a Remote Controller to pair the two").attachKeyFrame();
        scene.idle(90);
        Vec3 you = new Vec3(1.5, 1, 1.5);
        ElementLink<ParrotElement> bird = scene.special().createBirb(you, ParrotPose.FacePointOfInterestPose::new);
        scene.special().movePointOfInterest(Vec3.atCenterOf(seat));
        scene.idle(15);
        click(scene, you.add(0, 1.2, 0), Pointing.DOWN, 40, tool, false);
        say(scene, 80, you.add(0, 0.7, 0), "Then Right-click the air to switch it on. Your keys now go to the Walker, and you stand still").attachKeyFrame();
        scene.idle(90);
        rig.watch();
        rig.go(0.7, 0, 0);
        scene.idle(45);
        rig.go(0.4, 0, -0.9);
        scene.idle(50);
        rig.say(scene, 70, seat, PonderPalette.GREEN, "All the keys of the Pilot Controls work, up to 64 blocks away").attachKeyFrame();
        rig.go(0.3, 0, 0.9);
        scene.idle(50);
        rig.stop();
        scene.idle(30);
        click(scene, you.add(0, 1.2, 0), Pointing.DOWN, 30, tool, false);
        say(scene, 60, you.add(0, 0.7, 0), "Right-click the air again to let go");
        scene.special().changeBirbPose(bird, ParrotPose.DancePose::new);
        scene.idle(70);
        scene.markAsFinished();
    }

    static void cord(SceneBuilder scene, SceneBuildingUtil util) {
        var select = util.select(); var at = util.vector(); var world = scene.world();
        BlockPos core = new BlockPos(1, 7, 2), start = new BlockPos(2, 8, 2), end = new BlockPos(2, 2, 2), lever = new BlockPos(1, 8, 2), lamp = new BlockPos(3, 2, 2);
        Vec3 a = Vec3.atCenterOf(start).add(0, -0.1, 0), b = Vec3.atCenterOf(end).add(0.1, 0, 0);
        ItemStack tool = new ItemStack(ElysiumWalkers.CORD);
        scene.title("wire_mounts", "Carrying Redstone with Cords");
        scene.configureBasePlate(0, 0, 5);
        scene.scaleSceneView(0.8F);
        scene.setSceneOffsetY(-2);
        scene.showBasePlate();
        Rig rig = new Rig(scene, core, select.layersFrom(1), true);
        scene.idle(5);
        world.showSection(select.fromTo(0, 1, 1, 0, 6, 3), Direction.DOWN);
        scene.idle(5);
        world.showSection(select.layer(7), Direction.DOWN);
        scene.idle(5);
        for (int y = 6; y >= 2; y--) { world.showSection(select.position(3, y, 2), Direction.UP); scene.idle(3); }
        world.showSection(select.position(lever), Direction.DOWN);
        scene.idle(15);
        say(scene, 70, at.blockSurface(new BlockPos(3, 6, 2), Direction.NORTH), "Redstone can't cross a joint, because nothing there stays in its place").colored(PonderPalette.RED).attachKeyFrame();
        scene.idle(80);
        world.showSection(select.position(start), Direction.DOWN);
        scene.idle(5);
        world.showSection(select.position(end), Direction.EAST);
        scene.idle(15);
        click(scene, at.topOf(start), Pointing.DOWN, 30, tool, false);
        say(scene, 60, at.topOf(start), "With a Cord, Right-click the Wire Mount where the signal starts...").colored(PonderPalette.INPUT).attachKeyFrame();
        scene.idle(70);
        click(scene, at.centerOf(end).add(0, -0.3, 0), Pointing.UP, 30, tool, false);
        CordElement cord = new CordElement(p -> rig.seen(start, a, p), p -> rig.seen(end, b, p));
        scene.addInstruction(s -> { cord.color = DyeColor.BLACK; cord.sag = 0.3; cord.setVisible(true); cord.forceApplyFade(1); s.addElement(cord); });
        say(scene, 60, at.blockSurface(end, Direction.WEST), "...and then the one where it should come out").colored(PonderPalette.OUTPUT);
        scene.idle(70);
        lever(scene, lever);
        world.modifyBlock(start, s -> s.setValue(LinkBlock.POWERED, true), false);
        scene.effects().indicateRedstone(lever);
        scene.idle(2);
        world.modifyBlock(end, s -> s.setValue(LinkBlock.POWERED, true), false);
        world.modifyBlock(lamp, s -> s.setValue(RedstoneLampBlock.LIT, true), false);
        scene.effects().indicateRedstone(end);
        scene.idle(20);
        rig.stand();
        rig.push(0, 1.5, 0, -6);
        say(scene, 80, at.blockSurface(new BlockPos(3, 4, 2), Direction.NORTH), "The Cord follows every move, and the signal keeps its strength").attachKeyFrame();
        scene.idle(50);
        rig.push(0, -1, 0, 3);
        scene.idle(60);
        click(scene, at.topOf(start), Pointing.DOWN, 30);
        for (double s : new double[]{0.7, 1.3}) { scene.addInstruction(p -> cord.sag = s); scene.idle(12); }
        say(scene, 70, at.topOf(start).add(0, -1, 0), "An empty hand gives it more slack, for joints that move far").attachKeyFrame();
        scene.idle(80);
        click(scene, at.topOf(start), Pointing.DOWN, 30, new ItemStack(Items.DYE.pick(DyeColor.RED)), false);
        scene.addInstruction(p -> cord.color = DyeColor.RED);
        say(scene, 60, at.topOf(start), "Dye tells your lines apart");
        scene.idle(70);
        rig.say(scene, 60, end, null, "Sneak and Right-click an end with a Cord to take the line off again");
        scene.idle(70);
        scene.markAsFinished();
        rig.push(0, 1.5, 0, -5);
    }

    static void amethyst(SceneBuilder scene, SceneBuildingUtil util) {
        var select = util.select(); var at = util.vector(); var world = scene.world();
        BlockPos core = new BlockPos(3, 6, 8), lever = new BlockPos(3, 6, 6), start = new BlockPos(3, 6, 7), end = new BlockPos(5, 8, 6), gun = new BlockPos(5, 7, 6), ring = new BlockPos(5, 6, 7);
        ItemStack tool = new ItemStack(ElysiumWalkers.TUNING_FORK);
        scene.title("amethyst_links", "Signals without a Cord");
        scene.configureBasePlate(0, 0, 11);
        scene.scaleSceneView(0.65F);
        scene.setSceneOffsetY(-1);
        scene.showBasePlate();
        Rig rig = new Rig(scene, core, select.layersFrom(1), false);
        scene.idle(10);
        world.showSection(select.layers(1, 5).add(select.fromTo(3, 6, 6, 3, 6, 8)).substract(select.position(start)), Direction.DOWN);
        scene.idle(10);
        world.showSection(select.position(ring), Direction.DOWN);
        scene.idle(5);
        world.showSection(select.layersFrom(7).substract(select.position(end)), Direction.DOWN);
        scene.idle(15);
        say(scene, 70, at.blockSurface(gun, Direction.WEST), "A Cord would wind itself around a turret like this one").attachKeyFrame();
        scene.idle(80);
        world.showSection(select.position(start), Direction.DOWN);
        scene.idle(5);
        world.showSection(select.position(end), Direction.DOWN);
        scene.idle(15);
        click(scene, at.topOf(start), Pointing.DOWN, 30, tool, false);
        scene.overlay().showOutline(PonderPalette.INPUT, "start", select.position(start), 160);
        say(scene, 70, at.topOf(start), "With an Amethyst Tuning Fork, Right-click the Amethyst Link where the signal starts...").colored(PonderPalette.INPUT).attachKeyFrame();
        scene.idle(80);
        click(scene, at.topOf(end), Pointing.DOWN, 30, tool, false);
        scene.overlay().showOutline(PonderPalette.OUTPUT, "end", select.position(end), 70);
        scene.overlay().showLine(PonderPalette.OUTPUT, Vec3.atCenterOf(start), Vec3.atCenterOf(end), 70);
        say(scene, 60, at.topOf(end), "...and then the one it should reach").colored(PonderPalette.OUTPUT);
        scene.idle(75);
        rig.stand();
        rig.hold(0, true);
        scene.idle(20);
        fire(scene, rig, lever, start, end, gun);
        say(scene, 70, at.blockSurface(gun, Direction.WEST), "Both ring as one, whatever moves between them").attachKeyFrame();
        scene.idle(60);
        for (int i = 0; i < 4; i++) { rig.bend(0, 0, 14); scene.idle(6); }
        scene.idle(5);
        fire(scene, rig, lever, start, end, gun);
        scene.idle(25);
        rig.go(0.5, 0, 0);
        for (int i = 0; i < 6; i++) { rig.bend(0, 0, -14); scene.idle(6); }
        fire(scene, rig, lever, start, end, gun);
        scene.idle(25);
        rig.stop();
        scene.idle(20);
        rig.say(scene, 70, core, null, "One link can start the signal for any number of others").attachKeyFrame();
        scene.idle(80);
        scene.markAsFinished();
    }

    /** The lever down and up again; the gun answers with an arrow, along wherever it points. */
    private static void fire(SceneBuilder scene, Rig rig, BlockPos lever, BlockPos start, BlockPos end, BlockPos gun) {
        for (boolean on : new boolean[]{true, false}) {
            scene.world().modifyBlock(lever, s -> s.setValue(LeverBlock.POWERED, on), false);
            for (BlockPos p : new BlockPos[]{start, end}) scene.world().modifyBlock(p, s -> s.setValue(LinkBlock.POWERED, on), false);
            if (!on) break;
            scene.addInstruction(s -> {
                Vec3 mouth = Vec3.atCenterOf(gun).add(0, 0, -0.7), from = rig.seen(gun, mouth, 1), way = from.subtract(rig.seen(gun, Vec3.atCenterOf(gun), 1)).normalize();
                Arrow arrow = new Arrow(EntityTypes.ARROW, s.getLevel());
                arrow.setPos(from);
                arrow.setDeltaMovement(way.scale(0.7).add(0, 0.08, 0));
                arrow.setYRot((float) Math.toDegrees(Math.atan2(way.x, way.z)));
                arrow.yRotO = arrow.getYRot();
                s.getLevel().addFreshEntity(arrow);
                for (int i = 0; i < 6; i++) s.getLevel().addParticle(ParticleTypes.SMOKE, from.x, from.y, from.z, way.x * 0.05 * i, 0.02, way.z * 0.05 * i);
            });
            scene.idle(12);
        }
    }

    private Scenes() { }
}
