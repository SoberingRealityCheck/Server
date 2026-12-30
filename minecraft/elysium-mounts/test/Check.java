import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;

/** For Stage's `call`: what the pictures cannot show. */
public final class Check {
    public static String run(ServerPlayer p, String what) {
        var level = p.level();
        var near = p.getBoundingBox().inflate(80);
        AbstractHorse h = level.getEntitiesOfClass(AbstractHorse.class, near, AbstractHorse::isTamed).stream().min(java.util.Comparator.comparingDouble(p::distanceToSqr)).orElse(null);
        switch (what) {
            case "monsters": return level.getEntitiesOfClass(LivingEntity.class, near, e -> e instanceof net.minecraft.world.entity.monster.zombie.Husk).stream().map(e -> e.getType() + " " + e.getHealth() + String.format(" at %.1f %.1f, rider at %.1f %.1f", e.getX(), e.getZ(), p.getX(), p.getZ())).toList().toString();
            case "far": return h == null ? "no mount" : String.format("%.1f blocks away", h.distanceTo(p));
            case "save": {                               // a full bag, written out and read back into a second animal
                SlotAccess slot = h.getSlot(500 + 8);
                if (slot == null) return "FAIL no ninth slot";
                slot.set(new ItemStack(Items.DIAMOND, 7));
                TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
                h.saveWithoutId(out);
                AbstractHorse two = (AbstractHorse) h.getType().create(level, EntitySpawnReason.LOAD);
                two.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), out.buildResult()));
                return "read back " + two.getSlot(500 + 8).get() + ", speed " + h.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED) + ", wearing " + two.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.FEET);
            }
            case "kill": h.kill(level); return "killed";
            case "dropped": return level.getEntitiesOfClass(ItemEntity.class, near).stream().map(e -> e.getItem().toString()).toList().toString();
        }
        return "?";
    }
}
