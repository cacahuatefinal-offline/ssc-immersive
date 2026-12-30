package dev.sscimmersive.config;

import dev.sscimmersive.compat.OtherMods;
import dev.sscimmersive.profile.AnimalProfile;
import dev.sscimmersive.profile.ProfileManager;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.CyclingButtonWidget;
import net.minecraft.text.Text;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Every setting on the settings screens, grouped by what it does. To add a setting, add it to
 * {@link #ALL} with its category; the screens and the search pick it up.
 */
public final class SensesOptions {
    private static final String BASE = "ssc_immersive.config.";

    /** A group of settings with its own button. GENERAL settings sit on the main screen itself. */
    public enum Category {
        COLOUR, LIGHT, BLUR, WATER, HEAT, HEARING, INSTINCT, GENERAL;

        public Text title() {
            return Text.translatable(BASE + "category." + name().toLowerCase(Locale.ROOT));
        }

        public List<Option> options() {
            return ALL.stream().filter(o -> o.category() == this).toList();
        }
    }

    /** One setting: its button, and the words the search looks in. */
    public interface Option {
        String key();

        Category category();

        ClickableWidget button(int x, int y, int width);

        /** The setting's name with its current value, as on its button. */
        Text state();

        /** Name, description and category, lower case, for the search. */
        String searchText();
    }

    /** An on/off switch. */
    private record Toggle(String key, Category category, Predicate<SensesConfig> get,
                          BiConsumer<SensesConfig, Boolean> set,
                          @Nullable Predicate<AnimalProfile> animals) implements Option {
        @Override
        public ClickableWidget button(int x, int y, int width) {
            return CyclingButtonWidget.onOffBuilder(get.test(SensesConfig.get()))
                    .tooltip(v -> Tooltip.of(Text.translatable(BASE + key + ".tooltip")))
                    .build(x, y, width, 20, Text.translatable(BASE + key), (button, v) -> set.accept(SensesConfig.get(), v));
        }

        @Override
        public Text state() {
            return Text.translatable(BASE + key).append(": ")
                    .append(get.test(SensesConfig.get()) ? Text.translatable("options.on") : Text.translatable("options.off"));
        }

        @Override
        public String searchText() {
            String text = words(Text.translatable(BASE + key), Text.translatable(BASE + key + ".tooltip"), category.title());
            return animals == null ? text : text + ProfileManager.INSTANCE.animalWords(animals);
        }
    }

    /**
     * A setting with several choices (Blurry vision, Field of view). Each choice has its own name
     * and tooltip in the language file: {@code <key>.<choice>} and {@code <key>.<choice>.tooltip}.
     */
    private record Choice<E extends Enum<E>>(String key, Category category, E[] values, Function<SensesConfig, E> get,
                                             BiConsumer<SensesConfig, E> set, Function<E, String> choiceKey,
                                             Predicate<AnimalProfile> animals) implements Option {
        @Override
        public ClickableWidget button(int x, int y, int width) {
            String base = BASE + key;
            return CyclingButtonWidget.<E>builder(m -> Text.translatable(base + "." + choiceKey.apply(m)))
                    .values(values)
                    .initially(get.apply(SensesConfig.get()))
                    .tooltip(m -> Tooltip.of(Text.translatable(base + "." + choiceKey.apply(m) + ".tooltip")))
                    .build(x, y, width, 20, Text.translatable(base), (button, m) -> set.accept(SensesConfig.get(), m));
        }

        @Override
        public Text state() {
            return Text.translatable(BASE + key).append(": ")
                    .append(Text.translatable(BASE + key + "." + choiceKey.apply(get.apply(SensesConfig.get()))));
        }

        @Override
        public String searchText() {
            StringBuilder text = new StringBuilder(words(Text.translatable(BASE + key), category.title()));
            for (E value : values) {
                text.append(' ').append(words(Text.translatable(BASE + key + "." + choiceKey.apply(value)),
                        Text.translatable(BASE + key + "." + choiceKey.apply(value) + ".tooltip")));
            }
            text.append(' ').append(ProfileManager.INSTANCE.animalWords(animals));
            return text.toString();
        }
    }

    public static final List<Option> ALL = all();

    private static List<Option> all() {
        List<Option> options = new ArrayList<>(List.of(
            new Toggle("colour_vision", Category.COLOUR, c -> c.colourVision, (c, v) -> c.colourVision = v, p -> p.colourMatrix() != null),
            new Toggle("colour_field", Category.COLOUR, c -> c.colourField, (c, v) -> c.colourField = v, p -> p.colourField() != null),
            new Toggle("dusk_colour", Category.COLOUR, c -> c.duskColour, (c, v) -> c.duskColour = v, p -> p.duskColourLoss() > 0),
            new Toggle("daylight_glare", Category.LIGHT, c -> c.daylightGlare, (c, v) -> c.daylightGlare = v, p -> p.daylightGlare() > 0),
            new Toggle("torch_glare", Category.LIGHT, c -> c.torchGlare, (c, v) -> c.torchGlare = v, p -> p.daylightGlare() > 0),
            new Toggle("night_sight", Category.LIGHT, c -> c.nightSight, (c, v) -> c.nightSight = v, p -> p.nightSight() > 0),
            new Choice<>("blurry_vision", Category.BLUR, BlurMode.values(), c -> c.blurryVision, (c, m) -> c.blurryVision = m,
                    BlurMode::key, p -> p.sharpness() != null || p.shortSight() != null),
            new Choice<>("field_of_view", Category.BLUR, FovMode.values(), c -> c.fieldOfViewMode, (c, m) -> c.fieldOfViewMode = m,
                    FovMode::key, p -> p.fieldOfView() != null),
            new Toggle("drying_haze", Category.WATER, c -> c.dryingHaze, (c, v) -> c.dryingHaze = v, p -> p.dryingHaze() > 0),
            new Toggle("water_eyes", Category.WATER, c -> c.waterEyes, (c, v) -> c.waterEyes = v, p -> p.waterEyes() > 0),
            new Toggle("heat_haze", Category.HEAT, c -> c.heatHaze, (c, v) -> c.heatHaze = v, p -> p.heat() != null),
            new Toggle("heat_pain", Category.HEAT, c -> c.heatPain, (c, v) -> c.heatPain = v, p -> p.heat() != null),
            new Toggle("heartbeat_sound", Category.HEAT, c -> c.heartbeatSound, (c, v) -> c.heartbeatSound = v, p -> p.heat() != null),
            new Toggle("keen_hearing", Category.HEARING, c -> c.keenHearing, (c, v) -> c.keenHearing = v, p -> p.keenHearing() != null),
            new Toggle("echolocation", Category.HEARING, c -> c.echolocation, (c, v) -> c.echolocation = v, p -> p.echolocation() != null),
            new Toggle("prey_and_predators", Category.INSTINCT, c -> c.preyAndPredators, (c, v) -> c.preyAndPredators = v, p -> p.attention() != null),
            new Toggle("prey_fear", Category.INSTINCT, c -> c.preyFear, (c, v) -> c.preyFear = v, p -> p.attention() != null && p.attention().hunter() && !p.attention().moving()),
            new Toggle("true_realistic", Category.GENERAL, c -> c.trueRealistic, (c, v) -> c.trueRealistic = v,
                    p -> p.harshDaylight() != null || p.sharpness() != null),
            new Toggle("instinct_growth", Category.GENERAL, c -> c.instinctGrowth, (c, v) -> c.instinctGrowth = v, null)));
        if (OtherMods.hasTrueFeral()) {
            // Only does something with True Feral, so only shown with it (after the other colour settings).
            options.add(3, new Toggle("scent_colours", Category.COLOUR, c -> c.scentColours, (c, v) -> c.scentColours = v, null));
        }
        return List.copyOf(options);
    }

    private SensesOptions() {
    }

    /**
     * The settings whose name, description, category or animals (the profiles and SSC forms the
     * sense applies to, so "axolotl" finds everything the axolotl has) contain every word of the query.
     */
    public static List<Option> search(String query) {
        String[] terms = query.toLowerCase(Locale.ROOT).trim().split("\\s+");
        return ALL.stream().filter(o -> {
            String text = o.searchText();
            for (String term : terms) {
                if (!text.contains(term)) {
                    return false;
                }
            }
            return true;
        }).toList();
    }

    private static String words(Text... texts) {
        StringBuilder text = new StringBuilder();
        for (Text t : texts) {
            text.append(t.getString().toLowerCase(Locale.ROOT)).append(' ');
        }
        return text.toString();
    }
}
