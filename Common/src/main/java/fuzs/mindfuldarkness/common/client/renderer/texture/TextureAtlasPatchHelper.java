package fuzs.mindfuldarkness.common.client.renderer.texture;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import fuzs.mindfuldarkness.common.MindfulDarkness;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.SpriteLoader;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Redraws individual sprite regions inside an existing texture atlas without re-stitching it.
 */
public final class TextureAtlasPatchHelper {

    private TextureAtlasPatchHelper() {
        // NO-OP
    }

    /**
     * Uploads the changed sprites into scratch textures and draws them over their regions in the live atlas.
     *
     * @see TextureAtlas#uploadInitialContents()
     */
    public static void patchStaticSprites(TextureAtlas atlas, GpuTexture atlasTexture, List<TextureAtlasSprite> sprites) {
        GpuDevice device = RenderSystem.getDevice();
        int mipLevels = atlas.mipViews.length;
        int maxMipLevel = mipLevels - 1;
        int atlasWidth = atlasTexture.getWidth(0);
        int atlasHeight = atlasTexture.getHeight(0);
        int spriteUboSize = Mth.roundToward(SpriteContents.UBO_SIZE,
                device.getDeviceInfo().limits().minUniformOffsetAlignment());
        int uboBlockSize = spriteUboSize * mipLevels;
        GpuSampler sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST, true);
        List<GpuTexture> scratchTextures = new ArrayList<>();
        List<GpuTextureView[]> scratchViews = new ArrayList<>();
        ByteBuffer buffer = MemoryUtil.memAlloc(sprites.size() * uboBlockSize);
        try {
            for (int i = 0; i < sprites.size(); i++) {
                TextureAtlasSprite sprite = sprites.get(i);
                sprite.uploadSpriteUbo(buffer, i * uboBlockSize, maxMipLevel, atlasWidth, atlasHeight, spriteUboSize);
                Identifier name = sprite.contents().name();
                GpuTexture scratchTexture = device.createTexture(() -> name.toString(),
                        5,
                        GpuFormat.RGBA8_UNORM,
                        sprite.contents().width(),
                        sprite.contents().height(),
                        1,
                        mipLevels);
                scratchTextures.add(scratchTexture);
                GpuTextureView[] views = new GpuTextureView[mipLevels];
                for (int level = 0; level < mipLevels; level++) {
                    sprite.uploadFirstFrame(scratchTexture, level);
                    views[level] = device.createTextureView(scratchTexture);
                }

                scratchViews.add(views);
            }

            try (GpuBuffer spriteUbos = device.createBuffer(() -> MindfulDarkness.MOD_NAME + " sprite UBOs",
                    128,
                    buffer)) {
                for (int level = 0; level < mipLevels; level++) {
                    try (RenderPass renderPass = device.createCommandEncoder()
                            .createRenderPass(() -> MindfulDarkness.MOD_NAME + " patch " + atlas.location(),
                                    RenderPassLayouts.COLOR_ONLY,
                                    atlas.mipViews[level])) {
                        RenderSystem.bindDefaultUniforms(renderPass);
                        renderPass.setPipeline(RenderSystem.getCompiledPipeline(RenderPipelines.ANIMATE_SPRITE_BLIT,
                                renderPass.activeSubpass()));
                        for (int i = 0; i < sprites.size(); i++) {
                            renderPass.setUniform("Sprite", scratchViews.get(i)[level], sampler);
                            renderPass.setUniform("SpriteAnimationInfo",
                                    spriteUbos.slice((long) i * uboBlockSize + (long) level * spriteUboSize,
                                            SpriteContents.UBO_SIZE));
                            renderPass.draw(6, 1, 0, 0);
                        }
                    }
                }
            }
        } finally {
            MemoryUtil.memFree(buffer);
            for (int i = 0; i < scratchTextures.size(); i++) {
                for (GpuTextureView view : scratchViews.get(i)) {
                    view.close();
                }

                scratchTextures.get(i).close();
            }
        }
    }

    /**
     * Rebuilds the matched animation states from the active mip chain, then lets vanilla redraw them immediately.
     *
     * @see TextureAtlas#upload(SpriteLoader.Preparations)
     * @see TextureAtlas#uploadAnimationFrames()
     */
    public static void patchAnimatedSprites(TextureAtlas atlas, Set<SpriteContents> changedSprites) {
        GpuBuffer atlasSpriteUbos = atlas.spriteUbos;
        List<SpriteContents.AnimationState> oldStates = atlas.animatedTexturesStates;
        if (atlasSpriteUbos == null || oldStates.isEmpty()) {
            return;
        }

        GpuDevice device = RenderSystem.getDevice();
        int spriteUboSize = Mth.roundToward(SpriteContents.UBO_SIZE,
                device.getDeviceInfo().limits().minUniformOffsetAlignment());
        int uboBlockSize = spriteUboSize * atlas.mipViews.length;
        List<SpriteContents.AnimationState> newStates = new ArrayList<>(oldStates);
        boolean rebuiltAnyState = false;
        int animationIndex = 0;
        for (TextureAtlasSprite sprite : atlas.sprites) {
            if (!sprite.isAnimated()) {
                continue;
            }

            int stateIndex = animationIndex++;
            if (!changedSprites.contains(sprite.contents()) || stateIndex >= newStates.size()) {
                continue;
            }

            SpriteContents.AnimationState newState = sprite.createAnimationState(atlasSpriteUbos.slice(
                    (long) stateIndex * uboBlockSize, uboBlockSize), spriteUboSize);
            if (newState != null) {
                SpriteContents.AnimationState oldState = newStates.set(stateIndex, newState);
                if (oldState != null) {
                    oldState.close();
                }

                rebuiltAnyState = true;
            }
        }

        if (!rebuiltAnyState) {
            return;
        }

        atlas.animatedTexturesStates = newStates;
        atlas.uploadAnimationFrames();
    }
}
