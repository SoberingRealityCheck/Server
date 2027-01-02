package dev.elysium.pottery.clay;

/**
 * One dip or pour of glaze.
 *
 * @param depth  how much of the pot's wall is covered, from the rim down: 0 to 1
 * @param tilt   a dip held crooked: the line goes this much (share of the wall) up and down around the pot
 * @param angle  which side hangs lowest, or where a pour landed, in turns
 * @param width  share of the way round that is covered: 1 for a dip, less for a pour
 * @param inside whether the inside gets it too
 * @param thick  1 for one dip
 */
public record Coat(Glaze glaze, float depth, float tilt, float angle, float width, boolean inside, float thick) {}
