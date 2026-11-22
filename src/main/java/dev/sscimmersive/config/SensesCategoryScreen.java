package dev.sscimmersive.config;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.screen.ScreenTexts;
import net.minecraft.text.Text;

import java.util.List;

/** One group of settings (colour, blur, heat...), one per row. Done goes back to the main settings. */
public class SensesCategoryScreen extends Screen {
    private static final int WIDTH = 310;
    private static final int ROW = 24;

    private final Screen parent;
    private final SensesOptions.Category category;

    public SensesCategoryScreen(Screen parent, SensesOptions.Category category) {
        super(Text.translatable("ssc_immersive.config.title").append(": ").append(category.title()));
        this.parent = parent;
        this.category = category;
    }

    @Override
    protected void init() {
        List<SensesOptions.Option> options = category.options();
        int x = width / 2 - WIDTH / 2;
        int y = Math.max(36, (height - options.size() * ROW - 40) / 2);
        for (SensesOptions.Option option : options) {
            addDrawableChild(option.button(x, y, WIDTH));
            y += ROW;
        }
        addDrawableChild(ButtonWidget.builder(ScreenTexts.DONE, b -> close())
                .dimensions(width / 2 - 100, y + 16, 200, 20).build());
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        renderBackground(context);
        context.drawCenteredTextWithShadow(textRenderer, title, width / 2, 15, 0xFFFFFF);
        super.render(context, mouseX, mouseY, delta);
    }

    @Override
    public void close() {
        SensesConfig.save();
        client.setScreen(parent);
    }
}
