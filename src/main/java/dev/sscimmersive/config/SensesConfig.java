package dev.sscimmersive.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.sscimmersive.SscImmersiveClient;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** The player's switches, one per effect. Saved in {@code config/ssc_immersive.json}. */
public final class SensesConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("ssc_immersive.json");
    private static SensesConfig instance = new SensesConfig();

    public boolean colourVision = true;
    public boolean colourField = true;
    public boolean duskColour = true;
    /** With True Feral: colour as a person sees it while sniffing, so its scent colours stay clear. */
    public boolean scentColours = true;
    /** How the animal's field of view applies: added to the player's own (default), exact, or off. */
    public FovMode fieldOfViewMode = FovMode.ADDED;
    /**
     * Settings files from before 2026-11-27 had an on/off switch for the field of view here. Read
     * once (off stays off), then dropped: null fields aren't saved.
     */
    public Boolean fieldOfView = null;
    public boolean nightSight = true;
    public boolean daylightGlare = true;
    /** Glare from torches, lava and other lights for eyes used to the dark. */
    public boolean torchGlare = true;
    public boolean keenHearing = true;
    public boolean echolocation = true;
    /** Prey and predators keep their colour and stay sharp at high instinct (and hunger). */
    public boolean preyAndPredators = true;
    /** Prey animals fear and flee from the player in a hunter's form (done by the server, which is told about this switch). */
    public boolean preyFear = true;
    public boolean dryingHaze = true;
    public boolean waterEyes = true;
    public boolean heatHaze = true;
    public boolean heatPain = true;
    /** Blur from the animal's low sharpness: off, shaped (default), full screen or true realistic. */
    public BlurMode blurryVision = BlurMode.SHAPED;
    /** A soft heartbeat sound with each throb of heat pain. Off by default: try it first. */
    public boolean heartbeatSound = false;
    /**
     * True Realistic: every effect at the strength the research says, even where most players
     * wouldn't enjoy it (off by default). Blurry vision uses its True Realistic choice (unless it is
     * Off), and night animals get their harsh daylight (the bat).
     */
    public boolean trueRealistic = false;
    /** Senses grow with the instinct bar between stages (off: they change only when the stage changes). */
    public boolean instinctGrowth = true;

    public static SensesConfig get() {
        return instance;
    }

    public static void load() {
        if (Files.exists(FILE)) {
            try (Reader reader = Files.newBufferedReader(FILE, StandardCharsets.UTF_8)) {
                SensesConfig loaded = GSON.fromJson(reader, SensesConfig.class);
                if (loaded != null) {
                    if (loaded.blurryVision == null) {
                        loaded.blurryVision = BlurMode.SHAPED;   // missing or misspelled in the file
                    }
                    if (loaded.fieldOfViewMode == null) {
                        loaded.fieldOfViewMode = FovMode.ADDED;
                    }
                    if (Boolean.FALSE.equals(loaded.fieldOfView)) {
                        loaded.fieldOfViewMode = FovMode.OFF;    // the old switch was off
                    }
                    loaded.fieldOfView = null;
                    instance = loaded;
                }
            } catch (Exception e) {
                SscImmersiveClient.LOGGER.error("Could not read {}, using defaults", FILE, e);
            }
        }
        save();
    }

    /** Every setting back to its default, for every animal, and saved. */
    public static void resetToDefaults() {
        instance = new SensesConfig();
        save();
    }

    public static void save() {
        try (Writer writer = Files.newBufferedWriter(FILE, StandardCharsets.UTF_8)) {
            GSON.toJson(instance, writer);
        } catch (IOException e) {
            SscImmersiveClient.LOGGER.error("Could not save {}", FILE, e);
        }
    }
}
