package fuzs.mindfuldarkness.common.client.handler;

import fuzs.mindfuldarkness.common.MindfulDarkness;
import fuzs.mindfuldarkness.common.config.ClientConfig;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ARGB;

import java.util.*;

public class DaytimeButtonHandler {
    private static final WidgetSprites DAYTIME_BUTTON_SPRITES = new WidgetSprites(MindfulDarkness.id(
            "widget/daytime_button"),
            MindfulDarkness.id("widget/daytime_button_disabled"),
            MindfulDarkness.id("widget/daytime_button_highlighted"));
    private static final WidgetSprites NIGHTTIME_BUTTON_SPRITES = new WidgetSprites(MindfulDarkness.id(
            "widget/nighttime_button"),
            MindfulDarkness.id("widget/nighttime_button_disabled"),
            MindfulDarkness.id("widget/nighttime_button_highlighted"));
    public static final Component LIGHT_MODE_COMPONENT = Component.translatable(MindfulDarkness.id("mode")
            .toLanguageKey("screen", "light"));
    public static final Component DARK_MODE_COMPONENT = Component.translatable(MindfulDarkness.id("mode")
            .toLanguageKey("screen", "dark"));

    public static void onAfterInit(Screen screen, int screenWidth, int screenHeight) {
        if (!MindfulDarkness.CONFIG.get(ClientConfig.class).darkModeToggleScreens.test(screen)) {
            return;
        }

        List<AbstractWidget> iconButtons = getIconButtonsInRow(screen.children(), 3);
        if (iconButtons.isEmpty()) {
            return;
        }

        int minX = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int totalWidth = 0;
        AbstractWidget rightmost = iconButtons.getFirst();
        for (AbstractWidget widget : iconButtons) {
            minX = Math.min(minX, widget.getX());
            maxX = Math.max(maxX, widget.getX() + widget.getWidth());
            totalWidth += widget.getWidth();
            if (widget.getX() > rightmost.getX()) {
                rightmost = widget;
            }
        }

        int spacing = (maxX - minX - totalWidth) / Math.max(1, iconButtons.size() - 1);
        if (spacing <= 0) {
            return;
        }

        ImageButton imageButton = getImageButton(rightmost, spacing);
        screen.addRenderableWidget(imageButton);
        updateDaytimeButton(imageButton);

        iconButtons.add(imageButton);
        int moveX = (imageButton.getWidth() + spacing) / 2;
        for (AbstractWidget widget : iconButtons) {
            widget.setX(widget.getX() - moveX);
        }
    }

    private static ImageButton getImageButton(AbstractWidget rightmost, int spacing) {
        int posX = rightmost.getX() + rightmost.getWidth() + spacing;
        int posY = rightmost.getY();
        return new ImageButton(posX, posY, 20, 20, DAYTIME_BUTTON_SPRITES, (Button button) -> {
            DaytimeSwitcherHandler.toggleSwitch();
            updateDaytimeButton((ImageButton) button);
        }, CommonComponents.EMPTY) {
            @Override
            public void extractContents(GuiGraphicsExtractor graphics) {
                // Make this button respect its alpha value for rendering on the title screen.
                graphics.blitSprite(GuiPipeline.TEXTURED,
                        this.sprites.get(this.isActive(), this.isHighlighted()),
                        this.getX(),
                        this.getY(),
                        this.getWidth(),
                        this.getHeight(),
                        ARGB.white(this.alpha));
            }
        };
    }

    private static List<AbstractWidget> getIconButtonsInRow(List<? extends GuiEventListener> widgets, int minIconButtons) {
        Map<Integer, Integer> spriteButtonCountByY = new LinkedHashMap<>();
        for (GuiEventListener widget : widgets) {
            if (widget instanceof SpriteIconButton spriteIconButton) {
                spriteButtonCountByY.merge(spriteIconButton.getY(), 1, Integer::sum);
            }
        }

        int targetY = -1;
        for (Map.Entry<Integer, Integer> entry : spriteButtonCountByY.entrySet()) {
            if (entry.getValue() >= minIconButtons) {
                targetY = entry.getKey();
                break;
            }
        }

        if (targetY == -1) {
            return Collections.emptyList();
        }

        List<AbstractWidget> row = new ArrayList<>();
        for (GuiEventListener widget : widgets) {
            if (widget instanceof AbstractWidget abstractWidget && abstractWidget.getY() == targetY
                    && abstractWidget.getWidth() == Button.DEFAULT_HEIGHT) {
                row.add(abstractWidget);
            }
        }

        return row;
    }

    private static void updateDaytimeButton(ImageButton imageButton) {
        if (MindfulDarkness.CONFIG.get(ClientConfig.class).darkTheme.get()) {
            imageButton.sprites = DAYTIME_BUTTON_SPRITES;
            imageButton.setTooltip(Tooltip.create(LIGHT_MODE_COMPONENT));
        } else {
            imageButton.sprites = NIGHTTIME_BUTTON_SPRITES;
            imageButton.setTooltip(Tooltip.create(DARK_MODE_COMPONENT));
        }
    }
}
