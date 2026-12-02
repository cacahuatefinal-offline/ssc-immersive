package dev.sscimmersive.config;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ConfirmScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.screen.ScreenTexts;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.List;

/**
 * The settings: a search box, one button per group of settings (each opens its own screen), and
 * the general settings. Typing in the search box shows the matching settings from every group
 * instead. Opened from Mod Menu.
 */
public class SensesConfigScreen extends Screen {
    private static final int COLUMN = 190;
    private static final int ROW = 24;
    /** Room for the note above search results. */
    private static final int NOTE = 14;

    private final Screen parent;
    private String query = "";
    private TextFieldWidget search;

    public SensesConfigScreen(Screen parent) {
        super(Text.translatable("ssc_immersive.config.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        search = new TextFieldWidget(textRenderer, left(), 36, COLUMN * 2 + 10, 20, Text.translatable("ssc_immersive.config.search"));
        search.setPlaceholder(Text.translatable("ssc_immersive.config.search").formatted(Formatting.DARK_GRAY));
        search.setMaxLength(50);
        search.setText(query);
        search.setChangedListener(text -> {
            if (!text.equals(query)) {
                query = text;
                rebuild();
                setFocused(search);
            }
        });
        rebuild();
    }

    private int left() {
        return width / 2 - COLUMN - 5;
    }

    private int right() {
        return width / 2 + 5;
    }

    /** Lays out everything below the search box: the groups, or the search results. */
    private void rebuild() {
        clearChildren();
        addDrawableChild(search);
        int top = 36 + 20 + 12;
        if (query.isBlank()) {
            List<SensesOptions.Category> groups = List.of(SensesOptions.Category.values()).stream()
                    .filter(c -> c != SensesOptions.Category.GENERAL).toList();
            for (int i = 0; i < groups.size(); i++) {
                SensesOptions.Category group = groups.get(i);
                int x = i % 2 == 0 ? left() : right();
                int y = top + (i / 2) * ROW;
                addDrawableChild(ButtonWidget.builder(group.title().copy().append("..."),
                                b -> client.setScreen(new SensesCategoryScreen(this, group)))
                        .tooltip(Tooltip.of(summary(group)))
                        .dimensions(x, y, COLUMN, 20).build());
            }
            // The general switches side by side, so everything fits above Reset and Done even in
            // the smallest window (240 GUI pixels high at 1280x720 with GUI scale 3).
            int y = top + ((groups.size() + 1) / 2) * ROW + 8;
            List<SensesOptions.Option> general = SensesOptions.Category.GENERAL.options();
            for (int i = 0; i < general.size(); i++) {
                int x = i % 2 == 0 ? left() : right();
                addDrawableChild(general.get(i).button(x, y + (i / 2) * ROW, COLUMN));
            }
        } else {
            // Below the note that these switches are for every animal (drawn in render).
            int results = top + NOTE;
            List<SensesOptions.Option> found = SensesOptions.search(query);
            int rows = Math.max(1, (height - 34 - results) / ROW);
            for (int i = 0; i < found.size() && i < rows * 2; i++) {
                int x = i % 2 == 0 ? left() : right();
                addDrawableChild(found.get(i).button(x, results + (i / 2) * ROW, COLUMN));
            }
        }
        addDrawableChild(ButtonWidget.builder(Text.translatable("ssc_immersive.config.reset"), b -> confirmReset())
                .tooltip(Tooltip.of(Text.translatable("ssc_immersive.config.reset.tooltip")))
                .dimensions(left(), height - 28, COLUMN, 20).build());
        addDrawableChild(ButtonWidget.builder(ScreenTexts.DONE, b -> close()).dimensions(right(), height - 28, COLUMN, 20).build());
    }

    /** Asks first: resetting can't be undone. */
    private void confirmReset() {
        client.setScreen(new ConfirmScreen(yes -> {
            if (yes) {
                SensesConfig.resetToDefaults();
            }
            client.setScreen(this);
        }, Text.translatable("ssc_immersive.config.reset.title"), Text.translatable("ssc_immersive.config.reset.message")));
    }

    /** A group's settings and their current values, one per line, for its button's tooltip. */
    private static Text summary(SensesOptions.Category group) {
        MutableText text = Text.empty();
        List<SensesOptions.Option> options = group.options();
        for (int i = 0; i < options.size(); i++) {
            if (i > 0) {
                text.append("\n");
            }
            text.append(options.get(i).state());
        }
        return text;
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        renderBackground(context);
        context.drawCenteredTextWithShadow(textRenderer, title, width / 2, 15, 0xFFFFFF);
        if (!query.isBlank()) {
            int top = 36 + 20 + 8;
            context.drawCenteredTextWithShadow(textRenderer, Text.translatable("ssc_immersive.config.search_note"),
                    width / 2, top, 0xA0A0A0);
            if (SensesOptions.search(query).isEmpty()) {
                context.drawCenteredTextWithShadow(textRenderer, Text.translatable("ssc_immersive.config.no_results"),
                        width / 2, top + NOTE + 10, 0xA0A0A0);
            }
        }
        super.render(context, mouseX, mouseY, delta);
    }

    @Override
    public void close() {
        SensesConfig.save();
        client.setScreen(parent);
    }
}
