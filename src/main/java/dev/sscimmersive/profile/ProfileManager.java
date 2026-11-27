package dev.sscimmersive.profile;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.sscimmersive.SscImmersiveClient;
import dev.sscimmersive.ssc.SscBridge;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.resource.Resource;
import net.minecraft.resource.ResourceManager;
import net.minecraft.util.Identifier;
import org.jetbrains.annotations.Nullable;

import java.io.Reader;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Loads animal profiles from resource packs: {@code assets/<namespace>/ssc_immersive_profiles/*.json}.
 * Any mod or resource pack can add one. A profile names the SSC form groups (every stage of that
 * animal) and/or single forms it applies to; a single form wins over its group.
 */
public final class ProfileManager implements SimpleSynchronousResourceReloadListener {
    public static final ProfileManager INSTANCE = new ProfileManager();
    private static final String FOLDER = "ssc_immersive_profiles";

    private final Map<Identifier, AnimalProfile> byGroup = new HashMap<>();
    private final Map<Identifier, AnimalProfile> byForm = new HashMap<>();

    @Override
    public Identifier getFabricId() {
        return SscImmersiveClient.id("animal_profiles");
    }

    @Override
    public void reload(ResourceManager manager) {
        byGroup.clear();
        byForm.clear();
        for (Map.Entry<Identifier, Resource> entry : manager.findResources(FOLDER, id -> id.getPath().endsWith(".json")).entrySet()) {
            Identifier file = entry.getKey();
            try (Reader reader = entry.getValue().getReader()) {
                JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
                String name = file.getPath().substring(FOLDER.length() + 1, file.getPath().length() - ".json".length());
                AnimalProfile profile = parse(file.getNamespace() + ":" + name, json);
                for (JsonElement e : array(json, "groups")) {
                    byGroup.put(new Identifier(e.getAsString()), profile);
                }
                for (JsonElement e : array(json, "forms")) {
                    byForm.put(new Identifier(e.getAsString()), profile);
                }
            } catch (Exception e) {
                SscImmersiveClient.LOGGER.error("Could not read animal profile {}", file, e);
            }
        }
        SscImmersiveClient.LOGGER.info("Loaded animal profiles for {} form groups and {} single forms", byGroup.size(), byForm.size());
    }

    /**
     * For the settings search: the names of the animals a sense applies to, lower case, from the
     * profile names and the SSC form groups and forms they cover (for example "rabbit", "ssc tf
     * bunny", "snow fox 3 sub marbled polecat").
     */
    public String animalWords(java.util.function.Predicate<AnimalProfile> applies) {
        StringBuilder words = new StringBuilder();
        for (Map<Identifier, AnimalProfile> map : List.of(byGroup, byForm)) {
            for (Map.Entry<Identifier, AnimalProfile> entry : map.entrySet()) {
                AnimalProfile profile = entry.getValue();
                if (applies.test(profile)) {
                    words.append(profile.name().replaceAll("[:_]", " ")).append(' ')
                            .append(entry.getKey().toString().replaceAll("[:_\\-]", " ")).append(' ');
                }
            }
        }
        return words.toString().toLowerCase(Locale.ROOT);
    }

    public @Nullable AnimalProfile find(SscBridge.FormInfo form) {
        AnimalProfile profile = byForm.get(form.id());
        if (profile == null && form.group() != null) {
            profile = byGroup.get(form.group());
        }
        return profile;
    }

    private static AnimalProfile parse(String name, JsonObject json) {
        float[] matrix = null;
        float saturation = 1;
        if (json.has("colour_vision")) {
            JsonObject colour = json.getAsJsonObject("colour_vision");
            // Without matrix rows, colours stay as they are and only the saturation changes.
            matrix = AnimalProfile.IDENTITY.clone();
            String[] rows = {"red", "green", "blue"};
            for (int row = 0; row < 3; row++) {
                if (!colour.has(rows[row])) {
                    continue;
                }
                JsonArray values = colour.getAsJsonArray(rows[row]);
                for (int col = 0; col < 3; col++) {
                    matrix[row * 3 + col] = values.get(col).getAsFloat();
                }
            }
            saturation = number(colour, "saturation", 1);
        }
        AnimalProfile.ColourField field = null;
        if (json.has("colour_field")) {
            JsonObject f = json.getAsJsonObject("colour_field");
            field = new AnimalProfile.ColourField(number(f, "lower_saturation", 1), number(f, "from", 0), number(f, "to", 1));
        }
        float dusk = number(json, "dusk_colour_loss", 0);
        float glare = number(json, "daylight_glare", 0);
        AnimalProfile.KeenHearing hearing = null;
        if (json.has("keen_hearing")) {
            JsonObject h = json.getAsJsonObject("keen_hearing");
            boolean footstepsOnly = h.has("footsteps_only") && h.get("footsteps_only").getAsBoolean();
            hearing = new AnimalProfile.KeenHearing(number(h, "strength", 0), footstepsOnly);
        }
        float drying = number(json, "drying_haze", 0);
        float waterEyes = number(json, "water_eyes", 0);
        AnimalProfile.Heat heat = null;
        if (json.has("heat")) {
            JsonObject h = json.getAsJsonObject("heat");
            heat = new AnimalProfile.Heat(number(h, "warm_above", 0.7f), number(h, "hot_above", 1.0f),
                    !h.has("nether_hot") || h.get("nether_hot").getAsBoolean(),
                    !h.has("day_only") || h.get("day_only").getAsBoolean(),
                    number(h, "hot_delay", 5), number(h, "biome_pain_after", 30),
                    number(h, "warm_haze", 0.35f), number(h, "hot_haze", 1.0f));
        }
        AnimalProfile.Sharpness sharpness = null;
        if (json.has("sharpness")) {
            JsonObject s = json.getAsJsonObject("sharpness");
            String shapeName = s.has("shape") ? s.get("shape").getAsString() : "spot";
            AnimalProfile.SharpShape shape = AnimalProfile.SharpShape.valueOf(shapeName.toUpperCase(Locale.ROOT));
            float sharpZone = number(s, "sharp_zone", 60);
            sharpness = new AnimalProfile.Sharpness(shape, number(s, "zone_size", 1), sharpZone,
                    number(s, "edges", sharpZone), number(s, "whole_view", sharpZone),
                    !s.has("true_realistic") || s.get("true_realistic").getAsBoolean());
        }
        AnimalProfile.ShortSight shortSight = null;
        if (json.has("short_sight")) {
            JsonObject s = json.getAsJsonObject("short_sight");
            shortSight = new AnimalProfile.ShortSight(number(s, "sharpness", 2), number(s, "clear_within", 3),
                    number(s, "blurry_beyond", 12));
        }
        AnimalProfile.Echolocation echo = null;
        if (json.has("echolocation")) {
            JsonObject e = json.getAsJsonObject("echolocation");
            float clear = Math.max(0, number(e, "clear_within", 8));
            echo = new AnimalProfile.Echolocation(clear, Math.max(clear + 0.5f, number(e, "range", 16)),
                    Math.max(0, number(e, "far_sharpness", 0)));
        }
        AnimalProfile.Attention attention = null;
        if (json.has("attention")) {
            JsonObject a = json.getAsJsonObject("attention");
            java.util.Set<Identifier> entities = new java.util.HashSet<>();
            java.util.Set<Identifier> tags = new java.util.HashSet<>();
            java.util.Set<String> profiles = new java.util.HashSet<>();
            for (JsonElement e : array(a, "notices")) {
                String id = e.getAsString();
                if (id.startsWith("#")) {
                    tags.add(new Identifier(id.substring(1)));
                } else if (id.startsWith("@")) {
                    profiles.add(new Identifier(id.substring(1)).toString());
                } else {
                    entities.add(new Identifier(id));
                }
            }
            boolean moving = a.has("moving") && a.get("moving").getAsBoolean();
            if (!entities.isEmpty() || !tags.isEmpty() || !profiles.isEmpty() || moving) {
                attention = new AnimalProfile.Attention(java.util.Set.copyOf(entities), java.util.Set.copyOf(tags),
                        java.util.Set.copyOf(profiles), moving, a.has("hunter") && a.get("hunter").getAsBoolean());
            }
        }
        AnimalProfile.HarshDaylight harsh = null;
        if (json.has("harsh_daylight")) {
            JsonObject h = json.getAsJsonObject("harsh_daylight");
            harsh = new AnimalProfile.HarshDaylight(Math.max(0.05f, number(h, "sharpness", 0.5f)),
                    Math.max(0, number(h, "washout", 0)), Math.max(1, number(h, "adapt_seconds", 5)));
        }
        Float fov = json.has("field_of_view") ? json.get("field_of_view").getAsFloat() : null;
        float night = number(json, "night_sight", 0);
        return new AnimalProfile(name, matrix, saturation, field, dusk, glare, hearing, drying, waterEyes, heat,
                sharpness, shortSight, echo, attention, harsh, fov, night);
    }

    private static float number(JsonObject json, String key, float fallback) {
        return json.has(key) ? json.get(key).getAsFloat() : fallback;
    }

    private static JsonArray array(JsonObject json, String key) {
        return json.has(key) ? json.getAsJsonArray(key) : new JsonArray();
    }
}
