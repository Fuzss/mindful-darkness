plugins {
    id("fuzs.multiloader.multiloader-convention-plugins-common")
}

dependencies {
    modCompileOnlyApi(sharedLibs.puzzleslib.common)
}

multiloader {
    mixins {
        clientMixin("GuiTextRenderStateMixin", "SpriteContentsMixin", "TextureProvider2dMixin")
    }
}
