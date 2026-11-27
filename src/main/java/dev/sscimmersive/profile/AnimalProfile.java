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
 * @param sharpness      how sharp the animal sees and where (for the "Blurry vision" blur), or
 *                       null for sight as sharp as the screen
 * @param shortSight     short sight on land (far things blurry, close things sharp; never
 *                       underwater), or null for none
 * @param echolocation   seeing by echoes (bats), or null for none
 * @param attention      the creatures the animal notices (prey or predators), or null for none
 * @param harshDaylight  how much worse bright light is for it with the True Realistic switch on,
 *                       or null for nothing extra
 * @param fieldOfView    the animal's field of view in degrees, or null to keep the player's own
 * @param nightSight     night vision strength, 0 (none) to 1 (like the potion)
 */
public record AnimalProfile(String name, float @Nullable [] colourMatrix, float saturation,
                            @Nullable ColourField colourField, float duskColourLoss, float daylightGlare,
                            @Nullable KeenHearing keenHearing, float dryingHaze, float waterEyes,
                            @Nullable Heat heat, @Nullable Sharpness sharpness, @Nullable ShortSight shortSight,
                            @Nullable Echolocation echolocation, @Nullable Attention attention,
                            @Nullable HarshDaylight harshDaylight, @Nullable Float fieldOfView, float nightSight) {

    /**
     * Bright light at its real harshness for eyes built for the dark (the bat), only with the True
     * Realistic switch on: sight gets blurrier the brighter it is, daylight stays more washed out,
     * and the eyes take longer to get used to it.
     *
     * @param sharpness    sharpness (cycles per degree) in full sunlight, as an extra blur over the
     *                     whole view (what echolocation keeps clear stays clear)
     * @param washout      extra lasting glare in full sun, 0 to 1
     * @param adaptSeconds seconds the eyes take to get used to brighter light (normally 5)
     */
    public record HarshDaylight(float sharpness, float washout, float adaptSeconds) {
    }

    /**
     * Creatures that catch the animal's eye (its prey, or its predators): they keep their real
     * colour and stay sharp while the rest of the view is the animal's. Grows with instinct, and
     * with hunger for hunters.
     *
     * @param entities entity type ids it notices
     * @param tags     entity type tags it notices (written "#namespace:path" in the file)
     * @param profiles other players it notices, by the animal profile of their SSC form (written
     *                 "@namespace:profile" in the file, e.g. "@ssc_immersive:canine")
     * @param moving   it notices anything that moves, whatever it is (the spider)
     * @param hunter   hunger sharpens its attention too (hunters, not prey animals)
     */
    public record Attention(java.util.Set<net.minecraft.util.Identifier> entities,
                            java.util.Set<net.minecraft.util.Identifier> tags, java.util.Set<String> profiles,
                            boolean moving, boolean hunter) {
    }

    /**
     * Echolocation as a clear sound bubble: what is near is clear even through blurry eyes (the
     * echoes give a sharp picture of it), fading back to the eyes' own blur farther away. It only
     * shows when there is blur to clear.
     *
     * @param clearWithin  blocks within which everything is clear
     * @param range        blocks by which the eyes' blur is back
     * @param farSharpness sharpness (cycles per degree) of things beyond the bubble in Shaped and
     *                     Full screen, instead of the playable limit there (near things are clear,
     *                     so far ones can be blurrier); 0 = the usual blur
     */
    public record Echolocation(float clearWithin, float range, float farSharpness) {
    }
    public static final float[] IDENTITY = {1, 0, 0, 0, 1, 0, 0, 0, 1};

    /** Where in the view an animal sees sharpest (fixed to the screen, as the retina is to the head). */
    public enum SharpShape {
        /** A horizontal band through the middle of the view (the visual streak of grazing prey). */
        BAND,
        /** A spot in the centre (the area centralis of cats). */
        SPOT,
        /** A band with a weaker spot in it. */
        BAND_AND_SPOT
    }

    /**
     * How sharply the animal sees, in cycles per degree (a human sees about 60; a screen shows about
     * 8). The mod turns these into blur for the player's screen size and field of view.
     *
     * @param shape     where the view is sharpest
     * @param zoneSize  size of the sharp zone, 1 = normal, smaller = narrower
     * @param sharpZone sharpness inside the sharp zone
     * @param edges     sharpness outside it
     * @param wholeView sharpness across the whole view, for the even "Full screen" blur
     * @param trueRealistic whether the "True Realistic" choice applies to this animal; if not, it
     *                      gets the Shaped blur there instead (the bat, until its echolocation
     *                      can stand in for its eyes)
     */
    public record Sharpness(SharpShape shape, float zoneSize, float sharpZone, float edges, float wholeView,
                            boolean trueRealistic) {
    }

    /**
     * Short sight on land: far things blur, close things stay sharp. Underwater there is no blur.
     *
     * @param sharpness    sharpness of far things, in cycles per degree
     * @param clearWithin  blocks within which everything is sharp
     * @param blurryBeyond blocks beyond which things are fully blurred
     */
    public record ShortSight(float sharpness, float clearWithin, float blurryBeyond) {
    }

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
