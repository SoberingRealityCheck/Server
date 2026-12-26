package dev.elysium.flight;

import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/**
 * Test-only mod: moves the joined player in a straight line at a set speed and
 * reports how far ahead the client has terrain.
 *
 * It reads the file named by -Delysium.flight=..., holding one line
 * "label blocksPerSecond x0 x1 y z". A new label starts a new leg. The position
 * follows the wall clock, so a slow client does not slow the flight.
 */
public class Flight implements ClientModInitializer {
    private String label = "";
    private double speed, x0, x1, y, z;
    private long start, lastReport;
    private int received, ticks;
    private boolean flying;

    @Override
    public void onInitializeClient() {
        Path control = Path.of(System.getProperty("elysium.flight"));
        ClientChunkEvents.CHUNK_LOAD.register((level, chunk) -> received++);
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (mc.level == null || mc.player == null) return;
            if (++ticks % 10 == 0) read(control);
            long now = System.nanoTime();
            double dir = Math.signum(x1 - x0);
            if (flying) {
                double done = speed * (now - start) / 1e9;
                if (done >= Math.abs(x1 - x0)) flying = false;
                mc.player.setPos(x0 + dir * Math.min(done, Math.abs(x1 - x0)), y, z);
                mc.player.setDeltaMovement(0, 0, 0);
            }
            if (now - lastReport >= 1_000_000_000L) {
                report(mc, dir, (now - lastReport) / 1e9);
                lastReport = now;
            }
        });
    }

    private void read(Path control) {
        try {
            if (!Files.exists(control)) return;
            String[] f = Files.readString(control).trim().split(" ");
            if (f.length != 6 || f[0].equals(label)) return;
            label = f[0];
            speed = Double.parseDouble(f[1]);
            x0 = Double.parseDouble(f[2]);
            x1 = Double.parseDouble(f[3]);
            y = Double.parseDouble(f[4]);
            z = Double.parseDouble(f[5]);
            flying = speed > 0;
            start = System.nanoTime();
        } catch (Exception e) {
            System.out.println("[FLIGHT] bad control file: " + e);
        }
    }

    private boolean has(Minecraft mc, int cx, int cz) {
        return mc.level.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, false) != null;
    }

    private void report(Minecraft mc, double dir, double seconds) {
        int cx = mc.player.chunkPosition().x(), cz = mc.player.chunkPosition().z();
        // Chunks of unbroken terrain ahead, in the narrowest of three columns.
        int ahead = 0;
        while (ahead < 16 && dir != 0
                && has(mc, cx + (int) dir * (ahead + 1), cz - 4)
                && has(mc, cx + (int) dir * (ahead + 1), cz)
                && has(mc, cx + (int) dir * (ahead + 1), cz + 4)) ahead++;
        int near = 0;
        for (int i = -8; i <= 8; i++)
            for (int j = -8; j <= 8; j++)
                if (has(mc, cx + i, cz + j)) near++;
        System.out.printf("[FLIGHT] leg=%s flying=%b x=%.0f ahead=%d near=%d recv=%.0f fps=%d%n",
                label, flying, mc.player.getX(), ahead, near * 100 / 289, received / seconds, mc.getFps());
        received = 0;
    }
}
