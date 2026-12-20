package fuzs.mindfuldarkness.common.data.client;

import fuzs.mindfuldarkness.common.client.gui.screens.PixelConfigScreen;
import fuzs.mindfuldarkness.common.client.handler.DaytimeButtonHandler;
import fuzs.mindfuldarkness.common.client.handler.DaytimeSwitcherHandler;
import fuzs.mindfuldarkness.common.client.color.DarkAlgorithm;
import fuzs.puzzleslib.common.api.client.data.v3.language.AbstractLanguageProvider;
import fuzs.puzzleslib.common.api.data.v3.core.DataProviderContext;

public class ModLanguageProvider extends AbstractLanguageProvider {

    public ModLanguageProvider(DataProviderContext context) {
        super(context);
    }

    @Override
    public void addTranslations() {
        this.add(DaytimeSwitcherHandler.KEY_DEBUG_ID, "Screen Id: %s");
        this.add(DaytimeSwitcherHandler.KEY_DEBUG_MENU, "Menu Type: %s");
        this.add(DaytimeButtonHandler.LIGHT_MODE_COMPONENT, "Light Mode");
        this.add(DaytimeButtonHandler.DARK_MODE_COMPONENT, "Dark Mode");
        this.add(DarkAlgorithm.SATURATION_ADAPTIVE.getComponent(), "Saturation Adaptive");
        this.add(DarkAlgorithm.SATURATION_WEIGHTED.getComponent(), "Saturation Weighted");
        this.add(PixelConfigScreen.ALGORITHM_COMPONENT, "Algorithm");
        this.add(PixelConfigScreen.INTERFACE_DARKNESS_COMPONENT, "Interface Darkness");
        this.add(PixelConfigScreen.FONT_BRIGHTNESS_COMPONENT, "Font Brightness");
    }
}
