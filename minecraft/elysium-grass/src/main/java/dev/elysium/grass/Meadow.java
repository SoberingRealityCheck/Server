package dev.elysium.grass;

/**
 * What the grass is like at a place. Everything comes from ranges and seeded
 * noise, steered by what varies by region: the grass tint (hand-written per
 * region, and it follows the seasons), the biome, and regions.json.
 */
record Meadow(float height, float cards, float width, float lean, float bleach, float straw, int sprite) {
    static final int SPRITES = 3; // 0 fine turf, 1 seed heads, 2 wiry bunches

    static Meadow at(int x, int z, int tint, Region region) {
        int biome = region.seed();
        float r = (tint >> 16 & 255) / 255F, g = Math.max(1, tint >> 8 & 255) / 255F;
        // red against green: about 0.45 in wet green country, above 1 in tan dry country
        float dry = smooth((r / g - 0.50F) / 0.55F);

        // each biome's own habit, picked from ranges
        float tall = range(0.75F, 1.30F, biome, 1);
        float thick = range(0.75F, 1.25F, biome, 2);
        float clump = clamp(dry * 0.8F + range(-0.15F, 0.35F, biome, 3));
        float seedy = range(0.05F, 0.45F, biome, 4);

        // the lie of the field: broad swells, then patches, then single bunches
        float swell = noise(x, z, 37F, 11);
        float patch = noise(x, z, 9F, 12);
        float bunch = noise(x, z, 2.6F, 13);

        float height = lerp(0.60F, 0.36F, dry) * tall * region.height() * lerp(0.60F, 1.45F, 0.55F * swell + 0.45F * patch);
        float even = lerp(0.70F, 1.35F, patch);
        float bunched = 2.6F * smooth((bunch - 0.48F) / 0.16F);
        float cards = lerp(3.3F, 1.9F, dry) * thick * lerp(even, bunched, clump);

        float pick = hash(x, z, 14);
        int sprite = pick < seedy * lerp(0.5F, 1.3F, swell) ? 1 : pick > 1.0F - 0.85F * dry ? 2 : 0;
        return new Meadow(height, cards, lerp(0.80F, 0.62F, dry), lerp(0.10F, 0.22F, hash(biome, 5, 5)),
                dry * range(0.5F, 1.0F, biome, 6),
                region.straw() * lerp(0.6F, 1.4F, patch), sprite);
    }

    static float lerp(float a, float b, float t) { return a + (b - a) * t; }
    static float clamp(float v) { return Math.clamp(v, 0F, 1F); }
    static float smooth(float v) { v = clamp(v); return v * v * (3F - 2F * v); }
    static float range(float a, float b, int seed, int salt) { return lerp(a, b, hash(seed, salt, 77)); }

    /** 0 to 1, the same for the same place every time. */
    static float hash(int a, int b, int c) {
        int h = a * 0x9E3779B1 ^ Integer.rotateLeft(b * 0x85EBCA77, 13) ^ c * 0xC2B2AE3D;
        h = (h ^ h >>> 15) * 0x2C1B3C6D;
        h = (h ^ h >>> 12) * 0x297A2D39;
        return ((h ^ h >>> 15) >>> 8) / (float) (1 << 24);
    }

    static float noise(int x, int z, float size, int salt) {
        double fx = x / (double) size, fz = z / (double) size;
        int ix = (int) Math.floor(fx), iz = (int) Math.floor(fz);
        float tx = smooth((float) (fx - ix)), tz = smooth((float) (fz - iz));
        return lerp(lerp(hash(ix, iz, salt), hash(ix + 1, iz, salt), tx),
                lerp(hash(ix, iz + 1, salt), hash(ix + 1, iz + 1, salt), tx), tz);
    }
}
