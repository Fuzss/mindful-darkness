package fuzs.mindfuldarkness.common.client.handler;

import com.google.common.collect.Sets;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.Identifier;

import java.util.Set;

public class ColorChangedAssetsManager {
    public static final ColorChangedAssetsManager INSTANCE = new ColorChangedAssetsManager();

    private final Set<Identifier> colorChangingTextures = Sets.newHashSet();

    public void add(Identifier path) {
        this.colorChangingTextures.add(path);
    }

    @SuppressWarnings("ConstantValue")
    public void reset() {
        if (!RenderSystem.isOnRenderThread()) {
            return;
        }

        TextureManager textureManager = Minecraft.getInstance().getTextureManager();
        if (textureManager != null) {
            for (Identifier path : this.colorChangingTextures) {
                textureManager.release(path);
            }

            this.colorChangingTextures.clear();
        }
    }
}
