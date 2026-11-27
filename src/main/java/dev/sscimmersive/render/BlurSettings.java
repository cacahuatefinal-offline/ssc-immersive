package dev.sscimmersive.render;

import dev.sscimmersive.config.BlurMode;
import dev.sscimmersive.config.SensesConfig;
import dev.sscimmersive.profile.AnimalProfile;
import dev.sscimmersive.sense.SenseState;

/**
 * The blur for this frame, worked out from the animal's sharpness, the "Blurry vision" choice and
 * the screen. Blur sizes are Gaussian sigmas in pixels: a sharpness of {@code c} cycles per degree
 * keeps detail down to about that size with a sigma of {@code 0.34 * pixelsPerDegree / c}. What the
 * screen itself can't show (half a cycle per pixel) is taken off, so a sharpness the screen can't
 * show anyway gives no blur, and the blur grows smoothly from there.
 *
 * <p>Pixels per degree use the animal's field of view without sprinting or the spyglass, so a
 * spyglass magnifies the world as it would for a real animal's eye.
 *
 * @param shape    0 = the same everywhere, 1 = band, 2 = spot, 3 = band and spot (the shader's codes)
 * @param zoneSize size of the sharp zone, 1 = normal
 * @param zone     blur inside the sharp zone
 * @param edge     blur outside it
 * @param far      short sight: blur of far things
 * @param farStart blocks within which short sight is sharp
 * @param farEnd   blocks beyond which short sight is fully blurred
 * @param echoFar  echolocation: blur of things beyond the clear sound bubble (the bat's own eyes)
 */
public record BlurSettings(float shape, float zoneSize, float zone, float edge, float far, float farStart, float farEnd,
                           float echoFar) {
    public static final BlurSettings NONE = new BlurSettings(0, 1, 0, 0, 0, 3, 12, 0);
    /** Below this sigma (pixels) the shader leaves a pixel as it is. */
    private static final float VISIBLE = 0.3f;
    private static final float MAX_BLUR = 60;
    private static final float SIGMA_PER_CYCLE = 0.34f;

    public boolean active() {
        return zone >= VISIBLE || edge >= VISIBLE || far >= VISIBLE || echoFar >= VISIBLE;
    }

    public static BlurSettings now(float tickDelta, int framebufferHeight, double fovDegrees) {
        BlurMode mode = SensesConfig.get().blurryVision;
        SenseState senses = SenseState.INSTANCE;
        if (mode == null || mode == BlurMode.OFF || framebufferHeight <= 0 || fovDegrees <= 0) {
            return NONE;
        }
        if (SensesConfig.get().trueRealistic) {
            mode = BlurMode.TRUE_REALISTIC;           // the master switch, unless Blurry vision is Off
        }
        float pixelsPerDegree = (float) (framebufferHeight / fovDegrees);
        float shape = 0;
        float zoneSize = 1;
        float zone = 0;
        float edge = 0;
        AnimalProfile.Sharpness sharpness = senses.sharpness();
        float strength = senses.blurStrength(tickDelta);
        if (sharpness != null && strength > 0) {
            zoneSize = sharpness.zoneSize();
            float playable = BlurMode.PLAYABLE_SHARPNESS;
            BlurMode forThisAnimal = mode == BlurMode.TRUE_REALISTIC && !sharpness.trueRealistic() ? BlurMode.SHAPED : mode;
            switch (forThisAnimal) {
                case SHAPED -> {
                    shape = code(sharpness.shape());
                    edge = sigma(Math.max(sharpness.edges(), playable), pixelsPerDegree);
                }
                case FULL_SCREEN -> {
                    zone = sigma(Math.max(sharpness.wholeView(), playable), pixelsPerDegree);
                    edge = zone;
                }
                case TRUE_REALISTIC -> {
                    shape = code(sharpness.shape());
                    zone = sigma(sharpness.sharpZone(), pixelsPerDegree);
                    edge = sigma(sharpness.edges(), pixelsPerDegree);
                }
                default -> {
                }
            }
            zone *= strength;
            edge *= strength;
        }
        float far = 0;
        float farStart = 3;
        float farEnd = 12;
        AnimalProfile.ShortSight shortSight = senses.shortSight();
        float shortStrength = senses.shortSightStrength(tickDelta);
        if (shortSight != null && shortStrength > 0) {
            float cycles = mode == BlurMode.TRUE_REALISTIC ? shortSight.sharpness()
                    : Math.max(shortSight.sharpness(), BlurMode.PLAYABLE_SHARPNESS);
            far = sigma(cycles, pixelsPerDegree) * shortStrength;
            farStart = shortSight.clearWithin();
            farEnd = Math.max(farStart + 0.5f, shortSight.blurryBeyond());
        }
        // Echolocation keeps what is near clear, so beyond it the eyes can be blurrier than the
        // playable limit (Shaped and Full screen), even in the sharp zone.
        float echoFar = 0;
        AnimalProfile.Echolocation echo = senses.echolocationProfile();
        float echoStrength = senses.echolocation(tickDelta);
        if (echo != null && echo.farSharpness() > 0 && echoStrength > 0) {
            echoFar = sigma(echo.farSharpness(), pixelsPerDegree) * echoStrength;
        }
        // True Realistic: eyes built for the dark (the bat) blur more the brighter the light; what
        // echolocation keeps clear stays clear.
        AnimalProfile.HarshDaylight harsh = senses.harshDaylight();
        float sun = senses.sunlight(tickDelta);
        if (harsh != null && sun > 0 && strength > 0) {
            float extra = sigma(harsh.sharpness(), pixelsPerDegree) * sun * strength;
            zone = (float) Math.hypot(zone, extra);
            edge = (float) Math.hypot(edge, extra);
            echoFar = (float) Math.hypot(echoFar, extra);
        }
        return new BlurSettings(shape, zoneSize, zone, edge, far, farStart, farEnd, echoFar);
    }

    /** Blur (sigma, pixels) for a sharpness in cycles per degree, minus what the screen can't show anyway. */
    static float sigma(float cyclesPerDegree, float pixelsPerDegree) {
        if (cyclesPerDegree <= 0) {
            return MAX_BLUR;
        }
        float wanted = SIGMA_PER_CYCLE * pixelsPerDegree / cyclesPerDegree;
        float screen = SIGMA_PER_CYCLE * 2;                 // the screen's own limit: half a cycle per pixel
        float extra = (float) Math.sqrt(Math.max(0, wanted * wanted - screen * screen));
        return Math.min(MAX_BLUR, extra);
    }

    private static float code(AnimalProfile.SharpShape shape) {
        return switch (shape) {
            case BAND -> 1;
            case SPOT -> 2;
            case BAND_AND_SPOT -> 3;
        };
    }
}
