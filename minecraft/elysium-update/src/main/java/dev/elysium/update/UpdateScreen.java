package dev.elysium.update;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/** What the update is and how big; nothing is downloaded or changed until the player says so here. */
final class UpdateScreen extends Screen {
    private final Screen back;
    private UpdateClient.Phase shown;

    UpdateScreen(Screen back) { super(Component.translatable("elysium_update.title")); this.back = back; }

    private static Component text(String key, Object... with) { return Component.translatable("elysium_update." + key, with); }
    private static boolean launcher() { return UpdateClient.update.needsLauncher(UpdateClient.updater.installed); }

    @Override protected void init() {
        shown = UpdateClient.phase;
        int y = height - 40;
        switch (shown) {
            case FOUND -> {
                if (launcher()) one(text("back"), y, this::onClose);
                else two(text("get"), UpdateClient::load, text("later"), this::onClose, y);
            }
            case LOADING -> one(text("stop"), y, UpdateClient::cancel);
            case WAITING -> two(text("quit"), minecraft::stop, text("later"), this::onClose, y);
            case STUCK -> two(text("again"), UpdateClient::again, text("back"), this::onClose, y);
            default -> one(text("back"), y, this::onClose);
        }
    }

    private void one(Component name, int y, Runnable act) { addRenderableWidget(Button.builder(name, b -> act.run()).bounds(width / 2 - 75, y, 150, 20).build()); }
    private void two(Component a, Runnable first, Component b, Runnable second, int y) {
        addRenderableWidget(Button.builder(a, x -> first.run()).bounds(width / 2 - 154, y, 150, 20).build());
        addRenderableWidget(Button.builder(b, x -> second.run()).bounds(width / 2 + 4, y, 150, 20).build());
    }

    @Override public void tick() { if (shown != UpdateClient.phase) rebuildWidgets(); }

    @Override public void onClose() { minecraft.setScreenAndShow(back); }

    @Override public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
        super.extractRenderState(g, mx, my, delta);
        g.centeredText(font, title, width / 2, 20, 0xffffffff);
        List<Component> lines = new ArrayList<>();
        var u = UpdateClient.update;
        switch (shown) {
            case FOUND -> {
                lines.add(text("found", u.to().version(), size(u.bytes())));
                if (UpdateClient.problem != null) lines.add(text("problem", UpdateClient.problem));
                if (launcher()) lines.add(text("launcher"));
                else lines.add(text("keeps"));
                if (u.to().notes() != null && !u.to().notes().isBlank()) lines.add(Component.literal(u.to().notes()));
            }
            case LOADING -> lines.add(text("loading", size(Math.min(UpdateClient.updater.got.get(), u.bytes())), size(u.bytes())));
            case WAITING -> lines.add(text("waiting"));
            case STUCK -> lines.add(text("stuck"));
            default -> lines.add(text("looking"));
        }
        int wide = Math.min(320, width - 40), x = (width - wide) / 2, y = 48;
        for (Component line : lines) {
            for (FormattedCharSequence part : font.split(line, wide)) {
                if (y > height - 56) return;
                g.text(font, part, x, y, 0xffe0e0e0);
                y += 11;
            }
            y += 7;
        }
        if (shown == UpdateClient.Phase.LOADING && u.bytes() > 0) {
            g.outline(x, y, wide, 10, 0xffa0a0a0);
            g.fill(x + 2, y + 2, x + 2 + (int) ((wide - 4) * Math.min(1, UpdateClient.updater.got.get() / (double) u.bytes())), y + 8, 0xff9ab973);
        }
    }

    private static String size(long bytes) { return bytes < 950_000 ? Math.max(1, bytes / 1000) + " KB" : String.format(java.util.Locale.ROOT, bytes < 9_950_000 ? "%.1f MB" : "%.0f MB", bytes / 1e6); }
}
