package dev.sscimmersive.profile;

import org.jetbrains.annotations.Nullable;

/**
 * How one kind of animal senses the world, at full strength (the final stage).
 *
 * @param colourMatrix   3x3 colour matrix, row by row (output red, green, blue), or null for normal colours
 * @param saturation     colour saturation after the matrix (1 = unchanged, below 1 = washed out, above 1 = richer)
 * @param colourField    colour that changes from the bottom of the view to the top, or null for none
 * @param duskColourLoss how much colour fades in the dark, 0 (none) to 1 (grey in full darkness)
 * @param daylightGlare  how much bright sunlight dazzles, 0 (none) to 1 (strongest)
 * @param keenHearing    how much better the animal hears nearby creatures, or null for normal hearing
 * @param dryingHaze     how much the view hazes as the player dries out on land (air bubbles
 *                       draining out of water, as SSC's axolotl does), 0 (none) to 1
 * @param waterEyes      eyes made for water: underwater the view is clear at once and reaches
 *                       farther, 0 (none) to 1
 * @param heat           how the animal suffers heat, or null if heat doesn't bother it
 * @param fieldOfView    the animal's field of view in degrees, or null to keep the player's own
 * @param nightSight     night vision strength, 0 (none) to 1 (like the potion)
 */
public record AnimalProfile(String name, float @Nullable [] colourMatrix, float saturation,
                            @Nullable ColourField colourField, float duskColourLoss, float daylightGlare,
                            @Nullable KeenHearing keenHearing, float dryingHaze, float waterEyes,
                            @Nullable Heat heat, @Nullable Float fieldOfView, float nightSight) {
    public static final float[] IDENTITY = {1, 0, 0, 0, 1, 0, 0, 0, 1};

    /**
     * Better hearing of creatures (mobs and other players). At full strength (1), their sounds carry
     * twice as far and quiet ones are twice as loud (never above full volume).
     *
     * @param strength      0 (normal hearing) to 1
     * @param footstepsOnly only footsteps, felt as vibrations (spiders)
     */
    public record KeenHearing(float strength, boolean footstepsOnly) {
    }

    /**
     * Heat that bothers the animal, following SSC's own heat rules for it (biome temperature as
     * Minecraft defines it: plains 0.8, desert 2.0, snowy plains 0.0).
     *
     * @param warmAbove      biome temperature above which it is warm (mild haze)
     * @param hotAbove       biome temperature at or above which it is hot (strong haze, and pain later)
     * @param netherHot      every Nether biome counts as hot, by day and night
     * @param dayOnly        overworld biomes only bother it by day (Minecraft time 1000 to 12000)
     * @param hotDelay       seconds for the hot haze to build up (SSC waits this long before its penalty)
     * @param biomePainAfter seconds of further heat before pain begins (SSC has no pain in biomes)
     * @param warmHaze       haze strength when warm, 0 to 1
     * @param hotHaze        haze strength when hot, 0 to 1
     */
    public record Heat(float warmAbove, float hotAbove, boolean netherHot, boolean dayOnly, float hotDelay,
                       float biomePainAfter, float warmHaze, float hotHaze) {
    }

    /**
     * Colour in part of the view only. Below {@code from} (screen height, 0 = bottom, 1 = top) the
     * saturation is multiplied by {@code lowerSaturation}; above {@code to} it is unchanged; in
     * between it blends smoothly.
     */
    public record ColourField(float lowerSaturation, float from, float to) {
    }
}
