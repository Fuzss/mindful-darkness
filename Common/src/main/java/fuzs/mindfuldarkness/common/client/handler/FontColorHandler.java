package fuzs.mindfuldarkness.common.client.handler;

import fuzs.mindfuldarkness.common.MindfulDarkness;
import fuzs.mindfuldarkness.common.config.ClientConfig;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.network.chat.contents.PlainTextContents;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.util.ARGB;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.FormattedCharSink;
import org.jspecify.annotations.Nullable;

import java.util.Objects;

public class FontColorHandler {
    private static boolean renderInDarkness;

    public static void onBeforeExtract(Screen screen, GuiGraphicsExtractor guiGraphics) {
        if (!MindfulDarkness.CONFIG.getHolder(ClientConfig.class).isAvailable()) {
            renderInDarkness = false;
            return;
        }

        String id = getScreenId(screen);
        renderInDarkness =
                id == null || !MindfulDarkness.CONFIG.get(ClientConfig.class).fixedFontColorScreens.contains(id);
    }

    public static void onAfterExtract(Screen screen, GuiGraphicsExtractor guiGraphics) {
        renderInDarkness = false;
    }

    @Nullable
    public static String getScreenId(Screen screen) {
        Objects.requireNonNull(screen, "screen is null");
        Component title = screen.getTitle();
        if (title.getContents() instanceof PlainTextContents.LiteralContents(String text)) {
            return text;
        } else if (title.getContents() instanceof TranslatableContents translatableContents) {
            return translatableContents.getKey();
        } else {
            return null;
        }
    }

    public static boolean shouldTransformText() {
        if (!MindfulDarkness.CONFIG.getHolder(ClientConfig.class).isAvailable()) {
            return false;
        }

        if (!MindfulDarkness.CONFIG.get(ClientConfig.class).darkTheme.get()) {
            return false;
        }

        return renderInDarkness;
    }

    public static int processTextColor(int textColor) {
        if (!shouldTransformText()) {
            return textColor;
        }

        float fontBrightness = MindfulDarkness.CONFIG.get(ClientConfig.class).fontBrightness.get().floatValue();
        return adjustTextColor(textColor, fontBrightness);
    }

    private static int adjustTextColor(int textColor, float targetBrightness) {
        int alpha = ARGB.alpha(textColor);
        if (alpha == 0) {
            return textColor;
        }

        int maxChannel = Math.max(ARGB.red(textColor), Math.max(ARGB.green(textColor), ARGB.blue(textColor)));
        if (maxChannel / 255.0F >= targetBrightness) {
            return textColor;
        }

        return ARGB.setBrightness(textColor, targetBrightness);
    }

    public static FormattedCharSequence processFormattedText(FormattedCharSequence text) {
        float fontBrightness = MindfulDarkness.CONFIG.get(ClientConfig.class).fontBrightness.get().floatValue();
        return (FormattedCharSink output) -> {
            return text.accept(new StyleTransformingSink(output, fontBrightness));
        };
    }

    private static final class StyleTransformingSink implements FormattedCharSink {
        private final FormattedCharSink output;
        private final float targetBrightness;
        private @Nullable Style lastStyle;
        private @Nullable Style lastTransformedStyle;

        private StyleTransformingSink(FormattedCharSink output, float targetBrightness) {
            this.output = output;
            this.targetBrightness = targetBrightness;
        }

        @Override
        public boolean accept(int position, Style style, int codepoint) {
            if (style != this.lastStyle) {
                this.lastStyle = style;
                this.lastTransformedStyle = this.transformStyle(style);
            }

            return this.output.accept(position, this.lastTransformedStyle, codepoint);
        }

        private Style transformStyle(Style style) {
            TextColor textColor = style.getColor();
            if (textColor == null) {
                return style;
            }

            int originalColor = textColor.getValue();
            int transformedColor = adjustTextColor(ARGB.color(255, originalColor), this.targetBrightness) & 0xFFFFFF;
            if (transformedColor == originalColor) {
                return style;
            }

            return style.withColor(TextColor.fromRgb(transformedColor));
        }
    }
}
