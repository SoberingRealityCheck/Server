import net.minecraft.client.Minecraft;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;

/** For Stage's `call`, with pears.txt. */
public final class Pears {
    private static double z;
    private static int tick;
    private static float mine, its;

    public static String run(ServerPlayer p, String what) {
        String[] a = what.split(" ");
        LivingEntity mount = p.getVehicle() instanceof LivingEntity v ? v : null;
        switch (a[0]) {
            case "start":                                       // from here on `end` counts
                p.setHealth(p.getMaxHealth());
                if (mount != null) mount.setHealth(mount.getMaxHealth());
                z = p.getZ(); tick = Minecraft.getInstance().player.tickCount; mine = p.getHealth(); its = mount == null ? 0 : mount.getHealth();
                return "started, armor " + p.getArmorValue() + (mount == null ? "" : ", mount's armor " + mount.getArmorValue());
            case "end": {
                int t = Minecraft.getInstance().player.tickCount - tick;
                return String.format("%s: %.1f blocks in %d ticks, %.1f a second; lost %.2f of %.0f%s", what.substring(4), p.getZ() - z, t, (p.getZ() - z) * 20 / t, mine - p.getHealth(), mine,
                        mount == null ? "" : String.format(", mount %.2f of %.0f", its - mount.getHealth(), its));
            }
            case "pick": {                                      // pick MAIN OFF: a survival player right-clicks a ripe one
                var level = p.level();
                var ground = p.blockPosition().offset(3, 0, 0);
                level.setBlock(ground.below(), Blocks.SAND.defaultBlockState(), 18);
                level.setBlock(ground, pear().defaultBlockState().setValue(BlockStateProperties.AGE_3, 3), 18);
                p.setItemInHand(InteractionHand.MAIN_HAND, item(a[1]));
                p.setItemInHand(InteractionHand.OFF_HAND, item(a[2]));
                p.setHealth(p.getMaxHealth());
                p.invulnerableTime = 0;
                float was = p.getHealth();
                var hit = new BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(ground), Direction.WEST, ground, false);
                p.gameMode.useItemOn(p, level, p.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
                var drops = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(ground).inflate(3));
                String out = what + ": lost " + (was - p.getHealth()) + ", age now " + level.getBlockState(ground).getValue(BlockStateProperties.AGE_3) + ", dropped " + drops.stream().map(e -> e.getItem().toString()).toList()
                        + ", wear " + p.getMainHandItem().getDamageValue();
                drops.forEach(net.minecraft.world.entity.Entity::discard);
                level.setBlock(ground, Blocks.AIR.defaultBlockState(), 18);
                p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                p.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
                return out;
            }
        }
        return "?";
    }

    private static net.minecraft.world.level.block.Block pear() { return BuiltInRegistries.BLOCK.getValue(Identifier.parse("wilderwild:prickly_pear")); }
    private static ItemStack item(String name) { return name.equals("hand") ? ItemStack.EMPTY : new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse("minecraft:" + name))); }
}
