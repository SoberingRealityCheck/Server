package dev.elysium.pottery;

import dev.elysium.pottery.clay.Firing;
import dev.elysium.pottery.clay.Noise;
import dev.elysium.pottery.clay.Pot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** Burns what it is given for a few minutes, then leaves every raw pot in the chamber fired. Nothing in it can fail, and a finished pot left inside stays as it was. */
public final class FireboxEntity extends BlockEntity implements net.minecraft.world.Clearable {
    static final int MOST = 16, LENGTH = Integer.getInteger("elysium.pottery.firing", 20 * 150), COOLING = 20 * 20;
    private int pieces, woods, ash, burnt;
    /** All the fuel's strength added up, and the smoke of each second of the firing. */
    private float strength, smoke;
    private int seconds;
    /** How hot it is now, 0 to 1, and on the client as last drawn. */
    private float hot;
    public float shown;

    public FireboxEntity(BlockPos pos, BlockState state) { super(ElysiumPottery.FIREBOX_ENTITY, pos, state); }

    public int pieces() { return pieces; }
    public int woods() { return woods; }
    public int ash() { return ash; }
    public float hot() { return hot; }
    public float part() { return Math.min(1, burnt / (float) LENGTH); }
    /** Before its block goes elsewhere: what is in it has gone along. */
    @Override public void clearContent() { ash = pieces = woods = 0; strength = 0; }
    public boolean lit() { return getBlockState().getValue(FireboxBlock.LIT); }

    boolean stoke(Player player, ItemStack fuel, int burn) {
        if (pieces >= MOST) return false;
        pieces++;
        if (fuel.is(ItemTags.LOGS) || fuel.is(ItemTags.PLANKS) || burn <= 300) woods++;
        strength += (float) Math.clamp(Math.log(burn / 100.0) / Math.log(2) / 8, .05, 1);
        level.playSound(null, worldPosition, SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, .7f, .8f);
        changed();
        return true;
    }

    boolean light(Player player) {
        if (pieces == 0) { level.playSound(null, worldPosition, SoundEvents.FLINTANDSTEEL_USE, SoundSource.BLOCKS, .6f, .6f); return false; }
        burnt = 0; seconds = 0; smoke = 0;
        level.setBlockAndUpdate(worldPosition, getBlockState().setValue(FireboxBlock.LIT, true));
        changed();
        return true;
    }

    /** The ashes of earlier firings. */
    void rake(Player player) {
        if (ash == 0 || lit()) return;
        ItemStack out = new ItemStack(ElysiumPottery.WOOD_ASH, ash);
        ash = 0;
        changed();
        if (!player.getInventory().add(out)) player.drop(out, false);
        level.playSound(null, worldPosition, SoundEvents.SAND_BREAK, SoundSource.BLOCKS, .7f, 1.2f);
    }

    /** How hot it gets: each piece adds less than the one before, and a big chamber takes more. */
    private float heat(Chamber c) {
        float h = 1 - (float) Math.exp(-strength * .45f * Math.sqrt(10f / Math.max(6, c.cells())));
        return c.closed() ? h : Math.min(.38f, h * .6f);
    }

    private void changed() { setChanged(); if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS); }

    static void tick(Level level, BlockPos pos, BlockState state, FireboxEntity e) {
        if (!state.getValue(FireboxBlock.LIT) || !(level instanceof ServerLevel server)) return;
        e.burnt++;
        if (e.burnt % 20 != 0 && e.burnt < LENGTH) return;
        Chamber c = Chamber.above(level, pos);
        e.smoke += c.smoke();
        e.seconds++;
        float heat = e.heat(c), part = e.burnt / (float) LENGTH;
        e.hot = heat * Math.min(1, .15f + part * 2.2f);
        float smoke = c.smoke();
        c.pots().forEach((at, steps) -> { if (level.getBlockEntity(at) instanceof PotEntity p && p.pot().firing() == null) p.glow(e.at(steps)); });
        c.cones().forEach((at, steps) -> { BlockState was = level.getBlockState(at), now = ConeBlock.at(was, e.at(steps)); if (now != was) level.setBlockAndUpdate(at, now); });
        for (BlockPos at : c.spies()) if (level.getBlockEntity(at) instanceof SpyEntity spy) spy.see(e.hot, smoke);
        boolean dark = smoke > .6f, hazy = smoke > .35f;
        for (BlockPos o : c.openings()) {                                                     // black smoke and a reaching flame when it is starved, white when there is some air, hardly any when it burns clean
            double x = o.getX() + .5, y = o.getY() + (level.getBlockState(o).getBlock() instanceof DamperBlock ? 1.05 : .6), z = o.getZ() + .5;
            if (dark || hazy) server.sendParticles(ParticleTypes.LARGE_SMOKE, x, y, z, dark ? 7 : 4, .15, .1, .15, .015);
            if (!dark) server.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, x, y, z, 0, 0, smoke > .1f ? .07 : .04, 0, 1);
            if (hazy && e.hot > .4f) server.sendParticles(ParticleTypes.FLAME, x, y, z, dark ? 6 : 3, .1, .1, .1, .02);
        }
        if (c.closed() && c.openings().isEmpty()) {                                          // choked: it smokes back out of the mouth
            Direction d = state.getValue(FireboxBlock.FACING);
            server.sendParticles(ParticleTypes.LARGE_SMOKE, pos.getX() + .5 + d.getStepX() * .55, pos.getY() + .6, pos.getZ() + .5 + d.getStepZ() * .55, 5, .15, .1, .15, .01);
        }
        if (e.seconds % 3 == 0) level.playSound(null, pos, SoundEvents.FIRE_AMBIENT, SoundSource.BLOCKS, .35f + .9f * e.hot, .55f + .5f * (1 - smoke));       // it roars when it draws well, and mutters when it is choked
        if (e.burnt >= LENGTH) e.finish(c, heat); else if (e.seconds % 3 == 0) e.changed(); else e.setChanged();
    }

    /** How hot it is now so many steps from the fire. */
    private float at(int steps) { return hot * (1 - .055f * Math.min(6, steps - 1)); }

    private void finish(Chamber c, float heat) {
        float smoky = smoke / Math.max(1, seconds), wood = woods / (float) Math.max(1, pieces);
        c.pots().forEach((at, steps) -> {
            if (level.getBlockEntity(at) instanceof PotEntity p && p.pot().firing() == null) p.fired(result(p.pot(), at, p.turn(), steps, heat, smoky, wood));
        });
        for (BlockPos at : c.spies()) if (level.getBlockEntity(at) instanceof SpyEntity spy) spy.see(0, 0);
        hot = 0;
        ash = Math.min(64, ash + (woods + 1) / 2);
        pieces = woods = 0; strength = 0;
        level.setBlockAndUpdate(worldPosition, getBlockState().setValue(FireboxBlock.LIT, false));
        level.playSound(null, worldPosition, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, .5f, .8f);
        changed();
    }

    /** What the fire did to one pot: nearer is hotter and ashier, and no two places are quite the same. */
    private Firing result(Pot pot, BlockPos at, float turn, int steps, float heat, float smoke, float wood) {
        long seed = pot.seed() ^ at.asLong();
        float far = Math.min(6, steps - 1), a = Noise.unit(seed, 1, 0, 0) - .5f, b = Noise.unit(seed, 2, 0, 0) - .5f;
        float h = Math.clamp(heat * (1 - .055f * far) + .07f * a, .05f, 1), s = Math.clamp(smoke + .16f * b, 0, 1), ash = Math.clamp(wood * h * (1.05f - .22f * far) * (.8f + .5f * Noise.unit(seed, 3, 0, 0)), 0, 1);
        int dx = worldPosition.getX() - at.getX(), dz = worldPosition.getZ() - at.getZ();
        float from = dx == 0 && dz == 0 ? Noise.unit(seed, 4, 0, 0) : (float) ((Math.atan2(dz, dx) + Math.toRadians(turn)) / (2 * Math.PI));
        return new Firing(h, s, ash, from - (float) Math.floor(from));
    }

    @Override public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        super.preRemoveSideEffects(pos, state);
        if (level == null) return;
        if (ash > 0) Block.popResource(level, pos, new ItemStack(ElysiumPottery.WOOD_ASH, ash));
        ash = 0;
        if (!state.getValue(FireboxBlock.LIT)) return;
        Chamber c = Chamber.above(level, pos);
        for (BlockPos at : c.pots().keySet()) if (level.getBlockEntity(at) instanceof PotEntity p) p.glow(0);
        for (BlockPos at : c.spies()) if (level.getBlockEntity(at) instanceof SpyEntity spy) spy.see(0, 0);
    }
    @Override public net.minecraft.nbt.CompoundTag getUpdateTag(net.minecraft.core.HolderLookup.Provider r) { return saveCustomOnly(r); }
    @Override public net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> getUpdatePacket() { return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this); }
    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.putInt("pieces", pieces); out.putInt("woods", woods); out.putInt("ash", ash); out.putInt("burnt", burnt); out.putInt("seconds", seconds);
        out.putFloat("strength", strength); out.putFloat("hot", hot); out.putFloat("smoke", smoke);
    }
    @Override protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        pieces = in.getIntOr("pieces", 0); woods = in.getIntOr("woods", 0); ash = in.getIntOr("ash", 0); burnt = in.getIntOr("burnt", 0); seconds = in.getIntOr("seconds", 0);
        strength = in.getFloatOr("strength", 0); hot = in.getFloatOr("hot", 0); smoke = in.getFloatOr("smoke", 0);
    }
}
