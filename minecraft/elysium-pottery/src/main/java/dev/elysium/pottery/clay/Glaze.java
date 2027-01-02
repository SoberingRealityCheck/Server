package dev.elysium.pottery.clay;

/**
 * What is in a glaze, in parts of a whole bucket. Colour isn't stored: it comes out of the kiln (see {@link Surface}).
 *
 * @param flux     how easily it melts: runs and shines, 0 to 1
 * @param ash      wood ash: streaks, and runs in rivulets, 0 to 1
 * @param milk     bone or tin: cloudy and white; blue when smoky, 0 to 1
 * @param iron     0 to 10, as potters count it. 1 is celadon, 4 honey, 8 tenmoku
 * @param copper   0 to 4. Green with air, red in smoke
 * @param cobalt   0 to 2. Blue whatever happens
 * @param manganese 0 to 4. Purple brown
 * @param craze    how badly it fits the clay: a net of fine cracks, 0 to 1
 */
public record Glaze(float flux, float ash, float milk, float iron, float copper, float cobalt, float manganese, float craze) {}
