import dev.elysium.mounts.ElysiumMounts;
import dev.elysium.mounts.TackSlots;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.stream.Collectors;

/** The animal's inventory, clicked as the player would: open | hover WHAT | pick, shift, throw, swapN WHAT | state. WHAT: shoes, bags, heldN, mineN (hotbar). */
public class Slots {
    public static String run(ServerPlayer p, String rest) {
        String[] a = rest.split(" ");
        AbstractHorse h = p.level().getEntitiesOfClass(AbstractHorse.class, p.getBoundingBox().inflate(12)).stream().min(java.util.Comparator.comparingDouble(p::distanceToSqr)).orElseThrow();
        if (a[0].equals("open")) { h.openCustomInventoryScreen(p); return "open " + h; }
        if (a[0].equals("state")) return "server " + tell(p.containerMenu) + " | horse wears " + h.getItemBySlot(EquipmentSlot.FEET) + " bags " + ElysiumMounts.hasBags(h)
                + " | lying " + p.level().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, p.getBoundingBox().inflate(12)).stream().map(e -> e.getItem().toString()).toList();
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            if (a[0].equals("client")) { System.out.println("[stage] Slots client " + tell(mc.player.containerMenu) + " screen " + (mc.gui.screen() == null ? "none" : mc.gui.screen().getClass().getSimpleName())); return; }
            Slot s = find(mc.player.containerMenu, a[1]);
            if (s == null) { System.out.println("[stage] Slots FAIL no slot " + a[1]); return; }
            if (a[0].equals("hover")) { hover(mc, s); return; }
            ContainerInput how = a[0].equals("pick") ? ContainerInput.PICKUP : a[0].equals("shift") ? ContainerInput.QUICK_MOVE : a[0].equals("throw") ? ContainerInput.THROW : ContainerInput.SWAP;
            mc.gameMode.handleContainerInput(mc.player.containerMenu.containerId, s.index, how == ContainerInput.SWAP ? Integer.parseInt(a[0].substring(4)) : 0, how, mc.player);
        });
        return rest;
    }

    private static Slot find(AbstractContainerMenu menu, String what) {
        int n = what.matches("[a-z]+\\d+") ? Integer.parseInt(what.replaceAll("\\D", "")) : 0;
        for (Slot s : menu.slots) {
            if (what.equals("shoes") && s instanceof TackSlots.Shoes || what.equals("bags") && s instanceof TackSlots.Bags) return s;
            if (what.startsWith("held") && s instanceof TackSlots.Held && s.getContainerSlot() == n) return s;
            if (what.startsWith("mine") && s.container instanceof net.minecraft.world.entity.player.Inventory && s.getContainerSlot() == n) return s;
        }
        return null;
    }

    private static String tell(AbstractContainerMenu menu) {
        return menu.getClass().getSimpleName() + " " + menu.slots.size() + " carried " + menu.getCarried() + " " + menu.slots.stream().filter(Slot::isActive).filter(s -> s.hasItem() || s instanceof TackSlots.Shoes || s instanceof TackSlots.Bags)
                .map(s -> (s instanceof TackSlots.Shoes ? "SHOES" : s instanceof TackSlots.Bags ? "BAGS" : s instanceof TackSlots.Held ? "held" : "") + s.index + "=" + s.getItem()).collect(Collectors.joining(", "))
                + " room " + menu.slots.stream().filter(s -> s instanceof TackSlots.Held && s.isActive()).count();
    }

    /** Puts the mouse over it. */
    private static void hover(Minecraft mc, Slot s) {
        try {
            var screen = net.minecraft.client.gui.screens.inventory.AbstractContainerScreen.class;
            var left = screen.getDeclaredField("leftPos"); var top = screen.getDeclaredField("topPos");
            left.setAccessible(true); top.setAccessible(true);
            double k = mc.getWindow().getGuiScale();
            for (String axis : new String[]{"xpos", "ypos"}) {
                var f = net.minecraft.client.MouseHandler.class.getDeclaredField(axis);
                f.setAccessible(true);
                f.setDouble(mc.mouseHandler, ((axis.equals("xpos") ? left.getInt(mc.gui.screen()) + s.x : top.getInt(mc.gui.screen()) + s.y) + 8) * k);
            }
        } catch (ReflectiveOperationException e) { System.out.println("[stage] Slots FAIL " + e); }
    }
}
