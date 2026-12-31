package dev.elysium.cloaks.client;

import dev.elysium.cloaks.BackSlot;
import dev.elysium.cloaks.CloakItem;
import dev.elysium.cloaks.Cut;
import dev.elysium.cloaks.ElysiumCloaks;
import dev.elysium.cloaks.HoodPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.Slot;

import java.util.List;

/** The small see-through arrow on a cloak in the back slot that raises and lowers its hood. It gives way while something is held on the cursor. */
public final class HoodButton {
    /** The size of the part that can be clicked, the top right quarter of the slot, where the icon leaves room. The arrow in it is smaller. */
    private static final int SIZE = 8, ACROSS = 8;

    private HoodButton() {}

    /** The back slot of a screen, if there is a cloak in it. */
    public static Slot slot(List<Slot> slots) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || CloakItem.worn(mc.player) != Cut.CLOAK) return null;
        List<Slot> own = mc.player.inventoryMenu.slots;
        for (int i = 0; i < own.size() && i < slots.size(); i++) {
            // the creative screen shows the player's own slots, each in another's clothes
            if (own.get(i) instanceof BackSlot.InMenu) return slots.get(i).getItem() == own.get(i).getItem() ? slots.get(i) : null;
        }
        return null;
    }

    /** At: from the corner of the screen's window. */
    public static boolean over(Slot slot, double x, double y) {
        return slot != null && x >= slot.x + ACROSS && x < slot.x + ACROSS + SIZE && y >= slot.y && y < slot.y + SIZE;
    }

    public static void draw(GuiGraphicsExtractor graphics, Slot slot, boolean lit) {
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, ElysiumCloaks.id("hood_" + (up() ? "lower" : "raise") + (lit ? "_lit" : "")), slot.x + ACROSS, slot.y, SIZE, SIZE);
    }

    public static Component says() { return Component.translatable("gui.elysium_cloaks.hood_" + (up() ? "lower" : "raise")); }

    public static void press() {
        boolean up = !up();
        CloakItem.hood(Minecraft.getInstance().player, up);
        ClientPlayNetworking.send(new HoodPayload(up));
    }

    private static boolean up() { return CloakItem.hoodUp(BackSlot.get(Minecraft.getInstance().player)); }
}
