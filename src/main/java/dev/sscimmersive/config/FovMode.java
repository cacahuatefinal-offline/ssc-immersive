package dev.sscimmersive.config;

import java.util.Locale;

/** The choices of the "Field of view" setting. */
public enum FovMode {
    /**
     * The player's own FOV plus the animal's difference from Minecraft's default (a wolf at 80 adds
     * 10, a rabbit at 100 adds 30). The default: the player's own preference stays the base.
     */
    ADDED,
    /** Exactly the animal's FOV, whatever the player's own setting. */
    EXACT,
    /** The player's FOV is never changed. */
    OFF;

    /** Minecraft's default FOV, which the animals' FOV values are compared with. */
    public static final double NORMAL_FOV = 70;

    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }
}
