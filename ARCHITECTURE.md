# Texture Architecture

Mindful Darkness can switch between light and dark GUI textures without reloading resource packs. The trick is not to rebuild textures when the theme changes: vanilla already knows how to update parts of existing GPU textures, and this mod reuses those paths.

The central piece is `ColorChangingTextureManager` in `Common/src/main/java/fuzs/mindfuldarkness/common/client/renderer/texture/ColorChangingTextureManager.java`. It keeps two CPU-side versions of every texture the mod touches (light and dark) and writes the selected one into the **existing** GPU texture when needed. There is only ever one GPU texture per original texture or atlas.

## Why a simple swap is not enough

Vanilla loads textures in two different ways:

- **Standalone 2D textures** go through `TextureManager` and `TextureProvider2d`. They are loaded lazily the first time something asks for them and uploaded as one `GpuTexture`.
- **Atlas textures** are stitched by `AtlasManager` / `SpriteLoader`. Individual sprite images end up as `SpriteContents`, are packed into a larger `TextureAtlas`, and the atlas is uploaded once. Animated sprites additionally get their own per-frame GPU textures managed by `SpriteContents.AnimationState`.

Releasing a standalone texture and letting it reload used to be enough for GUI images, but it cannot work for atlas sprites: the atlas is a shared texture, and dropping it means re-stitching and re-uploading everything. Instead, the mod keeps the atlas allocation and overwrites only the sprite rectangles that changed.

## The two sides

### Standalone textures

`TextureProvider2dMixin` hooks two lifecycle methods of vanilla's `TextureProvider2d`:

- `prepareState` decodes the PNG into a `TextureContents`. On return, `ColorChangingTextureManager.prepareStandalone` takes ownership of the decoded light image, creates a dark copy, and stores both in a `StandaloneVariant`. It returns a `TextureContents` containing a disposable copy of the currently active variant so vanilla's normal upload path can proceed.
- `createTexture` runs completely unchanged. Vanilla builds the sampler from the texture metadata and calls `TextureResources.from2dImage`; the mixin only observes the returned `TextureResources` afterwards and records it on the variant as the live GPU texture.

The manager no longer keeps a separate map of live textures. `applyTheme` walks all variants and calls `NativeImage#writeToGpuTexture` directly on the live texture, skipping handles whose `GpuTexture#isClosed()` is true (for example after a vanilla texture release). Vanilla uses the same write method for the initial 2D upload in `TextureResources.from2dImage`; overwriting an existing 2D texture with it updates every handle and render state that already references it.

### Atlas sprites

Atlas sprites are tracked by `SpriteContents`, not by file path. `SpriteContentsMixin` hooks vanilla sprite construction and lifecycle:

- At construction, `registerSprite` takes the light source image and creates a dark copy. The sprite's mipmap strategy, alpha cutoff bias, and transparency stay where vanilla keeps them on `SpriteContents`; the manager does not copy them.
- When vanilla's `increaseMipLevel` finishes building the light mip chain, `onSpriteMipLevelsBuilt` stores that chain as `lightMipLevels`. It then points `SpriteContents.byMipLevel` at the dark source, calls vanilla `SpriteContents#increaseMipLevel` again so vanilla itself generates the matching `darkMipLevels`, captures the result, and restores the light chain. A small re-entrancy flag makes the inner mixin callback ignore that nested call. `SpriteContents.byMipLevel` is left on the light chain, so vanilla's first atlas upload behaves normally.
- On close, `onSpriteClosing` removes the variant and closes whichever of the two chains vanilla is not about to close itself.

Vanilla uploads the atlas using `SpriteContents.byMipLevel`. The manager therefore switches the active mip chain by pointing `byMipLevel` at `lightMipLevels` or `darkMipLevels` before asking vanilla's upload helpers to read it. The same buffer is then used to overwrite the sprite's region in the atlas.

## What happens on a toggle

`applyTheme` always runs on the render thread; if it is called from another thread it is queued through `Minecraft#execute`.

1. For every matched sprite, the manager chooses the target mip chain. If the chain actually changed (or `forcePatch` is set because the light/dark images were regenerated), it updates `SpriteContents.byMipLevel` and adds the sprite to `changedSprites`.
2. If any sprites changed, it walks every atlas via `Minecraft#getAtlasManager().forEach(...)` and calls `patchAtlas`.
3. `patchAtlas` splits matched sprites into static and animated ones and asks `patchStaticSprites` / `patchAnimatedSprites` to update them in place.
4. Independently of atlases, every standalone variant with a live `TextureResources` has its active `NativeImage` written into the existing `GpuTexture`.
5. Nothing is reloaded or stitched. Textures that have not been loaded yet do nothing now; the next `createTexture` call will simply pick the currently active variant.

### Static sprites

`patchStaticSprites` is adapted from vanilla's `TextureAtlas#uploadInitialContents`. Vanilla already uploads every static sprite into a new atlas using this exact set of steps, so the manager copies the same steps but targets an already existing atlas:

- Build one UBO entry per sprite with `TextureAtlasSprite#uploadSpriteUbo`.
- Create a scratch GPU texture per sprite and upload each mip level with `TextureAtlasSprite#uploadFirstFrame` (which reads `SpriteContents.byMipLevel`).
- Open a color-only render pass for each atlas mip level and bind `RenderPipelines.ANIMATE_SPRITE_BLIT`.
- For every sprite, bind its scratch view as `Sprite` and its UBO slice as `SpriteAnimationInfo`, then draw a quad.

The render pass uses the `COLOR_ONLY` layout without a clear color. That means it loads the existing atlas mip level and writes over it, leaving unrelated sprites untouched. This is the same behavior vanilla relies on every animation tick: `TextureAtlas#uploadAnimationFrames` draws animated sprites into an already existing atlas.

Reusing the `ANIMATE_SPRITE_BLIT` path is important because it handles atlas padding, mip scaling, and the sprite's atlas position exactly like vanilla. The manager does not calculate source or destination pixel coordinates itself.

### Animated sprites

Animated sprites are more involved because `SpriteContents.AnimationState` creates its own per-frame GPU textures at atlas upload time. Changing `SpriteContents.byMipLevel` alone does not update those frame textures.

`patchAnimatedSprites` combines two vanilla mechanisms:

- Vanilla's `TextureAtlas#upload` builds one `AnimationState` per animated sprite, in `TextureAtlas.sprites` order, using slices of the atlas's `spriteUbos` buffer and `TextureAtlasSprite#createAnimationState`.
- Vanilla's `TextureAtlas#uploadAnimationFrames` redraws those states into the atlas each tick by opening a `COLOR_ONLY` pass per mip and calling `AnimationState#drawToAtlas(renderPass, state.getDrawUbo(level))`.

The manager repeats the first step only for matched animated sprites: it finds each sprite's index among animated sprites, creates a new state from the active mip chain using the matching slice of `spriteUbos`, closes the old state, and replaces the entry in a copy of `animatedTexturesStates`. It then calls vanilla's `TextureAtlas#uploadAnimationFrames` directly; the replacement states start dirty, so vanilla redraws their current frames immediately, and future ticks continue animating them normally.

To do this, `mindfuldarkness.classtweaker` widens a few vanilla internals that have no public accessors:

- `TextureAtlas.sprites` — needed to map animated sprite order to animation state order.
- `TextureAtlas.animatedTexturesStates` — the list of state objects to replace.
- `TextureAtlas.spriteUbos` — the existing UBO buffer whose slices are reused by the new states.
- `TextureAtlas.mipViews` — the atlas's persistent per-mip views, reused by the static sprite patch.
- `TextureAtlas#uploadAnimationFrames` — the vanilla method that redraws changed animation states.
- `SpriteContents.byMipLevel` — the active mip chain that vanilla upload and mip-generation helpers read.

The atlas itself is not replaced and no sprite layout is changed; only pixel uploads happen.

## Changing brightness or the darkening algorithm

Darkening is not just a shader uniform. The dark image is a CPU-side pixel transformation produced by `ColorChangingResourceHandler.darkenImage` (which calls the configured `DarkeningAlgorithm`). Changing the intensity or algorithm therefore requires regenerating the dark images, but still does not require a resource reload.

`ClientConfig#afterConfigReload` compares the previous theme, intensity, and algorithm values with the new ones:

- If intensity or algorithm changed, it calls `refreshDarkVariants`. On the render thread, `refreshDarkVariantsNow` rebuilds every standalone dark image and every dark sprite mip chain from the stored light sources. A shared `Int2IntMap` color cache is used across the pass so repeated colors in flat GUI art are only transformed once.
- If a sprite was displaying its dark chain, `byMipLevel` is moved to the new dark chain before the old one is closed. When dark mode is active, `forcePatch` is set because the pointer has already moved, so `applyTheme` must explicitly re-upload all matched sprites rather than relying on pointer inequality.
- If the theme is dark, `applyTheme` is called as well. If the theme is light, the new dark variants stay cached until the next switch to dark.

When the theme value itself changes, only `applyTheme` runs; the cached variants are already there.

The in-game `PixelConfigScreen` applies intensity and algorithm changes live. Its controls set `textureUpdatePending`, and `extractRenderState` calls `ColorChangingTextureManager#onDarkeningSettingsChanged()` once per frame before extracting the screen. Coalescing into one call per frame avoids doing the upload work for every individual slider or click event. `valueUpdatePending` is separate and only controls whether the settings are saved when the screen closes. Font brightness is handled by the font-color code and does not require a texture update.

## Loading, reloading, and cleanup

`ColorChangingTextureManager` itself is registered as a `ResourceManagerReloadListener` after the vanilla `ATLASES` listener in `MindfulDarknessClient`. That ordering matters:

- During the initial resource load, vanilla uploads all atlas sprites in their light variant, including building animation states from the light chain.
- Once the atlas reload has completed, `onResourceManagerReload` calls `applyTheme`. If dark mode is enabled at startup, the manager switches the variants and patches the atlases before anything is rendered.
- On a later resource pack reload, new `SpriteContents` and standalone providers are created and old ones are released/closed; the same post-atlas `applyTheme` updates the newly uploaded textures to the active theme. A toggle that happens while a reload is in progress is handled the same way because the final apply uses whatever theme is active.
- The `TextureProvider2d` hooks can run on loading worker threads while toggles run on the render thread, so manager registration and lookup methods are synchronized.

When a `SpriteContents` closes, only the inactive mip chain is closed by the manager; vanilla's `close` then closes the active `byMipLevel` chain. Standalone variants are replaced when their provider prepares a new resource, at which point the old cached light/dark images are closed. Releasing a GPU texture does not need special bookkeeping: the next upload overwrites `liveTexture`, and a closed handle is skipped by the `isClosed()` check until then.

## Where vanilla already does this

Most of the "magic" is not custom GPU work: it is exposed or reused vanilla behavior.

| Vanilla mechanism | Where vanilla uses it | How this mod uses it |
| --- | --- | --- |
| Incremental sprite draw into a live atlas with `ANIMATE_SPRITE_BLIT` | `TextureAtlas#uploadInitialContents` draws static sprites; `TextureAtlas#uploadAnimationFrames` redraws animated sprites every tick | `patchStaticSprites` redraws only changed sprite rectangles in the existing atlas |
| Per-frame sprite GPU textures and redraw | `SpriteContents.AnimationState` is created in `TextureAtlas#upload` and drawn by `AnimationState#drawToAtlas` | `patchAnimatedSprites` rebuilds matched states from the active mip chain and calls vanilla `TextureAtlas#uploadAnimationFrames` |
| UBO layout and scratch textures for sprite uploads | `TextureAtlasSprite#uploadSpriteUbo`, `TextureAtlasSprite#uploadFirstFrame`, `SpriteContents.UBO_SIZE` | Reused directly so padding, mip scaling, and coordinates match vanilla |
| Loading a render pass over an existing attachment | `uploadAnimationFrames` creates a `COLOR_ONLY` pass without a clear and draws sprites | The atlas patch passes also load the existing atlas mip level instead of clearing it |
| Mip chain generation with sprite metadata | `SpriteContents#increaseMipLevel` calls `MipmapGenerator.generateMipLevels` using the sprite's stored metadata | Vanilla `SpriteContents#increaseMipLevel` itself builds the dark chain while pointed at the dark source |
| Lazy 2D texture lifecycle and sampler setup | `TextureProvider2d#prepareState`, `createTexture` | `prepareState` caches light/dark variants and supplies the active copy; vanilla `createTexture` does the sampler setup and upload, and its result is recorded |
| Full-image GPU upload for 2D textures | `TextureResources.from2dImage` calls `NativeImage#writeToGpuTexture` | The same method overwrites an existing standalone texture in place |
| Atlas enumeration and reload ordering | `AtlasManager#forEach`; resource reload listeners ordered relative to `ATLASES` | The manager visits every atlas and applies the theme after atlases finish uploading |
| Internal atlas state | `TextureAtlas` owns `sprites`, `animatedTexturesStates`, `spriteUbos`, and `mipViews`; `SpriteContents` owns `byMipLevel` | Exposed through `mindfuldarkness.classtweaker` so the manager can reuse the existing animation layout, mip views, and upload helpers |

The trade-off is CPU memory for the extra dark copies of matched sprites and textures, while GPU memory stays at one texture per texture/atlas. Toggling is just GPU writes; changing the darkening algorithm or intensity additionally re-runs the pixel transformation on the CPU, which is why the color cache and once-per-frame live update exist.
