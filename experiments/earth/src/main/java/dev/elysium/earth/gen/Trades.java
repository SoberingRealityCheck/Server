package dev.elysium.earth.gen;

import static dev.elysium.earth.gen.Masonry.AIR;

import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * What tells one house from the next: tools and stores within, and in the yard the work that did not fit indoors, so that
 * a trade can be read from the lane. Some of it is always gone, more in a house that has fallen further.
 */
final class Trades {
    private static final BlockState HAY = Blocks.HAY_BLOCK.defaultBlockState(), LOG = Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState(), FENCE = Blocks.SPRUCE_FENCE.defaultBlockState(),
            TOP = Blocks.SPRUCE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, net.minecraft.world.level.block.state.properties.SlabType.TOP), ASHES = Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, false), FIRE = Blocks.CAMPFIRE.defaultBlockState(),
            WATER = Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 3);
    private static final Block[] BEDS = {bed("brown"), bed("gray"), bed("green"), bed("light_gray"), bed("red")};

    private static Block bed(String colour) { return Ruin.named(colour + "_bed").getBlock(); }

    private final Ruin of;
    private final Masonry pile;
    private final RandomSource r;
    private final Cottage h;
    /** The share of things that are gone. */
    private final double lost;
    /** Whether someone lives there; the fire they cook on, or what is left of it; and how many beds there are. */
    private final boolean kept;
    private final BlockState hearth;
    private int beds;

    private Trades(Ruin of, Masonry pile, RandomSource r, Cottage h) {
        this.of = of; this.pile = pile; this.r = r; this.h = h;
        kept = h.kept(of); lost = kept ? 0 : 0.1 + 0.35 * (1 - h.whole()); hearth = kept ? FIRE : ASHES;
    }

    /** Furnishes a house and its yard. @param stocked whether a chest with something in it was left */
    static void dress(Ruin of, Masonry pile, RandomSource r, Cottage h, boolean stocked) { new Trades(of, pile, r, h).all(stocked); }

    // Places in a house: t blocks along towards the hearth, b across towards the door. -------------

    private int px(int t, int b) { return h.alongX() ? h.x() + t * h.round() : h.x() + b * h.door(); }
    private int pz(int t, int b) { return h.alongX() ? h.z() + b * h.door() : h.z() + t * h.round(); }
    private Direction toHearth() { return h.alongX() ? h.round() > 0 ? Direction.EAST : Direction.WEST : h.round() > 0 ? Direction.SOUTH : Direction.NORTH; }
    private Direction toDoor() { return h.alongX() ? h.door() > 0 ? Direction.SOUTH : Direction.NORTH : h.door() > 0 ? Direction.EAST : Direction.WEST; }

    private static boolean bare(BlockState state) { return state == null || state.isAir(); }

    private boolean gone() { return r.nextDouble() < lost; }

    /** Sets something in the room if its place is free and it has something to stand on. */
    private boolean in(int t, int b, int k, BlockState state) {
        if (Math.abs(b) > h.half() - 1 || t < 2 - h.length() || t > h.length() - 2 || b > h.half() - 3 && Math.abs(t) < 2) return false;
        int px = px(t, b), pz = pz(t, b), y = h.floor() + k;
        if (h.outside(px + 0.5, pz + 0.5) > -1.01 || !bare(pile.get(px, y, pz)) || k > 1 && bare(pile.get(px, y - 1, pz))) return false;
        pile.put(px, y, pz, state);
        return true;
    }

    private int ground(int t, int b) { return of.dug(px(t, b), pz(t, b)); }

    /** Sets something in the yard, k blocks over the ground there. */
    private boolean out(int t, int b, int k, BlockState state) {
        int px = px(t, b), pz = pz(t, b), y = of.dug(px, pz) + k;
        if (!of.open(px, pz) || h.outside(px + 0.5, pz + 0.5) < 0.6 || !bare(pile.get(px, y, pz)) || k > 1 && bare(pile.get(px, y - 1, pz))) return false;
        pile.put(px, y, pz, state);
        return true;
    }

    private boolean free(int t, int b, int reach) {
        int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
        for (int i = -reach; i <= reach; i++) for (int j = -reach; j <= reach; j++) {
            int px = px(t + i, b + j), pz = pz(t + i, b + j);
            if (!of.open(px, pz) || h.outside(px + 0.5, pz + 0.5) < 0.6) return false;
            int y = of.dug(px, pz);
            low = Math.min(low, y); high = Math.max(high, y);
            if (!bare(pile.get(px, y + 1, pz))) return false;
        }
        return high - low <= Math.max(1, reach / 3);
    }

    /** A free piece of yard near the house, before it if there is one, or null. */
    private int[] yard(int reach) {
        int[] best = null;
        double least = 1e9;
        for (int t = -h.length() - 12; t <= h.length() + 12; t++) for (int b = -h.half() - 13; b <= h.half() + 13; b++) {
            double far = Math.max(Math.abs(b) - h.half(), Math.abs(t) - h.length()) - (b > 0 ? 3 : 0) + (Math.abs(t) < 3 && b > 0 ? 4 : 0) + 0.8 * r.nextDouble();
            if (far < least && free(t, b, reach)) { least = far; best = new int[]{t, b}; }
        }
        return best;
    }

    private static BlockState facing(Block block, Direction to) { return block.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, to); }
    private static BlockState furnace(Block block, Direction to) { return block.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, to); }
    private static BlockState barrel(Direction to) { return Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, to); }
    private static BlockState lying(BlockState log, Direction along) { return log.setValue(RotatedPillarBlock.AXIS, along.getAxis()); }
    private static BlockState stair(Block block, Direction to) { return block.defaultBlockState().setValue(StairBlock.FACING, to); }

    // Things more than one trade has ------------------------------------------------------------

    private void beds(int n) {
        for (int i = 0; i < n; i++) {
            int t = 3 - h.length() + 3 * i, b = 2 - h.half();
            Direction head = toDoor().getOpposite();
            int fx = px(t, b + 1), fz = pz(t, b + 1), hx = px(t, b), hz = pz(t, b), y = h.floor() + 1;
            if (gone() || h.outside(hx + 0.5, hz + 0.5) > -1.01 || !bare(pile.get(hx, y, hz)) || !bare(pile.get(fx, y, fz))) continue;
            beds++;
            BlockState bed = BEDS[r.nextInt(BEDS.length)].defaultBlockState().setValue(BedBlock.FACING, head);
            for (int part = 0; part < 2; part++) {
                int px = part == 0 ? fx : hx, pz = part == 0 ? fz : hz;
                pile.put(px, y, pz, bed.setValue(BedBlock.PART, part == 0 ? BedPart.FOOT : BedPart.HEAD));
                CompoundTag tag = new CompoundTag();
                tag.putString("id", "minecraft:bed");
                pile.tag(px, y, pz, tag);
            }
        }
    }

    private BlockState candle() { return Blocks.CANDLE.defaultBlockState().setValue(BlockStateProperties.LIT, kept); }

    /** Whoever sleeps there: those with a trade first, then a child or two. Larger houses have a bed to spare, or a stranger who takes one leaves somebody without. */
    private void people() {
        String[] work = switch (h.trade()) {
            case SMITH -> new String[]{"toolsmith", "armorer", "weaponsmith"};
            case BAKER -> new String[]{"butcher"};
            case INN, BREWER, APOTHECARY -> new String[]{"cleric"};
            case WEAVER, SHEPHERD -> new String[]{"shepherd"};
            case COOPER -> new String[]{"fisherman"};
            case CHANDLER, TANNER -> new String[]{"leatherworker"};
            case FLETCHER -> new String[]{"fletcher"};
            case MASON -> new String[]{"mason"};
            case SCRIBE -> new String[]{"librarian", "cartographer"};
            case FARM, MILLER, HOME -> new String[]{"farmer"};
            default -> new String[]{};
        };
        String from = of.decay.dust() > 0.45 ? "desert" : of.decay.green() > 0.5 ? "plains" : "taiga";
        int folk = beds > 1 && h.trade() != Trade.SMITH ? beds - 1 : beds;
        for (int n = 0; n < folk; n++) {
            CompoundTag tag = Ruin.being("villager", r), data = new CompoundTag();
            data.putString("type", "minecraft:" + from);
            data.putString("profession", "minecraft:" + (n < work.length ? work[n] : "none"));
            data.putInt("level", 1);
            tag.put("VillagerData", data);
            // One who has traded before keeps the trade they have.
            if (n < work.length) tag.putInt("Xp", 1 + r.nextInt(8));
            else if (r.nextInt(3) > 0) tag.putInt("Age", -6000 - r.nextInt(18000));
            pile.live(px(n & 1, h.half() - 2), h.floor() + 1, pz(n & 1, h.half() - 2), tag);
        }
    }

    /** Animals in a fold. */
    private void flock(int[] at, String kind, int n) {
        for (int i = 0; i < n && at != null; i++) {
            int t = at[0] + r.nextInt(3) - 1, b = at[1] + r.nextInt(3) - 1;
            CompoundTag tag = Ruin.being(kind, r);
            if (r.nextInt(4) == 0) tag.putInt("Age", -12000);
            pile.live(px(t, b), ground(t, b) + 1, pz(t, b), tag);
        }
    }

    /** A table with a bench either side. */
    private void table(int t, int b) {
        if (!in(t, b, 1, TOP)) return;
        in(t + 1, b, 1, TOP);
        if (!gone()) in(t - 1, b, 1, stair(Blocks.SPRUCE_STAIRS, toHearth().getOpposite()));
        if (!gone()) in(t + 2, b, 1, stair(Blocks.SPRUCE_STAIRS, toHearth()));
        if (r.nextInt(3) == 0) in(t, b, 2, candle());
    }

    /** Barrels along the gable, some on others. */
    private void barrels(int n) {
        for (int i = 0; i < n; i++) if (in(2 - h.length(), h.half() - 2 - i, 1, barrel(toHearth())) && r.nextInt(2) == 0) in(2 - h.length(), h.half() - 2 - i, 2, barrel(toHearth()));
    }

    /** A patch of kitchen garden with what still seeds itself, behind a low fence that has mostly gone. */
    private void garden(int reach) {
        int[] at = yard(reach + 1);
        if (at == null) return;
        Block[] grown = {Blocks.CARROTS, Blocks.POTATOES, Blocks.WHEAT};
        for (int i = -reach - 1; i <= reach + 1; i++) for (int j = -reach - 1; j <= reach + 1; j++) {
            boolean edge = Math.max(Math.abs(i), Math.abs(j)) > reach;
            int px = px(at[0] + i, at[1] + j), pz = pz(at[0] + i, at[1] + j), y = ground(at[0] + i, at[1] + j);
            if (edge) { if (of.noise.even(px, pz, 4, 731) > (kept ? 0.05 : 0.45)) out(at[0] + i, at[1] + j, 1, Blocks.COBBLESTONE_SLAB.defaultBlockState()); continue; }
            if (Math.floorMod(j, 3) == 2) { pile.put(px, y, pz, Blocks.DIRT_PATH.defaultBlockState()); continue; }
            if (of.noise.even(px, pz, 5, 732) < (kept ? 0 : 0.25 + 0.3 * of.gloom)) { pile.put(px, y, pz, Blocks.COARSE_DIRT.defaultBlockState()); continue; }
            pile.put(px, y, pz, Blocks.FARMLAND.defaultBlockState());
            pile.put(px, y + 1, pz, ((CropBlock) grown[Math.floorMod(Math.floorDiv(j, 3) + (int) (of.seed & 3), 3)]).getStateForAge(4 + r.nextInt(4)));
        }
    }

    /** A dome of brick with a mouth and cold ash in it: an oven, and larger, a kiln. */
    private void dome(double radius, BlockState skin) {
        int reach = (int) Math.ceil(radius);
        int[] at = yard(reach);
        if (at == null) return;
        int foot = ground(at[0], at[1]);
        double open = r.nextDouble() * 6.28, broken = r.nextInt(3) == 0 && !kept ? 0.6 : 2;
        for (int i = -reach; i <= reach; i++) for (int j = -reach; j <= reach; j++) for (int k = -1; k <= reach + 2; k++) {
            double d = Math.hypot(Math.hypot(i, j), Math.max(0, k - 1) * 0.85);
            int px = px(at[0] + i, at[1] + j), pz = pz(at[0] + i, at[1] + j);
            if (d > radius || k / radius > broken + 0.3 * of.noise.at(px, pz, 2, 733)) continue;
            double ahead = i * Math.cos(open) + j * Math.sin(open), aside = Math.abs(-i * Math.sin(open) + j * Math.cos(open));
            boolean hollow = d < radius - 1.1 && k > 0 || k > 0 && k < 3 && ahead > 0 && aside < 0.7;
            // A smoke hole.
            if (i == 0 && j == 0 && k > 1) hollow = true;
            pile.put(px, foot + k, pz, hollow ? k == 1 && i == 0 && j == 0 ? hearth : AIR : of.noise.hash(px + k, pz, 734) < 0.12 ? of.stone.rubble() : skin);
        }
    }

    /** Two posts and a beam, with something hung from it to dry. */
    private void rack(BlockState hung) {
        int[] at = yard(2);
        if (at == null) return;
        for (int i = -2; i <= 2; i++) {
            if (Math.abs(i) == 2) for (int k = 1; k <= 2; k++) out(at[0] + i, at[1], k, FENCE);
            int px = px(at[0] + i, at[1]), pz = pz(at[0] + i, at[1]), y = ground(at[0], at[1]) + 3;
            pile.put(px, y, pz, lying(LOG, toHearth()));
            if (Math.abs(i) < 2 && !gone()) pile.put(px, y - 1, pz, hung);
        }
    }

    /** Things stacked like shot: three, two, one. */
    private void heap(BlockState what, int across) {
        int[] at = yard(1);
        if (at == null) return;
        for (int k = 1; k <= across; k++) for (int i = 0; i <= across - k; i++) for (int j = 0; j <= 1; j++) if (k == 1 || !gone()) out(at[0] - 1 + i, at[1] + j, k, what);
    }

    /** The hearth of a house where people lived. */
    private void hearth() {
        in(h.length() - 3, 0, 1, hearth);
        if (!gone()) in(h.length() - 3, -2, 1, Blocks.CAULDRON.defaultBlockState());
    }

    private void all(boolean stocked) {
        int back = 1 - h.half() + 1, end = h.length() - 3;
        Direction away = toHearth().getOpposite();
        switch (h.trade()) {
            case SMITH -> {
                // An open front, so that the forge is seen from the lane.
                for (int t = 2; t < h.length() - h.half() + 1; t++) for (int k = 1; k <= 3; k++) {
                    int px = px(t, h.half()), pz = pz(t, h.half());
                    if (!bare(pile.get(px, h.floor() + k, pz)) && Math.floorMod(t, 4) != 0) pile.put(px, h.floor() + k, pz, AIR);
                }
                in(end, 0, 1, hearth);
                in(end, 2, 1, furnace(Blocks.BLAST_FURNACE, away)); in(end, -2, 1, furnace(Blocks.BLAST_FURNACE, away));
                in(end - 3, 0, 1, facing(kept ? Blocks.ANVIL : r.nextInt(3) == 0 ? Blocks.DAMAGED_ANVIL : Blocks.CHIPPED_ANVIL, toDoor()));
                in(end - 3, -3, 1, WATER);
                in(end - 5, back, 1, Blocks.SMITHING_TABLE.defaultBlockState());
                in(end - 6, back, 1, Blocks.GRINDSTONE.defaultBlockState().setValue(BlockStateProperties.ATTACH_FACE, net.minecraft.world.level.block.state.properties.AttachFace.FLOOR));
                heap(Blocks.COAL_BLOCK.defaultBlockState(), 2);
                barrels(1);
            }
            case BAKER -> {
                dome(3.2, Blocks.BRICKS.defaultBlockState());
                hearth();
                in(end, 2, 1, furnace(Blocks.SMOKER, away)); in(end, -3, 1, furnace(Blocks.SMOKER, away));
                for (int t = -2; t <= 2; t++) in(t, -1, 1, TOP);
                in(2 - h.length(), back, 1, HAY); in(3 - h.length(), back, 1, Blocks.COMPOSTER.defaultBlockState());
                barrels(3);
            }
            case INN -> {
                hearth();
                for (int t = 5 - h.length(); t < end - 3; t += 5) { table(t, 1); if (h.half() > 4) table(t, -2); }
                barrels(4);
                in(2 - h.length(), back, 1, Blocks.BREWING_STAND.defaultBlockState());
                beds(2);
                // A rail and a trough for horses.
                int[] at = yard(2);
                if (at != null) {
                    for (int i = -2; i <= 2; i++) out(at[0] + i, at[1] + 1, 1, FENCE);
                    out(at[0] - 1, at[1] - 1, 1, WATER); out(at[0], at[1] - 1, 1, WATER); out(at[0] + 2, at[1] - 1, 1, HAY);
                }
                heap(barrel(toDoor()), 3);
            }
            case WEAVER -> {
                hearth();
                in(-3, back, 1, facing(Blocks.LOOM, toDoor())); in(3, back, 1, facing(Blocks.LOOM, toDoor()));
                BlockState[] cloth = {Ruin.named("brown_wool"), Ruin.named("light_gray_wool"), Ruin.named("white_wool"), Ruin.named("yellow_wool")};
                for (int i = 0; i < 4; i++) in(2 - h.length(), back + i, 1, cloth[r.nextInt(4)]);
                rack(cloth[3]); rack(cloth[r.nextInt(3)]);
                beds(1);
            }
            case COOPER -> {
                hearth();
                in(-2, back, 1, Blocks.CRAFTING_TABLE.defaultBlockState());
                in(1, 0, 1, lying(LOG, toHearth())); in(2, 0, 1, lying(LOG, toHearth())); in(3, 0, 1, lying(LOG, toHearth()));
                barrels(3);
                heap(barrel(toDoor()), 3); heap(barrel(toHearth()), 3); heap(lying(LOG, toDoor()), 3);
            }
            case BREWER -> {
                for (int t = end; t > end - 6; t -= 2) in(t, back, 1, r.nextInt(3) == 0 ? WATER : Blocks.CAULDRON.defaultBlockState());
                in(end, 0, 1, hearth);
                in(-3, back, 1, Blocks.BREWING_STAND.defaultBlockState());
                barrels(5);
                heap(barrel(toDoor()), 3); heap(HAY, 2);
            }
            case APOTHECARY -> {
                hearth();
                in(-1, back, 1, Blocks.BREWING_STAND.defaultBlockState()); in(1, back, 1, WATER);
                BlockState[] pots = {Blocks.POTTED_AZALEA.defaultBlockState(), Blocks.POTTED_FERN.defaultBlockState(), Blocks.POTTED_DEAD_BUSH.defaultBlockState(), Blocks.POTTED_RED_MUSHROOM.defaultBlockState(), Blocks.POTTED_ALLIUM.defaultBlockState()};
                for (int i = 0; i < 4; i++) if (in(2 - h.length(), back + i, 1, Blocks.BOOKSHELF.defaultBlockState())) in(2 - h.length(), back + i, 2, pots[r.nextInt(5)]);
                garden(3);
                beds(1);
            }
            case CHANDLER -> {
                hearth();
                for (int t = -3; t <= 3; t++) if (in(t, back, 1, TOP) && !gone()) in(t, back, 2, candle().setValue(BlockStateProperties.CANDLES, 1 + r.nextInt(4)));
                in(end - 2, 1, 1, Blocks.CAULDRON.defaultBlockState());
                in(2 - h.length(), 0, 1, Blocks.HONEYCOMB_BLOCK.defaultBlockState()); in(2 - h.length(), 1, 1, Blocks.HONEYCOMB_BLOCK.defaultBlockState());
                barrels(2);
                beds(1);
            }
            case FLETCHER -> {
                hearth();
                in(-2, back, 1, Blocks.FLETCHING_TABLE.defaultBlockState()); in(-1, back, 1, Blocks.CRAFTING_TABLE.defaultBlockState());
                for (int n = 0; n < 2; n++) { int[] at = yard(1); if (at != null) { out(at[0], at[1], 1, HAY); out(at[0], at[1], 2, Blocks.TARGET.defaultBlockState()); } }
                heap(lying(Blocks.STRIPPED_BIRCH_LOG.defaultBlockState(), toDoor()), 2);
                beds(1);
            }
            case MASON -> {
                hearth();
                in(-2, back, 1, facing(Blocks.STONECUTTER, toDoor()));
                heap(of.stone.wall()[0], 3); heap(of.stone.trim(), 2);
                // A pillar half carved.
                int[] at = yard(1);
                if (at != null) for (int k = 1; k <= 4; k++) out(at[0], at[1], k, k < 3 ? of.stone.carved() : of.stone.wall()[0]);
                beds(1);
            }
            case SCRIBE -> {
                hearth();
                in(0, back, 1, facing(Blocks.LECTERN, toDoor())); in(3, back, 1, Blocks.CARTOGRAPHY_TABLE.defaultBlockState());
                for (int i = 0; i < 2 * h.half() - 3; i++) if (in(2 - h.length(), back + i, 1, Blocks.BOOKSHELF.defaultBlockState()) && !gone()) in(2 - h.length(), back + i, 2, r.nextInt(3) == 0 ? facing(Blocks.CHISELED_BOOKSHELF, toHearth()) : Blocks.BOOKSHELF.defaultBlockState());
                beds(1);
            }
            case HOME -> { hearth(); table(-1, 0); beds((kept ? 2 : 1) + r.nextInt(3)); barrels(r.nextInt(3)); if (!gone()) garden(2 + r.nextInt(2)); if (kept) in(end, 3, 1, Blocks.COMPOSTER.defaultBlockState()); }
            case FARM -> { hearth(); table(-1, 0); beds(kept ? 3 : 2); barrels(2); garden(4); heap(HAY, 3); in(end, 3, 1, Blocks.COMPOSTER.defaultBlockState()); if (kept) fold(4, r.nextBoolean() ? "cow" : "pig"); }
            case SHEPHERD -> {
                hearth(); beds(1); in(-3, back, 1, facing(Blocks.LOOM, toDoor()));
                rack(Ruin.named("white_wool"));
                fold(4 + r.nextInt(2), "sheep");
            }
            case BEEKEEPER -> {
                hearth(); beds(1); barrels(2); table(-1, 0);
                for (int n = 0; n < 3 + r.nextInt(3); n++) { int[] at = yard(1); if (at != null && out(at[0], at[1], 1, FENCE)) out(at[0], at[1], 2, facing(Blocks.BEEHIVE, toDoor())); }
                garden(3);
            }
            case WOODCUTTER -> {
                hearth(); beds(1); in(-2, back, 1, Blocks.CRAFTING_TABLE.defaultBlockState());
                BlockState bark = (of.decay.green() > 0.5 ? Blocks.OAK_LOG : Blocks.SPRUCE_LOG).defaultBlockState();
                for (int n = 0; n < 3; n++) heap(lying(bark, n % 2 == 0 ? toDoor() : toHearth()), 3);
                int[] at = yard(1);
                if (at != null) out(at[0], at[1], 1, bark);
                // Charcoal was burnt under turf.
                dome(3.4, Blocks.COARSE_DIRT.defaultBlockState());
            }
            case POTTER -> {
                hearth(); beds(1);
                dome(4.3, Blocks.BRICKS.defaultBlockState());
                heap(Blocks.CLAY.defaultBlockState(), 3); heap(Blocks.TERRACOTTA.defaultBlockState(), 2);
                for (int t = -3; t <= 3; t++) if (in(t, back, 1, TOP) && !gone()) in(t, back, 2, Blocks.FLOWER_POT.defaultBlockState());
            }
            case TANNER -> {
                hearth(); beds(1);
                // Pits in two rows, some still full.
                int[] at = yard(3);
                if (at != null) for (int i = -3; i <= 3; i++) for (int j = -1; j <= 1; j++) {
                    int px = px(at[0] + i, at[1] + j), pz = pz(at[0] + i, at[1] + j), y = ground(at[0], at[1]);
                    pile.put(px, y, pz, Math.floorMod(i, 2) == 0 && j != 0 ? r.nextInt(3) == 0 ? Blocks.CAULDRON.defaultBlockState() : WATER : of.stone.rubble());
                    pile.put(px, y - 1, pz, of.stone.rubble());
                }
                rack(Ruin.named("brown_wool")); rack(Ruin.named("brown_wool"));
                barrels(2);
            }
            case MILLER -> { hearth(); beds(2); barrels(4); heap(HAY, 3); in(end, 3, 1, Blocks.COMPOSTER.defaultBlockState()); }
        }
        if (kept) {
            if (beds == 0) beds(h.trade() == Trade.SMITH ? 3 : 1);
            people();
        }
        if (stocked) for (int t = -h.length() + 3; t < h.length() - 3; t++) if (in(t, back, 1, Blocks.CHEST.defaultBlockState())) {
            of.store(pile, r, px(t, back), h.floor() + 1, pz(t, back), Blocks.CHEST.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, toDoor()), "chest", h.trade().chest());
            break;
        }
    }

    /** A round fold of dry stone with a gap for the flock. */
    private void fold(int radius, String kind) {
        int[] at = yard(radius + 1);
        if (at == null) return;
        double gap = r.nextDouble() * 6.28;
        for (int i = -radius - 1; i <= radius + 1; i++) for (int j = -radius - 1; j <= radius + 1; j++) {
            double d = Math.hypot(i, j), a = Math.atan2(j, i);
            int px = px(at[0] + i, at[1] + j), pz = pz(at[0] + i, at[1] + j);
            // A kept fold is shut with hurdles.
            boolean mouth = Math.abs(Math.atan2(Math.sin(a - gap), Math.cos(a - gap))) * radius < 1.6;
            if (Math.abs(d - radius) > (kept ? 0.75 : 0.6) || mouth && !kept) continue;
            if (mouth) { out(at[0] + i, at[1] + j, 1, HAY); out(at[0] + i, at[1] + j, 2, HAY); continue; }
            double stands = kept ? 2 : 2.6 * of.noise.even(px, pz, 5, 735);
            for (int k = 0; k < 2; k++) if (k == 0 || stands > 0.9) out(at[0] + i, at[1] + j, k + 1, of.worn(px, k, pz));
        }
        if (kept) flock(at, kind, 3 + r.nextInt(4));
    }
}
