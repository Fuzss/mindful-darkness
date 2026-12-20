package fuzs.mindfuldarkness.common.client.color;

import static fuzs.mindfuldarkness.common.client.color.HSPConversionUtil.RGBtoHSP;

/**
 * Adapted from <a href="https://stackoverflow.com/questions/141855/programmatically-lighten-a-color">Programmatically Lighten a Color</a>.
 */
public class RGBBrightnessUtil {

    public static double[] unpackRGBToHSP(int packedColor) {
        int red = packedColor >> 16 & 255;
        int green = packedColor >> 8 & 255;
        int blue = packedColor & 255;
        return RGBtoHSP(red / 255.0, green / 255.0, blue / 255.0);
    }

    public static int packRGBColor(double[] rgbColorArray) {
        return packRGBColor((int) (rgbColorArray[0] * 255.0), (int) (rgbColorArray[1] * 255.0), (int) (rgbColorArray[2] * 255.0));
    }

    public static int packRGBColor(int red, int green, int blue) {
        return Math.clamp(red, 0, 255) << 16 | Math.clamp(green, 0, 255) << 8 | Math.clamp(blue, 0, 255);
    }
}
