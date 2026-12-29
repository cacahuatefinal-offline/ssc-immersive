package dev.sscimmersive.world;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.sscimmersive.SscImmersive;
import dev.sscimmersive.ssc.SscBridge;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.entity.EntityType;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.tag.TagKey;
import net.minecraft.resource.Resource;
import net.minecraft.resource.ResourceManager;
import net.minecraft.util.Identifier;
import net.minecraft.util.JsonHelper;
import org.jetbrains.annotations.Nullable;

import java.io.Reader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Reads {@code data/<namespace>/ssc_immersive_hunters/*.json} from mods and data packs. Like the
 * animal profiles, a file names SSC form groups and single forms, and a single form wins over its
 * group. (The animal profiles are resource pack files, which a server never sees.)
 */
public final class HunterProfiles implements SimpleSynchronousResourceReloadListener {
    public static final HunterProfiles INSTANCE = new HunterProfiles();
    private static final String FOLDER = "ssc_immersive_hunters";
    private static final float DEFAULT_DISTANCE = 10;

    private Map<Identifier, HunterProfile> byGroup = Map.of();
    private Map<Identifier, HunterProfile> byForm = Map.of();

    private HunterProfiles() {
    }

    @Override
    public Identifier getFabricId() {
        return SscImmersive.id("hunters");
    }

    @Override
    public void reload(ResourceManager manager) {
        Map<Identifier, HunterProfile> groups = new HashMap<>();
        Map<Identifier, HunterProfile> forms = new HashMap<>();
        for (Map.Entry<Identifier, Resource> entry : manager.findResources(FOLDER, id -> id.getPath().endsWith(".json")).entrySet()) {
            Identifier file = entry.getKey();
            try (Reader reader = entry.getValue().getReader()) {
                JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
                String name = file.getPath().substring(FOLDER.length() + 1, file.getPath().length() - ".json".length());
                HunterProfile profile = parse(file.getNamespace() + ":" + name, json);
                for (JsonElement e : JsonHelper.getArray(json, "groups", new JsonArray())) {
                    groups.put(new Identifier(e.getAsString()), profile);
                }
                for (JsonElement e : JsonHelper.getArray(json, "forms", new JsonArray())) {
                    forms.put(new Identifier(e.getAsString()), profile);
                }
            } catch (Exception e) {
                SscImmersive.LOGGER.error("Could not read hunter {}", file, e);
            }
        }
        byGroup = groups;
        byForm = forms;
        SscImmersive.LOGGER.info("Loaded hunters for {} form groups and {} single forms", groups.size(), forms.size());
    }

    private static HunterProfile parse(String name, JsonObject json) {
        Set<EntityType<?>> prey = new HashSet<>();
        List<TagKey<EntityType<?>>> tags = new ArrayList<>();
        for (JsonElement e : JsonHelper.getArray(json, "prey")) {
            String id = e.getAsString();
            if (id.startsWith("#")) {
                tags.add(TagKey.of(RegistryKeys.ENTITY_TYPE, new Identifier(id.substring(1))));
            } else {
                // Unknown ids (from a mod that isn't there) are skipped.
                Registries.ENTITY_TYPE.getOrEmpty(new Identifier(id)).ifPresent(prey::add);
            }
        }
        return new HunterProfile(name, prey, tags, JsonHelper.getFloat(json, "notice_distance", DEFAULT_DISTANCE));
    }

    public @Nullable HunterProfile find(SscBridge.FormInfo form) {
        HunterProfile profile = byForm.get(form.id());
        return profile == null && form.group() != null ? byGroup.get(form.group()) : profile;
    }
}
