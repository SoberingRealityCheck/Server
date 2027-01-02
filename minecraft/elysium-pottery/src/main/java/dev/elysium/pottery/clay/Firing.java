package dev.elysium.pottery.clay;

/**
 * What the kiln did to one pot.
 *
 * @param heat  0 barely fired, 1 as hot as it goes
 * @param smoke 0 plenty of air, 1 starved of it
 * @param ash   how much flying ash settled on the shoulders, 0 to 1
 * @param flame which side faced the fire, in turns
 */
public record Firing(float heat, float smoke, float ash, float flame) {}
