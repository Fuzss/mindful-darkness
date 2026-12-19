package fuzs.mindfuldarkness.common.mixin.client;

import fuzs.mindfuldarkness.common.client.renderer.texture.ColorChangingTextureManager;
import net.minecraft.client.renderer.texture.TextureContents;
import net.minecraft.client.renderer.texture.TextureProvider2d;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(TextureProvider2d.class)
abstract class TextureProvider2dMixin {
    @Inject(method = "prepareState(Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/resources/Identifier;)Lnet/minecraft/client/renderer/texture/TextureContents;",
            at = @At("RETURN"),
            cancellable = true)
    public void prepareState(ResourceManager resourceManager, Identifier identifier, CallbackInfoReturnable<TextureContents> callback) {
        TextureContents content = callback.getReturnValue();
        TextureContents replacement = ColorChangingTextureManager.INSTANCE.prepareStandalone(identifier, content);
        if (replacement != content) {
            callback.setReturnValue(replacement);
        }
    }

    @Inject(method = "createTexture(Lnet/minecraft/client/renderer/texture/TextureContents;Lnet/minecraft/resources/Identifier;)Lnet/minecraft/client/renderer/texture/TextureResources;",
            at = @At("RETURN"))
    public void createTexture(TextureContents state, Identifier identifier, CallbackInfoReturnable<TextureResources> callback) {
        ColorChangingTextureManager.INSTANCE.onStandaloneTextureCreated(identifier, callback.getReturnValue());
    }
}
