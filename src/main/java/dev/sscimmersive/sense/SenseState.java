package dev.sscimmersive.sense;

import dev.sscimmersive.config.SensesConfig;
import dev.sscimmersive.profile.AnimalProfile;
import dev.sscimmersive.profile.ProfileManager;
import dev.sscimmersive.ssc.SscBridge;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.LightType;
import org.jetbrains.annotations.Nullable;

/**
 * What the local player's senses are right now. Updated every client tick from their SSC form and
 * animal profile; the renderers and mixins only read it.
 *
 * <p>Strength comes from the stage and grows with instinct: from this stage's share toward the next
 * stage's as the instinct bar fills, so the senses are already at the next stage's strength when SSC
 * transforms the player at full instinct.
 *
 * <p>Every effect fades: after a form change it waits for SSC's own transformation effect to end
 * ({@link #HOLD_TICKS}), then blends to the new strength over {@link #FADE_TICKS}. While SSC's
 * transformation runs, everything stays still (SSC resets instinct to 0 before the form changes,
 * which would otherwise dip the senses). Switching an effect on or off in the settings fades too,
 * without the wait.
 */
public final class SenseState {
    public static final SenseState INSTANCE = new SenseState();

    /** Share of the full effect per stage (DESIGN.md): stage 0, 1, 2, final. */
    private static final float[] STAGE_STRENGTH = {0.15f, 0.40f, 0.70f, 1.0f};
    /** SSC's transformation screen effect fades out over 5 seconds (StaticParams.TRANSFORM_FX_DURATION_OUT). */
    private static final int HOLD_TICKS = 5 * 20;
    private static final int FADE_TICKS = 4 * 20;
    /** How long the eyes take to follow a change between full light and full darkness. */
    private static final int ADAPT_TICKS = 2 * 20;
    /** Light (0-1) at or above which colour is complete, and at or below which the dusk loss is complete. */
    private static final float BRIGHT = 0.6f;
    private static final float DARK = 0.15f;
    /** The Nether and the End have no sky light, but they are dim rather than pitch dark. */
    private static final float NO_SKY_LIGHT = 0.5f;

    private final Fader colour = new Fader();
    private final Fader field = new Fader();
    private final Fader dusk = new Fader();
    private final Fader fov = new Fader();
    private final Fader night = new Fader();
    /** 0 in daylight or bright light, 1 in darkness; follows the light at the player's eyes slowly. */
    private final Fader darkness = new Fader();

    /** The profile whose values are on screen. Kept while fading out, swapped only once everything is faded. */
    private @Nullable AnimalProfile shown;
    private @Nullable Identifier lastForm;
    private int hold;
    private @Nullable SscBridge.FormInfo lastInfo;
    /** The instinct (0-1) used on the last tick, for tests and debugging. */
    private float lastInstinct;

    private SenseState() {
    }

    public void tick(MinecraftClient client) {
        ClientPlayerEntity player = client.player;
        if (player == null || client.world == null) {
            colour.reset();
            field.reset();
            dusk.reset();
            fov.reset();
            night.reset();
            darkness.reset();
            shown = null;
            lastForm = null;
            lastInfo = null;
            lastInstinct = 0;
            hold = 0;
            return;
        }
        if (client.isPaused()) {
            return;
        }
        darkness.keep();
        darkness.step(darknessAt(client.world, player), 1f / ADAPT_TICKS);

        SscBridge.FormInfo form = SscBridge.form(player);
        lastInfo = form;
        Identifier formId = form == null ? null : form.id();
        if (lastForm != null && formId != null && !formId.equals(lastForm)) {
            hold = HOLD_TICKS;
        }
        if (formId != null) {
            lastForm = formId;
        }
        colour.keep();
        field.keep();
        dusk.keep();
        fov.keep();
        night.keep();
        if (hold > 0) {
            hold--;
            return;
        }
        if (SscBridge.localTransforming()) {
            return;
        }

        AnimalProfile profile = form == null ? null : ProfileManager.INSTANCE.find(form);
        if (profile != shown) {
            // Another animal (or none): fade the old senses out completely before showing the new ones.
            if (colour.isOff() && field.isOff() && dusk.isOff() && fov.isOff() && night.isOff()) {
                shown = profile;
            } else {
                stepAll(0, 0, 0, 0, 0);
                return;
            }
        }
        if (shown == null) {
            stepAll(0, 0, 0, 0, 0);
            return;
        }
        SensesConfig config = SensesConfig.get();
        lastInstinct = config.instinctGrowth ? SscBridge.localInstinct() : 0;
        float strength = strength(form.stage(), form.stages(), lastInstinct);
        float colourTarget = config.colourVision && shown.colourMatrix() != null ? strength : 0;
        float fieldTarget = config.colourField && shown.colourField() != null ? strength : 0;
        float duskTarget = config.duskColour && shown.duskColourLoss() > 0 ? strength : 0;
        float fovTarget = config.fieldOfView && shown.fieldOfView() != null ? strength : 0;
        // Forms that already have night vision (an Apoli power, or the potion) get none from us.
        boolean ownNightVision = SscBridge.hasOwnNightVision(player) || player.hasStatusEffect(StatusEffects.NIGHT_VISION);
        float nightTarget = config.nightSight && !ownNightVision ? shown.nightSight() * strength : 0;
        stepAll(colourTarget, fieldTarget, duskTarget, fovTarget, nightTarget);
    }

    private void stepAll(float colourTarget, float fieldTarget, float duskTarget, float fovTarget, float nightTarget) {
        float step = 1f / FADE_TICKS;
        colour.step(colourTarget, step);
        field.step(fieldTarget, step);
        dusk.step(duskTarget, step);
        fov.step(fovTarget, step);
        night.step(nightTarget, step);
    }

    /**
     * Share of the full effect for a stage and instinct (0-1): this stage's share, moving toward
     * the next stage's as instinct fills. The final stage has nothing to grow toward.
     */
    static float strength(int stage, int stages, float instinct) {
        float base = stageStrength(stage, stages);
        if (stage + 1 >= stages) {
            return base;
        }
        return base + (stageStrength(stage + 1, stages) - base) * MathHelper.clamp(instinct, 0, 1);
    }

    static float stageStrength(int stage, int stages) {
        if (stages <= 1) {
            return 1;
        }
        int index = Math.round(stage * (STAGE_STRENGTH.length - 1) / (float) (stages - 1));
        return STAGE_STRENGTH[MathHelper.clamp(index, 0, STAGE_STRENGTH.length - 1)];
    }

    /**
     * How dark it is at the player's eyes, from 0 (bright) to 1 (dark): the brighter of block light
     * and sky light, where sky light counts by time of day and weather. Our own night sight does not
     * change this: brighter-looking nights stay colourless, as with real night vision.
     */
    private static float darknessAt(ClientWorld world, ClientPlayerEntity player) {
        BlockPos pos = BlockPos.ofFloored(player.getEyePos());
        float block = world.getLightLevel(LightType.BLOCK, pos) / 15f;
        float sky;
        if (world.getDimension().hasSkyLight()) {
            // getSkyBrightness goes from 0.2 (night) to 1.0 (day), lower in rain and storms.
            float daylight = world.getLightningTicksLeft() > 0 ? 1
                    : MathHelper.clamp((world.getSkyBrightness(1f) - 0.2f) / 0.8f, 0, 1);
            sky = world.getLightLevel(LightType.SKY, pos) / 15f * daylight;
        } else {
            sky = NO_SKY_LIGHT;
        }
        float light = Math.max(block, sky);
        float t = MathHelper.clamp((light - DARK) / (BRIGHT - DARK), 0, 1);
        return 1 - t * t * (3 - 2 * t);
    }

    /** How far the colour filter (matrix and saturation) is applied, 0 to 1. */
    public float colourStrength(float tickDelta) {
        return colour.get(tickDelta);
    }

    /** How far the colour field (less colour in the lower part of the view) is applied, 0 to 1. */
    public float colourFieldStrength(float tickDelta) {
        return field.get(tickDelta);
    }

    /** How much colour is lost to darkness right now, 0 (none) to 1 (grey). */
    public float duskColourLoss(float tickDelta) {
        if (shown == null) {
            return 0;
        }
        return MathHelper.clamp(dusk.get(tickDelta) * shown.duskColourLoss() * darkness.get(tickDelta), 0, 1);
    }

    /** For tests and debugging: 0 (bright) to 1 (dark) at the player's eyes, as the eyes have adapted to it. */
    public float darkness(float tickDelta) {
        return darkness.get(tickDelta);
    }

    /** The shown profile's colour matrix, or null if it has none. */
    public float @Nullable [] colourMatrix() {
        return shown == null ? null : shown.colourMatrix();
    }

    public float colourSaturation() {
        return shown == null ? 1 : shown.saturation();
    }

    public AnimalProfile.@Nullable ColourField colourField() {
        return shown == null ? null : shown.colourField();
    }

    /** The field of view to use, in degrees, given the player's own setting. */
    public double fieldOfView(double playerFov, float tickDelta) {
        float blend = fov.get(tickDelta);
        if (blend <= 0 || shown == null || shown.fieldOfView() == null) {
            return playerFov;
        }
        double animal = MathHelper.clamp(shown.fieldOfView(), 30.0, 110.0);
        return MathHelper.lerp(blend, playerFov, animal);
    }

    /** Night sight strength, 0 to 1, as the night vision potion's strength. */
    public float nightSight(float tickDelta) {
        return night.get(tickDelta);
    }

    /** For tests and debugging: the instinct (0-1) used on the last tick, 0 when instinct growth is off. */
    public float instinct() {
        return lastInstinct;
    }

    /** For tests and debugging: the form seen on the last tick. */
    public @Nullable SscBridge.FormInfo lastForm() {
        return lastInfo;
    }

    public @Nullable AnimalProfile shownProfile() {
        return shown;
    }

    /** A value that moves toward a target a little each tick, read smoothly between ticks. */
    private static final class Fader {
        private float previous;
        private float current;

        void keep() {
            previous = current;
        }

        void step(float target, float step) {
            if (current < target) {
                current = Math.min(target, current + step);
            } else if (current > target) {
                current = Math.max(target, current - step);
            }
        }

        boolean isOff() {
            return current <= 0;
        }

        void reset() {
            previous = 0;
            current = 0;
        }

        float get(float tickDelta) {
            return MathHelper.lerp(tickDelta, previous, current);
        }
    }
}
