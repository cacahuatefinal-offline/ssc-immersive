package dev.sscimmersive.sense;

import dev.sscimmersive.config.SensesConfig;
import dev.sscimmersive.profile.AnimalProfile;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.tag.BiomeTags;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.biome.Biome;
import org.jetbrains.annotations.Nullable;

/**
 * Heat for animals that suffer it (SSC's snow fox), following SSC's own rules and timers:
 *
 * <ul>
 *   <li><b>Haze:</b> mild in a warm biome by day, strong in a hot biome by day or anywhere in the
 *       Nether. The strong haze builds over the profile's {@code hot_delay} (SSC's 5 seconds before
 *       its heart penalty) and cools over 15 seconds.</li>
 *   <li><b>Pain from heat:</b> a hidden overheating level rises while it is hot; pain begins after a
 *       further {@code biome_pain_after} seconds (our own timer: SSC has no pain in biomes) and builds
 *       over a minute. Cooling lowers it again, so pain fades before the haze does.</li>
 *   <li><b>Pain from burns:</b> every real burn the player takes (SSC's fire and lava damage, any
 *       fire) deepens pain by a third; it fades 3 seconds after the last burn, over 10 seconds.</li>
 *   <li><b>Heartbeat:</b> while in pain, a heartbeat from 60 to 110 beats a minute, faster with more
 *       pain, drives the throb (and the optional heartbeat sound). Never faster than 2 beats a second.</li>
 * </ul>
 *
 * Nothing switches on or off at once, so nothing can flicker.
 */
public final class HeatSense {
    public static final HeatSense INSTANCE = new HeatSense();

    private static final int TICKS = 20;
    /** The mild (warm) haze builds over 3 seconds. */
    private static final float WARM_BUILD = 3;
    /** Everything cools down over 15 seconds. */
    private static final float COOL = 15;
    /** Pain from heat builds over a minute once it begins. */
    private static final float PAIN_BUILD = 60;
    /** Each burn adds this much pain (three burns: full). */
    private static final float BURN_PAIN = 0.34f;
    /** Burn pain holds this long after the last burn, then fades over BURN_FADE seconds. */
    private static final int BURN_HOLD_TICKS = 3 * TICKS;
    private static final float BURN_FADE = 10;
    private static final float MIN_BPM = 60;
    private static final float MAX_BPM = 110;

    private final Fader haze = new Fader();
    private final Fader overheat = new Fader();
    private final Fader burn = new Fader();
    private final Fader pain = new Fader();
    private float burnTarget;
    private int sinceBurn = Integer.MAX_VALUE;
    private double heartPhase;
    private double previousPhase;
    private float bpm = MIN_BPM;
    private @Nullable AnimalProfile.Heat heat;

    private HeatSense() {
    }

    /** Called every client tick (not while paused) with the shown profile's heat, or null. */
    void tick(ClientWorld world, ClientPlayerEntity player, AnimalProfile.@Nullable Heat heat) {
        this.heat = heat;
        haze.keep();
        overheat.keep();
        burn.keep();
        pain.keep();
        previousPhase = heartPhase;
        if (heat == null) {
            haze.step(0, 1f / (COOL * TICKS));
            overheat.step(0, 1f / (COOL * TICKS));
            burnTarget = 0;
            burn.step(0, 1f / (BURN_FADE * TICKS));
            pain.step(0, 1f / (COOL * TICKS));
            return;
        }

        // Biome heat, as SSC decides it: biome temperature, daytime, the Nether.
        RegistryEntry<Biome> biome = world.getBiome(BlockPos.ofFloored(player.getPos()));
        long time = world.getTimeOfDay() % 24000;
        boolean daytime = !heat.dayOnly() || (time >= 1000 && time <= 12000);
        float temperature = biome.value().getTemperature();
        boolean hot = (heat.netherHot() && biome.isIn(BiomeTags.IS_NETHER)) || (daytime && temperature >= heat.hotAbove());
        boolean warm = !hot && daytime && temperature > heat.warmAbove();

        float hazeTarget = hot ? heat.hotHaze() : warm ? heat.warmHaze() : 0;
        float buildSeconds = hot ? Math.max(0.5f, heat.hotDelay()) : WARM_BUILD;
        haze.step(hazeTarget, Math.max(hazeTarget, 0.01f) / (buildSeconds * TICKS), 1f / (COOL * TICKS));

        // Overheating: 0 to 1 over (hot delay + pain delay + a minute) of heat; pain is the last part.
        float total = heat.hotDelay() + heat.biomePainAfter() + PAIN_BUILD;
        overheat.step(hot ? 1 : 0, 1f / (total * TICKS), 1f / (COOL * TICKS));
        float painStart = (heat.hotDelay() + heat.biomePainAfter()) / total;
        float heatPain = smooth((overheat.value() - painStart) / (1 - painStart));

        // Burns: each real burn deepens pain; it holds a moment after the last one, then fades.
        if (sinceBurn < Integer.MAX_VALUE) {
            sinceBurn++;
        }
        if (sinceBurn > BURN_HOLD_TICKS) {
            burnTarget = Math.max(0, burnTarget - 1f / (BURN_FADE * TICKS));
        }
        burn.step(burnTarget, 1f / 10, 1f / (BURN_FADE * TICKS));

        // Pain follows the stronger of the two, rising over a second, easing off over a few.
        pain.step(Math.max(heatPain, burn.value()), 1f / TICKS, 1f / (4 * TICKS));

        // The heartbeat, faster with more pain.
        bpm = MathHelper.lerp(pain.value(), MIN_BPM, MAX_BPM);
        heartPhase += bpm / 60.0 / TICKS;
        if (Math.floor(heartPhase) > Math.floor(previousPhase) && pain.value() > 0.05f
                && SensesConfig.get().heartbeatSound && SensesConfig.get().heatPain) {
            float volume = 0.25f + 0.45f * pain.value();
            MinecraftClient.getInstance().getSoundManager().play(PositionedSoundInstance.master(SoundEvents.ENTITY_WARDEN_HEARTBEAT, 1.0f, volume));
        }
    }

    /** Called when the local player takes fire damage (any burn: SSC's heat damage, fire, lava). */
    public void burned() {
        if (heat == null) {
            return;
        }
        burnTarget = Math.min(1, burnTarget + BURN_PAIN);
        sinceBurn = 0;
    }

    void reset() {
        haze.reset();
        overheat.reset();
        burn.reset();
        pain.reset();
        burnTarget = 0;
        sinceBurn = Integer.MAX_VALUE;
        heat = null;
    }

    /** The heat haze, 0 to 1 (before the switch and stage strength). */
    float haze(float tickDelta) {
        return haze.get(tickDelta);
    }

    /** Pain from heat and burns, 0 to 1 (before the switch and stage strength). */
    float pain(float tickDelta) {
        return pain.get(tickDelta);
    }

    /**
     * The heartbeat, 0 to 1: rises quickly on each beat and relaxes before the next. Smooth (no
     * jumps), so the throb never flashes.
     */
    public float beat(float tickDelta) {
        double phase = previousPhase + (heartPhase - previousPhase) * tickDelta;
        float t = (float) (phase - Math.floor(phase));
        if (t < 0.12f) {
            return smooth(t / 0.12f);
        }
        return 1 - smooth((t - 0.12f) / 0.4f);
    }

    /** For tests and debugging: overheating 0 to 1, burn pain 0 to 1, beats a minute. */
    public float overheat() {
        return overheat.value();
    }

    public float burnPain() {
        return burn.value();
    }

    public float bpm() {
        return bpm;
    }

    private static float smooth(float x) {
        float t = MathHelper.clamp(x, 0, 1);
        return t * t * (3 - 2 * t);
    }
}
