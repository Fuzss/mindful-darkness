package fuzs.mindfuldarkness.common.mixin.client;

import fuzs.mindfuldarkness.common.client.handler.FontColorHandler;
import net.minecraft.client.renderer.state.gui.GuiTextRenderState;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GuiTextRenderState.class)
abstract class GuiTextRenderStateMixin {
    @Shadow
    @Final
    @Mutable
    private FormattedCharSequence text;
    @Shadow
    @Final
    @Mutable
    private int color;

    @Inject(method = "<init>", at = @At("RETURN"))
    public void init$adjustTextColors(CallbackInfo callback) {
        if (!FontColorHandler.shouldTransformText()) {
            return;
        }

        this.color = FontColorHandler.processTextColor(this.color);
        this.text = FontColorHandler.processFormattedText(this.text);
    }
}
