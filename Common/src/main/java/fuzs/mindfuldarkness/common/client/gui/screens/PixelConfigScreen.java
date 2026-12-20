package fuzs.mindfuldarkness.common.client.gui.screens;

import fuzs.mindfuldarkness.common.MindfulDarkness;
import fuzs.mindfuldarkness.common.client.color.DarkAlgorithm;
import fuzs.mindfuldarkness.common.client.gui.components.FlatTextureButton;
import fuzs.mindfuldarkness.common.client.gui.components.FlatTextureSliderButton;
import fuzs.mindfuldarkness.common.client.handler.DaytimeSwitcherHandler;
import fuzs.mindfuldarkness.common.client.renderer.texture.ColorChangingTextureManager;
import fuzs.mindfuldarkness.common.config.ClientConfig;
import fuzs.puzzleslib.common.api.util.v1.CommonHelper;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;

public class PixelConfigScreen extends Screen {
    public static final Identifier TEXTURE_LOCATION = MindfulDarkness.id("textures/gui/daytime_switcher.png");
    public static final Component ALGORITHM_COMPONENT = Component.translatable("screen.daytime_switcher.algorithm");
    public static final Component INTERFACE_DARKNESS_COMPONENT = Component.translatable(
            "screen.daytime_switcher.interface_darkness");
    public static final Component FONT_BRIGHTNESS_COMPONENT = Component.translatable(
            "screen.daytime_switcher.front_brightness");
    private static final int DECIMAL_PLACES = 2;

    private final Screen lastScreen;
    protected int imageWidth = 176;
    protected int imageHeight = 166;
    protected int leftPos;
    protected int topPos;
    private boolean valueUpdatePending;
    private boolean textureUpdatePending;

    public PixelConfigScreen(Screen lastScreen) {
        super(CommonComponents.EMPTY);
        this.lastScreen = lastScreen;
    }

    @Override
    protected void init() {
        super.init();
        this.leftPos = (this.width - this.imageWidth) / 2;
        this.topPos = (this.height - this.imageHeight) / 2;
        AbstractWidget[] buttons = DaytimeSwitcherHandler.makeButtons(this, this.leftPos, this.topPos, this.imageWidth);
        for (AbstractWidget button : buttons) {
            this.addRenderableWidget(button);
        }

        ClientConfig clientConfig = MindfulDarkness.CONFIG.get(ClientConfig.class);
        this.addRenderableWidget(new FlatTextureButton(this.leftPos + 13,
                this.topPos + 32,
                150,
                20,
                clientConfig.darkAlgorithm.get().getComponent(),
                (Button button) -> {
                    int length = DarkAlgorithm.values().length;
                    DarkAlgorithm darkAlgorithm = DarkAlgorithm.values()[
                            ((clientConfig.darkAlgorithm.get().ordinal() + (CommonHelper.hasShiftDown() ? -1 : 1))
                                    % length + length) % length];
                    clientConfig.darkAlgorithm.set(darkAlgorithm);
                    button.setMessage(darkAlgorithm.getComponent());
                    this.valueUpdatePending = true;
                    this.textureUpdatePending = true;
                }));
        this.addRenderableWidget(new FlatTextureSliderButton(this.leftPos + 13,
                        this.topPos + 81,
                        150,
                        18,
                        CommonComponents.EMPTY,
                        clientConfig.textureDarkness.get()) {

                    @Override
                    protected void updateMessage() {
                        this.setTooltip(Tooltip.create(Component.literal(String.format("%.0f%%", this.value * 100.0))));
                    }

                    @Override
                    protected void applyValue() {
                        clientConfig.textureDarkness.set(round(this.value, DECIMAL_PLACES));
                        PixelConfigScreen.this.valueUpdatePending = true;
                        PixelConfigScreen.this.textureUpdatePending = true;
                    }
                })
                .setTooltip(Tooltip.create(Component.literal(String.format("%.0f%%",
                        clientConfig.textureDarkness.get() * 100.0))));
        this.addRenderableWidget(new FlatTextureSliderButton(this.leftPos + 13,
                        this.topPos + 129,
                        150,
                        18,
                        CommonComponents.EMPTY,
                        clientConfig.fontBrightness.get()) {

                    @Override
                    protected void updateMessage() {
                        this.setTooltip(Tooltip.create(Component.literal(String.format("%.0f%%", this.value * 100.0))));
                    }

                    @Override
                    protected void applyValue() {
                        clientConfig.fontBrightness.set(round(this.value, DECIMAL_PLACES));
                        PixelConfigScreen.this.valueUpdatePending = true;
                    }
                })
                .setTooltip(Tooltip.create(Component.literal(String.format("%.0f%%",
                        clientConfig.fontBrightness.get() * 100.0))));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor guiGraphics) {
        if (this.textureUpdatePending) {
            this.textureUpdatePending = false;
            ColorChangingTextureManager.INSTANCE.onDarkeningSettingsChanged();
        }

        super.extractRenderState(guiGraphics);
        this.extractLabels(guiGraphics);
    }

    private void extractLabels(GuiGraphicsExtractor guiGraphics) {
        centeredText(guiGraphics, this.font, ALGORITHM_COMPONENT, this.width / 2, this.topPos + 19, 0xFF404040, false);
        centeredText(guiGraphics,
                this.font,
                INTERFACE_DARKNESS_COMPONENT,
                this.width / 2,
                this.topPos + 67,
                0xFF404040,
                false);
        centeredText(guiGraphics,
                this.font,
                FONT_BRIGHTNESS_COMPONENT,
                this.width / 2,
                this.topPos + 115,
                0xFF404040,
                false);
    }

    public static void centeredText(GuiGraphicsExtractor guiGraphics, Font font, Component text, int x, int y, int color, boolean dropShadow) {
        FormattedCharSequence formattedCharSequence = text.getVisualOrderText();
        if (dropShadow) {
            guiGraphics.text(font, formattedCharSequence, (x - font.width(formattedCharSequence) / 2), y, color);
        } else {
            guiGraphics.text(font, formattedCharSequence, (x - font.width(formattedCharSequence) / 2), y, color, false);
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor guiGraphics) {
        this.extractTransparentBackground(guiGraphics);
        guiGraphics.blit(GuiPipeline.TEXTURED,
                TEXTURE_LOCATION,
                this.leftPos,
                this.topPos,
                0.0F,
                0.0F,
                this.imageWidth,
                this.imageHeight,
                256,
                256);
        DaytimeSwitcherHandler.extractThemeBackground(guiGraphics, this.leftPos, this.topPos, this.imageWidth);
    }

    @Override
    public boolean keyPressed(KeyEvent keyEvent) {
        if (super.keyPressed(keyEvent)) {
            return true;
        } else if (this.minecraft.options.keyInventory.matches(keyEvent)) {
            this.onClose();
            return true;
        } else {
            return false;
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        this.saveSettings();
        this.lastScreen.onClose();
    }

    public void closeToLastScreen() {
        this.saveSettings();
        this.minecraft.gui.setScreen(this.lastScreen);
    }

    private void saveSettings() {
        if (!this.valueUpdatePending) {
            return;
        }

        ClientConfig clientConfig = MindfulDarkness.CONFIG.get(ClientConfig.class);
        clientConfig.textureDarkness.set(round(clientConfig.textureDarkness.get(), DECIMAL_PLACES));
        clientConfig.fontBrightness.set(round(clientConfig.fontBrightness.get(), DECIMAL_PLACES));
        clientConfig.darkAlgorithm.save();
        clientConfig.textureDarkness.save();
        clientConfig.fontBrightness.save();
    }

    private static double round(double value, int decimalPlaces) {
        double multiplier = Math.pow(10.0, decimalPlaces);
        return Math.round(value * multiplier) / multiplier;
    }
}
