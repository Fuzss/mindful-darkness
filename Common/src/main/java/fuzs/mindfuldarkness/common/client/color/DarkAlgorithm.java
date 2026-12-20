package fuzs.mindfuldarkness.common.client.color;

import net.minecraft.network.chat.Component;
import net.minecraft.util.StringRepresentable;

import java.util.Locale;

public enum DarkAlgorithm implements StringRepresentable {
    /**
     * Darkens unified gray-ish colours by {@code multiplier²} and settles into {@code multiplier} as colour saturation rises over a small
     * near-gray range. This preserves the previous default's contrast while avoiding its hard grayscale cutoff.
     */
    SATURATION_ADAPTIVE {
        @Override
        public int processPixel(int packedColor, double multiplier) {
            double weight = saturationWeight(packedColor, 0.10, true);
            return darken(packedColor, multiplier, weight);
        }
    },
    /**
     * Darkens by blending from {@code multiplier²} for gray to {@code multiplier} for saturated colours across the full saturation range.
     */
    SATURATION_WEIGHTED {
        @Override
        public int processPixel(int packedColor, double multiplier) {
            double weight = saturationWeight(packedColor, 1.0, false);
            return darken(packedColor, multiplier, weight);
        }
    };

    public abstract int processPixel(int packedColor, double multiplier);

    private static double saturationWeight(int packedColor, double range, boolean smoothstep) {
        int red = packedColor >> 16 & 255;
        int green = packedColor >> 8 & 255;
        int blue = packedColor & 255;
        double chroma = (Math.max(red, Math.max(green, blue)) - Math.min(red, Math.min(green, blue))) / 255.0;
        double t = Math.clamp(chroma / range, 0.0, 1.0);
        if (smoothstep) {
            t = t * t * (3.0 - 2.0 * t);
        } else {
            t = Math.pow(t, 0.35);
        }
        return t;
    }

    private static int darken(int packedColor, double multiplier, double weight) {
        multiplier = Math.clamp(multiplier, 0.0, 1.0);
        double factor = multiplier * multiplier * (1.0 - weight) + multiplier * weight;
        int red = (int) ((packedColor >> 16 & 255) * factor);
        int green = (int) ((packedColor >> 8 & 255) * factor);
        int blue = (int) ((packedColor & 255) * factor);
        return red << 16 | green << 8 | blue;
    }

    public Component getComponent() {
        return Component.translatable("screen.daytime_switcher.algorithm." + this.getSerializedName());
    }

    @Override
    public String getSerializedName() {
        return this.name().toLowerCase(Locale.ROOT);
    }
}
