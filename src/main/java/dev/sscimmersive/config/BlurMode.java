package dev.sscimmersive.config;

/** The choices of the "Blurry vision" setting. */
public enum BlurMode {
    /** No blur at all. */
    OFF,
    /**
     * The animal's sharp zone (a band or a spot) stays clear and the rest of the view is softened,
     * never blurrier than {@link #PLAYABLE_SHARPNESS}. The default: it stays playable.
     */
    SHAPED,
    /** No shape: the whole view gets one even blur, never blurrier than {@link #PLAYABLE_SHARPNESS}. */
    FULL_SCREEN,
    /** The shapes with the animal's real sharpness everywhere, the sharp zone included. */
    TRUE_REALISTIC;

    /** The blurriest Shaped and Full screen get, in cycles per degree. */
    public static final float PLAYABLE_SHARPNESS = 2.0f;

    public String key() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }
}
