package dev.elysium.fauna.client;

import dev.elysium.fauna.Forms;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipFile;

/** Draws the texture of every animal of some regions, each beside the one it is painted on. usage: Sheet OUT.png ECO,ECO MODS_DIR... */
public final class Sheet {
    private static final Map<String, String> OWN = Map.ofEntries(Map.entry("elysium_mounts:elk", "elysium_fauna:textures/entity/skins/deer_elk.png"), Map.entry("minecraft:bat", "minecraft:textures/entity/bat/bat.png"), Map.entry("minecraft:horse", "minecraft:textures/entity/horse/horse_brown.png"),
            Map.entry("minecraft:donkey", "minecraft:textures/entity/horse/donkey.png"), Map.entry("minecraft:goat", "minecraft:textures/entity/goat/goat.png"),
            Map.entry("minecraft:salmon", "minecraft:textures/entity/fish/salmon.png"), Map.entry("minecraft:rabbit", "minecraft:textures/entity/rabbit/rabbit_brown.png"),
            Map.entry("naturalist:duck", "naturalist:textures/entity/duck/duck.png"), Map.entry("naturalist:snail", "naturalist:textures/entity/snail/brown.png"),
            Map.entry("naturalist:butterfly", "naturalist:textures/entity/butterfly/monarch.png"), Map.entry("wilderwild:butterfly", "wilderwild:textures/entity/butterfly/butterfly_monarch.png"),
            Map.entry("naturalist:firefly", "naturalist:textures/entity/firefly.png"), Map.entry("naturalist:bass", "naturalist:textures/entity/bass.png"),
            Map.entry("crittersandcompanions:snail", "crittersandcompanions:textures/entity/snail_1.png"), Map.entry("crittersandcompanions:roly_poly", "crittersandcompanions:textures/entity/roly_poly_1.png"),
            Map.entry("crittersandcompanions:stag_beetle", "crittersandcompanions:textures/entity/stag_beetle_1.png"), Map.entry("crittersandcompanions:stick_bug", "crittersandcompanions:textures/entity/stick_bug_1.png"),
            Map.entry("ambient_creatures:raccoon", "ambient_creatures:textures/entity/raccoon/adult_raccoon.png"));

    public static void main(String[] a) throws Exception {
        List<ZipFile> jars = new ArrayList<>();
        for (int i = 2; i < a.length; i++) {
            File f = new File(a[i]);
            for (File j : f.isDirectory() ? f.listFiles((d, n) -> n.endsWith(".jar")) : new File[] {f}) jars.add(new ZipFile(j));
        }
        var load = Forms.class.getDeclaredMethod("load");
        load.setAccessible(true);
        load.invoke(null);
        var byRegion = Forms.class.getDeclaredField("BY_REGION");
        byRegion.setAccessible(true);
        var looks = com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(Forms.class.getResourceAsStream("/data/elysium_fauna/species.json"))).getAsJsonObject();
        List<Object[]> cells = new ArrayList<>();
        for (String eco : a[1].split(",")) for (var e : ((Map<Integer, Map<String, List<Forms.Form>>>) byRegion.get(null)).get(Integer.parseInt(eco)).entrySet()) for (Forms.Form f : e.getValue()) {
            String[] id = e.getKey().split(":");
            String base = OWN.getOrDefault(e.getKey(), id[0] + ":textures/entity/" + (id[0].equals("sealife") ? "fish/" : "") + id[1] + ".png");
            if (f.skin() != null) base = looks.getAsJsonObject("elysium_fauna:" + f.skin()).get("texture").getAsString();
            BufferedImage own = read(jars, base), from = f.coat().texture() == null ? own : read(jars, f.coat().texture());
            if (from == null) { System.out.println("no texture " + base + " for " + f.id()); continue; }
            int w = from.getWidth(), h = from.getHeight();
            BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            int[] px = from.getRGB(0, 0, w, h, null, 0, w);
            Paint.coat(px, w, h, f, 2, "");
            out.setRGB(0, 0, w, h, px, 0, w);
            cells.add(new Object[] {f.id().substring(14), own == null ? from : own, out});
        }
        int S = 110, C = 8;
        BufferedImage sheet = new BufferedImage(C * (2 * S + 12), (cells.size() + C - 1) / C * (S + 18), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sheet.createGraphics();
        g.setColor(new Color(0x5a6e5a));
        g.fillRect(0, 0, sheet.getWidth(), sheet.getHeight());
        g.setFont(new Font("SansSerif", Font.PLAIN, 11));
        for (int i = 0; i < cells.size(); i++) {
            int x = i % C * (2 * S + 12), y = i / C * (S + 18);
            g.setColor(Color.WHITE);
            g.drawString((String) cells.get(i)[0], x + 3, y + 12);
            for (int k = 0; k < 2; k++) {
                BufferedImage t = (BufferedImage) cells.get(i)[1 + k];
                double s = Math.min((double) S / t.getWidth(), (double) S / t.getHeight());
                g.drawImage(t, x + k * (S + 3), y + 16, (int) (t.getWidth() * s), (int) (t.getHeight() * s), null);
            }
        }
        ImageIO.write(sheet, "png", new File(a[0]));
    }

    private static BufferedImage read(List<ZipFile> jars, String id) throws Exception {
        String path = "assets/" + id.replaceFirst(":", "/");
        for (ZipFile z : jars) {
            var e = z.getEntry(path);
            if (e != null) try (InputStream in = z.getInputStream(e)) { return ImageIO.read(in); }
        }
        return null;
    }
}
