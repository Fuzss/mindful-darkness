package fuzs.mindfuldarkness.common.client.renderer.texture;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.GpuTexture;
import fuzs.mindfuldarkness.common.MindfulDarkness;
import fuzs.mindfuldarkness.common.client.color.DarkeningAlgorithm;
import fuzs.mindfuldarkness.common.client.packs.resources.ColorChangingResourceHandler;
import fuzs.mindfuldarkness.common.config.ClientConfig;
import it.unimi.dsi.fastutil.ints.Int2IntMap;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.*;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import org.jspecify.annotations.Nullable;

import java.util.*;

/**
 * Caches light and dark CPU images for matched textures and patches the active variant into the existing GPU texture.
 * Standalone textures are updated straight through their {@link TextureResources} handle, while atlas sprites reuse
 * vanilla's sprite upload and animation paths so the atlas does not need to be stitched again.
 */
public class ColorChangingTextureManager implements ResourceManagerReloadListener {
    public static final ColorChangingTextureManager INSTANCE = new ColorChangingTextureManager();

    /**
     * Standalone textures are keyed by resource location.
     */
    private final Map<Identifier, StandaloneVariant> standaloneVariants = new HashMap<>();
    /**
     * Atlas sprites are keyed by their stitched SpriteContents instance.
     */
    private final Map<SpriteContents, SpriteVariant> spriteVariants = new HashMap<>();
    /**
     * Set when dark variants were rebuilt in place, so {@link #applyThemeNow()} must upload them even though byMipLevel
     * is current.
     */
    private boolean updatePending;
    /**
     * Re-entry guard for vanilla {@link SpriteContents#increaseMipLevel} generating the dark mip chain below.
     */
    private boolean generatingDarkMipLevels;

    private ColorChangingTextureManager() {
        // NO-OP
    }

    @Override
    public void onResourceManagerReload(ResourceManager resourceManager) {
        // Registered after vanilla's atlas listener, so reloaded atlases are already uploaded here.
        this.applyTheme();
    }

    public synchronized TextureContents prepareStandalone(Identifier identifier, TextureContents content) {
        if (!ColorChangingResourceHandler.INSTANCE.matchesPath(identifier)) {
            return content;
        }

        NativeImage light = content.image();
        double textureDarkness = MindfulDarkness.CONFIG.get(ClientConfig.class).textureDarkness.get();
        DarkeningAlgorithm darkeningAlgorithm = MindfulDarkness.CONFIG.get(ClientConfig.class).darkeningAlgorithm.get();
        NativeImage dark = ColorChangingResourceHandler.darkenImage(light, textureDarkness, darkeningAlgorithm);
        StandaloneVariant variant = new StandaloneVariant(light, dark);
        StandaloneVariant old = this.standaloneVariants.put(identifier, variant);
        if (old != null) {
            old.closeCachedImages();
        }

        boolean darkTheme = MindfulDarkness.CONFIG.get(ClientConfig.class).darkTheme.get();
        // Vanilla closes this content after uploading it, so hand it a disposable copy.
        NativeImage upload = ColorChangingResourceHandler.copyImage(darkTheme ? dark : light);
        return new TextureContents(upload, content.metadata());
    }

    public synchronized void onStandaloneTextureCreated(Identifier identifier, TextureResources texture) {
        StandaloneVariant variant = this.standaloneVariants.get(identifier);
        if (variant != null) {
            variant.liveTexture = texture;
        }
    }

    public synchronized void registerSprite(SpriteContents contents, NativeImage lightImage) {
        if (this.spriteVariants.containsKey(contents)) {
            return;
        }

        double textureDarkness = MindfulDarkness.CONFIG.get(ClientConfig.class).textureDarkness.get();
        DarkeningAlgorithm darkeningAlgorithm = MindfulDarkness.CONFIG.get(ClientConfig.class).darkeningAlgorithm.get();
        NativeImage darkImage = ColorChangingResourceHandler.darkenImage(lightImage,
                textureDarkness,
                darkeningAlgorithm);
        this.spriteVariants.put(contents, new SpriteVariant(lightImage, darkImage));
    }

    public synchronized void onSpriteMipLevelsBuilt(SpriteContents contents, int mipLevel) {
        if (this.generatingDarkMipLevels) {
            // Nested call made by generateDarkMipLevels(); the outer call captures the result.
            return;
        }

        SpriteVariant variant = this.spriteVariants.get(contents);
        if (variant == null) {
            return;
        }

        variant.lightMipLevels = contents.byMipLevel;
        this.generateDarkMipLevels(contents, variant, mipLevel, variant.darkMipLevels);
    }

    private void generateDarkMipLevels(SpriteContents contents, SpriteVariant variant, int mipLevel, NativeImage[] darkSource) {
        // Temporarily swap byMipLevel so vanilla generates the dark chain using the sprite's original mipmap settings.
        this.generatingDarkMipLevels = true;
        contents.byMipLevel = darkSource;
        try {
            contents.increaseMipLevel(mipLevel);
            variant.darkMipLevels = contents.byMipLevel;
        } finally {
            this.generatingDarkMipLevels = false;
            if (variant.lightMipLevels != null) {
                contents.byMipLevel = variant.lightMipLevels;
            }
        }
    }

    public synchronized void onSpriteClosing(SpriteContents contents) {
        SpriteVariant variant = this.spriteVariants.remove(contents);
        if (variant == null) {
            return;
        }

        // Vanilla closes whichever chain is active, so release the other cached one.
        NativeImage[] activeMipLevels = contents.byMipLevel;
        if (activeMipLevels != variant.darkMipLevels) {
            closeImages(variant.darkMipLevels);
        }

        if (variant.lightMipLevels != null && activeMipLevels != variant.lightMipLevels) {
            closeImages(variant.lightMipLevels);
        }
    }

    public void onDarkeningSettingsChanged() {
        if (!(boolean) MindfulDarkness.CONFIG.get(ClientConfig.class).darkTheme.get()) {
            return;
        }

        this.refreshDarkVariants();
        this.applyTheme();
    }

    public void refreshDarkVariants() {
        runOnRenderThread(this::refreshDarkVariantsNow);
    }

    private synchronized void refreshDarkVariantsNow() {
        double textureDarkness = MindfulDarkness.CONFIG.get(ClientConfig.class).textureDarkness.get();
        DarkeningAlgorithm darkeningAlgorithm = MindfulDarkness.CONFIG.get(ClientConfig.class).darkeningAlgorithm.get();
        // Share one pixel-to-darkened-colour cache across every texture in this refresh.
        Int2IntMap colorCache = new Int2IntOpenHashMap();

        for (StandaloneVariant variant : this.standaloneVariants.values()) {
            NativeImage dark = ColorChangingResourceHandler.darkenImage(variant.light,
                    textureDarkness,
                    darkeningAlgorithm,
                    colorCache);
            NativeImage oldDark = variant.dark;
            variant.dark = dark;
            closeImage(oldDark);
        }

        for (Map.Entry<SpriteContents, SpriteVariant> entry : this.spriteVariants.entrySet()) {
            SpriteContents contents = entry.getKey();
            SpriteVariant variant = entry.getValue();
            NativeImage darkImage = ColorChangingResourceHandler.darkenImage(variant.lightSource,
                    textureDarkness,
                    darkeningAlgorithm,
                    colorCache);
            NativeImage[] oldDarkMipLevels = variant.darkMipLevels;
            // If dark mips were active, keep byMipLevel on the replacement chain before closing the old images.
            boolean darkWasActive = contents.byMipLevel == oldDarkMipLevels;
            if (variant.lightMipLevels != null) {
                this.generateDarkMipLevels(contents,
                        variant,
                        variant.lightMipLevels.length - 1,
                        new NativeImage[]{darkImage});
            } else {
                variant.darkMipLevels = new NativeImage[]{darkImage};
            }

            if (darkWasActive) {
                contents.byMipLevel = variant.darkMipLevels;
            }

            closeImages(oldDarkMipLevels);
        }

        this.updatePending = MindfulDarkness.CONFIG.get(ClientConfig.class).darkTheme.get();
    }

    public void applyTheme() {
        runOnRenderThread(this::applyThemeNow);
    }

    private synchronized void applyThemeNow() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null || minecraft.getAtlasManager() == null) {
            return;
        }

        boolean darkTheme = MindfulDarkness.CONFIG.get(ClientConfig.class).darkTheme.get();
        Set<SpriteContents> changedSprites = new HashSet<>();
        boolean updatePending = this.updatePending;
        this.updatePending = false;

        // Point each matched sprite at the target mip chain; only changed sprites need to be patched into their atlas.
        for (Map.Entry<SpriteContents, SpriteVariant> entry : this.spriteVariants.entrySet()) {
            SpriteContents contents = entry.getKey();
            SpriteVariant variant = entry.getValue();
            NativeImage[] target = darkTheme ? variant.darkMipLevels : variant.lightMipLevels;
            if (target == null || (variant.lightMipLevels == null && !darkTheme)) {
                continue;
            }

            if (updatePending || contents.byMipLevel != target) {
                contents.byMipLevel = target;
                changedSprites.add(contents);
            }
        }

        if (!changedSprites.isEmpty()) {
            minecraft.getAtlasManager().forEach((Identifier id, TextureAtlas atlas) -> {
                this.patchAtlas(atlas, changedSprites);
            });
        }

        // Overwrite standalone 2D GPU textures in place so existing handles and extracted render states stay valid.
        for (StandaloneVariant variant : this.standaloneVariants.values()) {
            NativeImage image = darkTheme ? variant.dark : variant.light;
            TextureResources liveTexture = variant.liveTexture;
            if (liveTexture != null && !liveTexture.texture().isClosed()) {
                image.writeToGpuTexture(RenderSystem.getDevice().createCommandEncoder(),
                        liveTexture.texture(),
                        0,
                        0,
                        0,
                        0);
            }
        }
    }

    private void patchAtlas(TextureAtlas atlas, Set<SpriteContents> changedSprites) {
        List<TextureAtlasSprite> atlasSprites = atlas.sprites;
        if (atlasSprites.isEmpty()) {
            return;
        }

        List<TextureAtlasSprite> staticSprites = new ArrayList<>();
        boolean changedAnimatedSprites = false;
        for (TextureAtlasSprite sprite : atlasSprites) {
            if (!changedSprites.contains(sprite.contents())) {
                continue;
            }

            if (sprite.isAnimated()) {
                changedAnimatedSprites = true;
            } else {
                staticSprites.add(sprite);
            }
        }

        if (staticSprites.isEmpty() && !changedAnimatedSprites) {
            return;
        }

        GpuTexture atlasTexture;
        try {
            atlasTexture = atlas.getTexture().texture();
        } catch (IllegalStateException exception) {
            // The atlas has not been initialized yet during an early resource reload.
            return;
        }

        if (atlas.mipViews.length == 0) {
            return;
        }

        if (!staticSprites.isEmpty()) {
            TextureAtlasPatchHelper.patchStaticSprites(atlas, atlasTexture, staticSprites);
        }

        if (changedAnimatedSprites) {
            TextureAtlasPatchHelper.patchAnimatedSprites(atlas, changedSprites);
        }
    }

    private static void closeImages(@Nullable NativeImage[] images) {
        if (images == null) {
            return;
        }

        for (NativeImage image : images) {
            closeImage(image);
        }
    }

    private static void closeImage(@Nullable NativeImage image) {
        if (image != null && !image.isClosed()) {
            image.close();
        }
    }

    private static void runOnRenderThread(Runnable task) {
        if (RenderSystem.isOnRenderThread()) {
            task.run();
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft != null) {
            minecraft.execute(task);
        }
    }

    // Cached CPU variants plus the GPU handle of the most recent vanilla upload.
    private static class StandaloneVariant {
        private final NativeImage light;
        private NativeImage dark;
        // A released handle is skipped via isClosed() until the next upload replaces it here.
        private @Nullable TextureResources liveTexture;

        private StandaloneVariant(NativeImage light, NativeImage dark) {
            this.light = light;
            this.dark = dark;
        }

        private void closeCachedImages() {
            closeImage(this.light);
            closeImage(this.dark);
        }
    }

    private static class SpriteVariant {
        private final NativeImage lightSource;
        private @Nullable NativeImage[] lightMipLevels;
        private NativeImage[] darkMipLevels;

        private SpriteVariant(NativeImage lightSource, NativeImage darkSource) {
            this.lightSource = lightSource;
            this.darkMipLevels = new NativeImage[]{darkSource};
        }
    }
}
