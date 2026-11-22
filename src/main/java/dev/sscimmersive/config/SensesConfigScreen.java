package dev.sscimmersive.config;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.CyclingButtonWidget;
import net.minecraft.screen.ScreenTexts;
import net.minecraft.text.Text;

import java.util.function.Consumer;

/** One on/off switch per effect. Opened from Mod Menu. */
public class SensesConfigScreen extends Screen {
    private final Screen parent;

    public SensesConfigScreen(Screen parent) {
        super(Text.translatable("ssc_immersive.config.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        SensesConfig config = SensesConfig.get();
        // Two columns of up to seven switches, then Done: 196 pixels tall, so it fits small windows.
        int left = width / 2 - 195;
        int right = width / 2 + 5;
        int y = Math.max(32, (height - 196) / 2);
        // Sight: colour, light and screen hazes.
        toggle(left, y, "colour_vision", config.colourVision, v -> config.colourVision = v);
        toggle(left, y + 24, "colour_field", config.colourField, v -> config.colourField = v);
        toggle(left, y + 48, "dusk_colour", config.duskColour, v -> config.duskColour = v);
        toggle(left, y + 72, "daylight_glare", config.daylightGlare, v -> config.daylightGlare = v);
        toggle(left, y + 96, "drying_haze", config.dryingHaze, v -> config.dryingHaze = v);
        toggle(left, y + 120, "heat_haze", config.heatHaze, v -> config.heatHaze = v);
        toggle(left, y + 144, "heat_pain", config.heatPain, v -> config.heatPain = v);
        // View, the other senses, and how they grow.
        toggle(right, y, "field_of_view", config.fieldOfView, v -> config.fieldOfView = v);
        toggle(right, y + 24, "night_sight", config.nightSight, v -> config.nightSight = v);
        toggle(right, y + 48, "water_eyes", config.waterEyes, v -> config.waterEyes = v);
        toggle(right, y + 72, "keen_hearing", config.keenHearing, v -> config.keenHearing = v);
        toggle(right, y + 96, "heartbeat_sound", config.heartbeatSound, v -> config.heartbeatSound = v);
        toggle(right, y + 120, "instinct_growth", config.instinctGrowth, v -> config.instinctGrowth = v);
        String blur = "ssc_immersive.config.blurry_vision";
        addDrawableChild(CyclingButtonWidget.<BlurMode>builder(m -> Text.translatable(blur + "." + m.key()))
                .values(BlurMode.values())
                .initially(config.blurryVision)
                .tooltip(m -> Tooltip.of(Text.translatable(blur + "." + m.key() + ".tooltip")))
                .build(right, y + 144, 190, 20, Text.translatable(blur), (button, m) -> config.blurryVision = m));
        addDrawableChild(ButtonWidget.builder(ScreenTexts.DONE, b -> close()).dimensions(width / 2 - 100, y + 176, 200, 20).build());
    }

    private void toggle(int x, int y, String key, boolean value, Consumer<Boolean> setter) {
        String base = "ssc_immersive.config." + key;
        addDrawableChild(CyclingButtonWidget.onOffBuilder(value)
                .tooltip(v -> Tooltip.of(Text.translatable(base + ".tooltip")))
                .build(x, y, 190, 20, Text.translatable(base), (button, v) -> setter.accept(v)));
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        renderBackground(context);
        context.drawCenteredTextWithShadow(textRenderer, title, width / 2, 20, 0xFFFFFF);
        super.render(context, mouseX, mouseY, delta);
    }

    @Override
    public void close() {
        SensesConfig.save();
        client.setScreen(parent);
    }
}
