package dev.elysium.pottery.clay;

/** What the pot is made of. Colours are unfired, fired with air, fired in smoke. */
public enum Clay {
    BUFF(0xB9AE9C, 0xC9A57A, 0x9A8268, 1.0f, .15f),
    RED(0xA0705A, 0xA9573A, 0x6B4336, 4f, .08f),
    DARK(0x6F625A, 0x5E4436, 0x3D332F, 7f, .2f),
    WHITE(0xD8D5CD, 0xE9E2D3, 0xD9D8D2, .1f, 0f),
    SPECKLED(0xBDB3A2, 0xD3B78F, 0xAE9A80, 2f, .75f);

    public final int raw, air, smoke;
    /** Iron that gets into the glaze from below, and how many dark specks show. */
    final float iron, specks;

    Clay(int raw, int air, int smoke, float iron, float specks) { this.raw = raw; this.air = air; this.smoke = smoke; this.iron = iron; this.specks = specks; }
}
