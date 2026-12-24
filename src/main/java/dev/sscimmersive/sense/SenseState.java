package dev.sscimmersive.sense;

import dev.sscimmersive.compat.OtherMods;
import dev.sscimmersive.config.BlurMode;
import dev.sscimmersive.config.FovMode;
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

    /** Share of the full effect per stage: stage 0, 1, 2, final. */
    private static final float[] STAGE_STRENGTH = {0.15f, 0.40f, 0.70f, 1.0f};
    /** SSC's transformation screen effect fades out over 5 seconds (StaticParams.TRANSFORM_FX_DURATION_OUT). */
    private static final int HOLD_TICKS = 5 * 20;
    private static final int FADE_TICKS = 4 * 20;
    /**
     * How long colour takes to follow the light for the dusk effect: it fades over 2 seconds going
     * into darkness, but comes back within half a second in brighter light (cones work at once in
     * bright light; it is adapting to the dark that is slow). Otherwise leaving a cave would look grey.
     */
    private static final int DARKEN_TICKS = 2 * 20;
    private static final int BRIGHTEN_TICKS = 10;
    /** Light (0-1) at or above which colour is complete, and at or below which the dusk loss is complete. */
    private static final float BRIGHT = 0.6f;
    private static final float DARK = 0.15f;
    /** The Nether and the End have no sky light, but they are dim rather than pitch dark. */
    private static final float NO_SKY_LIGHT = 0.5f;
    /** Sunlight at the eyes is smoothed over half a second, so walking under leaves doesn't flicker. */
    private static final int SUN_TICKS = 10;
    /** Eyes adapt to brighter light in about 5 seconds (the dazzle fades) and to darkness in about 30. */
    private static final int LIGHT_ADAPT_TICKS = 5 * 20;
    private static final int DARK_ADAPT_TICKS = 30 * 20;
    /** Glare that stays in full sun once the eyes have adapted, as a share of the full dazzle. */
    private static final float LASTING_GLARE = 0.25f;
    /**
     * Torchlight, lava and other block light count for this share of sunlight at the same light
     * level: dimmer than the sun, but enough to dazzle eyes used to the dark.
     */
    private static final float TORCH_LIGHT = 0.7f;
    /** The dazzle from stepping out of darkness into torchlight, as a share of the sun's. */
    private static final float TORCH_DAZZLE = 0.8f;
    /** Halos around lights while the eyes are used to the dark, as a share of the animal's glare. */
    private static final float NIGHT_HALO = 0.6f;
    /** Attention follows instinct and hunger over 2 seconds. */
    private static final int FOCUS_TICKS = 2 * 20;
    /** Attention at final stages, which have no instinct bar, as if instinct were this full. */
    private static final float SETTLED_FOCUS = 0.6f;
    /** True Feral's scent trails appear and fade over half a second; colour makes room for them as fast. */
    private static final int SNIFF_TICKS = 10;
    /** Hunger starts sharpening a hunter's attention below 7 drumsticks (14 of 20) and is full at 3 (6). */
    private static final int HUNGRY_BELOW = 14;
    private static final int STARVING_AT = 6;
    /** The drying haze follows the air bubbles smoothly over half a second. */
    private static final int DRYNESS_TICKS = 10;
    /** Water eyes see this much farther underwater at full strength (on top of a clear view at once). */
    private static final float WATER_EYES_FOG = 0.5f;
    /** Short sight comes back over a second after leaving the water (it is gone at once underwater). */
    private static final int SHORT_SIGHT_RETURN_TICKS = 20;

    private final Fader colour = new Fader();
    private final Fader field = new Fader();
    private final Fader dusk = new Fader();
    private final Fader fov = new Fader();
    private final Fader night = new Fader();
    private final Fader glare = new Fader();
    private final Fader hearing = new Fader();
    private final Fader drying = new Fader();
    private final Fader waterEyes = new Fader();
    private final Fader heatHaze = new Fader();
    private final Fader heatPain = new Fader();
    private final Fader blur = new Fader();
    private final Fader shortSight = new Fader();
    private final Fader echo = new Fader();
    private final Fader torchGlare = new Fader();
    private final Fader attention = new Fader();
    /** Every effect's on/off fader (stage, instinct, switch), in the order stepAll takes targets. */
    private final Fader[] effects = {colour, field, dusk, fov, night, glare, hearing, drying, waterEyes, heatHaze, heatPain,
            blur, shortSight, echo, torchGlare, attention};
    /** How focused the animal is: instinct, or hunger for hunters, whichever is higher (0-1), smoothed. */
    private final Fader focus = new Fader();
    /** 1 while following scents with True Feral: its scents are told apart by colour, so the animal's colour vision steps back. */
    private final Fader sniffing = new Fader();
    /** Block light at the player's eyes (torches, lava, glowstone...), 0-1, smoothed like the sunlight. */
    private final Fader blockLight = new Fader();
    /** 1 on land, 0 with the eyes underwater: short sight is gone at once underwater and returns over a second on land. */
    private final Fader onLand = new Fader();
    /** 0 when moist, 1 when dried out: the air bubbles missing while out of water. */
    private final Fader dryness = new Fader();
    /** 0 in daylight or bright light, 1 in darkness; follows the light at the player's eyes slowly. */
    private final Fader darkness = new Fader();
    /** Sunlight at the player's eyes, 0-1 (sky light by time of day and weather; no lightning flashes). */
    private final Fader sunlight = new Fader();
    /**
     * The light the eyes are used to: catches up quickly when it gets brighter, slowly when darker.
     * Sunlight, and block light too while "Glare from torches and lava" is on.
     */
    private final Fader adapted = new Fader();
    /** True until the first tick in a world, so joining a world in daylight doesn't dazzle. */
    private boolean fresh = true;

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
            for (Fader effect : effects) {
                effect.reset();
            }
            HeatSense.INSTANCE.reset();
            dryness.reset();
            onLand.reset();
            darkness.reset();
            sunlight.reset();
            blockLight.reset();
            focus.reset();
            sniffing.reset();
            adapted.reset();
            fresh = true;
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
        BlockPos eyes = BlockPos.ofFloored(player.getEyePos());
        darkness.keep();
        float darknessNow = darknessAt(client.world, eyes);
        darkness.step(darknessNow, darknessNow < darkness.value() ? 1f / BRIGHTEN_TICKS : 1f / DARKEN_TICKS);
        float sun = client.world.getDimension().hasSkyLight() ? skyLight(client.world, eyes, false) : 0;
        float block = client.world.getLightLevel(LightType.BLOCK, eyes) / 15f;
        sunlight.keep();
        blockLight.keep();
        adapted.keep();
        if (fresh) {
            sunlight.set(sun);
            blockLight.set(block);
            adapted.set(eyeLight(sun, block));
            fresh = false;
        }
        sunlight.step(sun, 1f / SUN_TICKS);
        blockLight.step(block, 1f / SUN_TICKS);
        float light = eyeLight(sunlight.value(), blockLight.value());
        AnimalProfile.HarshDaylight harsh = harshDaylight();
        float lightAdapt = harsh != null ? 1f / (harsh.adaptSeconds() * 20) : 1f / LIGHT_ADAPT_TICKS;
        adapted.step(light, adapted.value() < light ? lightAdapt : 1f / DARK_ADAPT_TICKS);
        // Out of water, missing air bubbles mean drying out (SSC's axolotl breathes water: its air
        // drains on land and refills in water). Underwater, missing air is drowning, not drying.
        float dry = player.isSubmergedInWater() || player.getMaxAir() <= 0 ? 0
                : 1 - player.getAir() / (float) player.getMaxAir();
        dryness.keep();
        dryness.step(MathHelper.clamp(dry, 0, 1), 1f / DRYNESS_TICKS);
        focus.keep();
        focus.step(focusNow(player, shown), 1f / FOCUS_TICKS);
        sniffing.keep();
        sniffing.step(SensesConfig.get().scentColours && OtherMods.sniffing() ? 1 : 0, 1f / SNIFF_TICKS);
        onLand.keep();
        onLand.step(player.isSubmergedInWater() ? 0 : 1, 1f / SHORT_SIGHT_RETURN_TICKS, 1);
        HeatSense.INSTANCE.tick(client.world, player, shown == null ? null : shown.heat());

        SscBridge.FormInfo form = SscBridge.form(player);
        lastInfo = form;
        Identifier formId = form == null ? null : form.id();
        if (lastForm != null && formId != null && !formId.equals(lastForm)) {
            hold = HOLD_TICKS;
        }
        if (formId != null) {
            lastForm = formId;
        }
        for (Fader effect : effects) {
            effect.keep();
        }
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
            if (allOff()) {
                shown = profile;
            } else {
                stepAll(new float[effects.length]);
                return;
            }
        }
        if (shown == null) {
            stepAll(new float[effects.length]);
            return;
        }
        SensesConfig config = SensesConfig.get();
        lastInstinct = config.instinctGrowth ? SscBridge.localInstinct() : 0;
        float strength = strength(form.stage(), form.stages(), lastInstinct);
        float colourTarget = config.colourVision && shown.colourMatrix() != null ? strength : 0;
        float fieldTarget = config.colourField && shown.colourField() != null ? strength : 0;
        float duskTarget = config.duskColour && shown.duskColourLoss() > 0 ? strength : 0;
        float fovTarget = config.fieldOfViewMode != FovMode.OFF && shown.fieldOfView() != null ? strength : 0;
        // Forms that already have night vision (an Apoli power, or the potion) get none from us.
        boolean ownNightVision = SscBridge.hasOwnNightVision(player) || player.hasStatusEffect(StatusEffects.NIGHT_VISION);
        float nightTarget = config.nightSight && !ownNightVision ? shown.nightSight() * strength : 0;
        float glareTarget = config.daylightGlare && shown.daylightGlare() > 0 ? strength : 0;
        float hearingTarget = config.keenHearing && shown.keenHearing() != null ? strength : 0;
        float dryingTarget = config.dryingHaze && shown.dryingHaze() > 0 ? strength : 0;
        float waterEyesTarget = config.waterEyes && shown.waterEyes() > 0 ? strength : 0;
        float heatHazeTarget = config.heatHaze && shown.heat() != null ? strength : 0;
        float heatPainTarget = config.heatPain && shown.heat() != null ? strength : 0;
        boolean blurOn = config.blurryVision != BlurMode.OFF;
        float blurTarget = blurOn && shown.sharpness() != null ? strength : 0;
        float shortSightTarget = blurOn && shown.shortSight() != null ? strength : 0;
        float echoTarget = config.echolocation && shown.echolocation() != null ? strength : 0;
        float torchGlareTarget = config.torchGlare && shown.daylightGlare() > 0 ? strength : 0;
        float attentionTarget = config.preyAndPredators && shown.attention() != null ? strength : 0;
        stepAll(colourTarget, fieldTarget, duskTarget, fovTarget, nightTarget, glareTarget, hearingTarget,
                dryingTarget, waterEyesTarget, heatHazeTarget, heatPainTarget, blurTarget, shortSightTarget, echoTarget,
                torchGlareTarget, attentionTarget);
    }

    /** Moves every effect's fader toward its target, in the order of {@link #effects}. */
    private void stepAll(float... targets) {
        float step = 1f / FADE_TICKS;
        for (int i = 0; i < effects.length; i++) {
            effects[i].step(targets[i], step);
        }
    }

    private boolean allOff() {
        for (Fader effect : effects) {
            if (!effect.isOff()) {
                return false;
            }
        }
        return true;
    }

    /** The heat haze right now, 0 to 1. */
    public float heatHaze(float tickDelta) {
        return MathHelper.clamp(heatHaze.get(tickDelta) * HeatSense.INSTANCE.haze(tickDelta), 0, 1);
    }

    /** Pain from heat and burns right now, 0 to 1. */
    public float heatPain(float tickDelta) {
        return MathHelper.clamp(heatPain.get(tickDelta) * HeatSense.INSTANCE.pain(tickDelta), 0, 1);
    }

    /** The heartbeat that drives the pain throb, 0 to 1. */
    public float heartbeat(float tickDelta) {
        return HeatSense.INSTANCE.beat(tickDelta);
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
    private static float darknessAt(ClientWorld world, BlockPos pos) {
        float block = world.getLightLevel(LightType.BLOCK, pos) / 15f;
        float sky = world.getDimension().hasSkyLight() ? skyLight(world, pos, true) : NO_SKY_LIGHT;
        return 1 - smooth(DARK, BRIGHT, Math.max(block, sky));
    }

    /**
     * Sky light at a position, 0-1, weighted by time of day and weather. Lightning brightens the sky
     * for the dusk effect, but not for glare: flashing glare in a storm would strobe.
     */
    private static float skyLight(ClientWorld world, BlockPos pos, boolean withLightning) {
        // getSkyBrightness goes from 0.2 (night) to 1.0 (day), lower in rain and storms.
        float daylight = withLightning && world.getLightningTicksLeft() > 0 ? 1
                : MathHelper.clamp((world.getSkyBrightness(1f) - 0.2f) / 0.8f, 0, 1);
        return world.getLightLevel(LightType.SKY, pos) / 15f * daylight;
    }

    private static float smooth(float from, float to, float x) {
        float t = MathHelper.clamp((x - from) / (to - from), 0, 1);
        return t * t * (3 - 2 * t);
    }

    /**
     * How strongly sunlight dazzles right now, 0 to 1: a little all the time in full sun, and much
     * more while the eyes are still used to less light (the first seconds after leaving the dark).
     */
    public float daylightGlare(float tickDelta) {
        if (shown == null) {
            return 0;
        }
        float sun = sunlight.get(tickDelta);
        AnimalProfile.HarshDaylight harsh = harshDaylight();
        float lasting = (LASTING_GLARE + (harsh == null ? 0 : harsh.washout())) * smooth(0.6f, 1.0f, sun);
        float dazzle = Math.max(0, sun - adapted.get(tickDelta));
        return MathHelper.clamp(glare.get(tickDelta) * shown.daylightGlare() * (lasting + dazzle), 0, 1);
    }

    /**
     * The dazzle alone, 0 to 1: how much brighter the sun is than what the eyes are used to, times
     * the animal's glare. It overexposes the whole view for the first seconds after leaving the dark,
     * on top of {@link #daylightGlare}, which only washes out the bright parts.
     */
    public float daylightDazzle(float tickDelta) {
        if (shown == null) {
            return 0;
        }
        float dazzle = Math.max(0, sunlight.get(tickDelta) - adapted.get(tickDelta));
        return MathHelper.clamp(glare.get(tickDelta) * shown.daylightGlare() * dazzle, 0, 1);
    }

    /**
     * The light the eyes take in: sunlight, or block light (torches, lava...) when brighter and
     * "Glare from torches and lava" is on.
     */
    private static float eyeLight(float sun, float block) {
        return SensesConfig.get().torchGlare ? Math.max(sun, TORCH_LIGHT * block) : sun;
    }

    /**
     * Dazzle from torchlight, lava and other block light, 0 to 1: how much brighter it is than what
     * the eyes are used to, beyond what the sun alone explains (that part is the daylight dazzle).
     * Strong when stepping from the dark into a lit room; gone once the eyes have adapted.
     */
    public float torchDazzle(float tickDelta) {
        if (shown == null) {
            return 0;
        }
        float sun = sunlight.get(tickDelta);
        float used = adapted.get(tickDelta);
        float light = eyeLight(sun, blockLight.get(tickDelta));
        float all = Math.max(0, light - used);
        float fromBlocks = Math.max(0, all - Math.max(0, sun - used));
        // Eyes judge brightness by ratio: from darkness, a lit room is nearly as big a jump as the
        // sun, so the dazzle is measured against how bright it now is.
        float relative = fromBlocks / Math.max(light, 0.25f);
        return MathHelper.clamp(torchGlare.get(tickDelta) * shown.daylightGlare() * TORCH_DAZZLE * relative, 0, 1);
    }

    /**
     * Halos around lights while the eyes are used to the dark, 0 to 1: lava, glowstone and
     * torch-lit openings glow and spill their colour onto darker surroundings. Fades as the eyes
     * get used to the light.
     */
    public float nightGlare(float tickDelta) {
        if (shown == null) {
            return 0;
        }
        float darkAdapted = 1 - smooth(0.05f, 0.4f, adapted.get(tickDelta));
        return MathHelper.clamp(torchGlare.get(tickDelta) * shown.daylightGlare() * NIGHT_HALO * darkAdapted, 0, 1);
    }

    /**
     * How focused the animal is right now, before smoothing: its instinct (read directly from SSC,
     * since attention is instinct itself), or, for hunters, its hunger, whichever is higher.
     */
    private static float focusNow(ClientPlayerEntity player, @Nullable AnimalProfile profile) {
        if (profile == null || profile.attention() == null) {
            return 0;
        }
        // Final stages have no instinct bar (SSC keeps it at 0): a settled animal, always somewhat
        // aware of its prey or predators, more when hungry. Primalstinct gives such forms an instinct
        // of their own: from settled to fully focused as it fills.
        float primal = OtherMods.primalInstinct(player);
        float instinct = primal >= 0 ? MathHelper.lerp(primal, SETTLED_FOCUS, 1)
                : SscBridge.localHasNoInstinct(player) ? SETTLED_FOCUS
                : MathHelper.clamp(SscBridge.localInstinct(), 0, 1);
        float hunger = 0;
        if (profile.attention().hunter()) {
            int food = player.getHungerManager().getFoodLevel();
            hunger = MathHelper.clamp((HUNGRY_BELOW - food) / (float) (HUNGRY_BELOW - STARVING_AT), 0, 1);
        }
        return Math.max(instinct, hunger);
    }

    /**
     * How strongly prey and predators stand out right now, 0 to 1: the stage's share (grown with
     * instinct between stages, faded on form changes and the switch) times the animal's focus.
     */
    public float attention(float tickDelta) {
        return MathHelper.clamp(attention.get(tickDelta) * focus.get(tickDelta), 0, 1);
    }

    /** The shown profile's prey or predators, or null for none. */
    public AnimalProfile.@Nullable Attention attentionProfile() {
        return shown == null ? null : shown.attention();
    }

    /** For tests and debugging: instinct or hunger, whichever is higher, 0-1. */
    public float focus(float tickDelta) {
        return focus.get(tickDelta);
    }

    /**
     * The shown animal's harsh daylight, only while the True Realistic switch and daylight glare
     * are on (null otherwise).
     */
    public AnimalProfile.@Nullable HarshDaylight harshDaylight() {
        SensesConfig config = SensesConfig.get();
        return shown == null || !config.trueRealistic || !config.daylightGlare ? null : shown.harshDaylight();
    }

    /** Sunlight at the eyes, 0-1, smoothed. */
    public float sunlight(float tickDelta) {
        return sunlight.get(tickDelta);
    }

    /** For tests and debugging: the light the eyes are used to, 0-1. */
    public float adaptedLight(float tickDelta) {
        return adapted.get(tickDelta);
    }

    /** For tests and debugging: block light at the eyes, 0-1. */
    public float blockLight(float tickDelta) {
        return blockLight.get(tickDelta);
    }

    /** How hazy the view is from drying out right now, 0 (moist, or no drying for this animal) to 1. */
    public float dryingHaze(float tickDelta) {
        if (shown == null) {
            return 0;
        }
        return MathHelper.clamp(drying.get(tickDelta) * shown.dryingHaze() * dryness.get(tickDelta), 0, 1);
    }

    /** For tests and debugging: 0 (moist) to 1 (dried out), from the air bubbles while out of water. */
    public float dryness(float tickDelta) {
        return dryness.get(tickDelta);
    }

    /** How water-adapted the eyes are right now, 0 (normal) to 1: underwater visibility is full at once. */
    public float waterEyes() {
        return shown == null ? 0 : MathHelper.clamp(waterEyes.value() * shown.waterEyes(), 0, 1);
    }

    /** How much farther water fog reaches with water eyes: 1 = normal. */
    public float waterFogFactor() {
        return 1 + WATER_EYES_FOG * waterEyes();
    }

    /** How far the sharpness blur is applied right now (stage, instinct, switch), 0 to 1. */
    public float blurStrength(float tickDelta) {
        return blur.get(tickDelta);
    }

    /** The shown profile's sharpness, or null for sight as sharp as the screen. */
    public AnimalProfile.@Nullable Sharpness sharpness() {
        return shown == null ? null : shown.sharpness();
    }

    /** How far short sight is applied right now, 0 to 1: 0 underwater, where water eyes see clearly. */
    public float shortSightStrength(float tickDelta) {
        return shortSight.get(tickDelta) * onLand.get(tickDelta);
    }

    /** The shown profile's short sight on land, or null for none. */
    public AnimalProfile.@Nullable ShortSight shortSight() {
        return shown == null ? null : shown.shortSight();
    }

    /** How far echolocation clears what is near right now (stage, instinct, switch), 0 to 1. Day and night alike. */
    public float echolocation(float tickDelta) {
        return echolocationProfile() == null ? 0 : echo.get(tickDelta);
    }

    /** The shown profile's echolocation, or null for none. */
    public AnimalProfile.@Nullable Echolocation echolocationProfile() {
        return shown == null ? null : shown.echolocation();
    }

    /** The shown profile's hearing, or null for normal hearing. */
    public AnimalProfile.@Nullable KeenHearing keenHearing() {
        return shown == null ? null : shown.keenHearing();
    }

    /** How far keen hearing is applied right now (stage, instinct, fading), 0 to 1. */
    public float keenHearingStrength() {
        return hearing.value();
    }

    /** How far the colour filter (matrix and saturation) is applied, 0 to 1. */
    public float colourStrength(float tickDelta) {
        return colour.get(tickDelta) * (1 - sniffing.get(tickDelta));
    }

    /** How far the colour field (less colour in the lower part of the view) is applied, 0 to 1. */
    public float colourFieldStrength(float tickDelta) {
        return field.get(tickDelta) * (1 - sniffing.get(tickDelta));
    }

    /** How much colour is lost to darkness right now, 0 (none) to 1 (grey). */
    public float duskColourLoss(float tickDelta) {
        if (shown == null) {
            return 0;
        }
        return MathHelper.clamp(dusk.get(tickDelta) * shown.duskColourLoss() * darkness.get(tickDelta), 0, 1)
                * (1 - sniffing.get(tickDelta));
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
        // Added to the player's own FOV by default; exactly the animal's only if chosen. While
        // fading out after switching off, it fades from the added value.
        double animal = shown.fieldOfView();
        double target = SensesConfig.get().fieldOfViewMode == FovMode.EXACT ? animal
                : playerFov + (animal - FovMode.NORMAL_FOV);
        return MathHelper.lerp(blend, playerFov, MathHelper.clamp(target, 30.0, 110.0));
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
}
