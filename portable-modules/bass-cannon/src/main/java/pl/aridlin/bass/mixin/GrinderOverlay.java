package pl.aridlin.bass.mixin;

import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pl.aridlin.bass.BassArt;

@Mixin(OverlayTexture.class)
abstract class GrinderOverlay {
    @Shadow @Final private DynamicTexture texture;

    @Inject(method="<init>", at=@At(value="INVOKE", unsafe=true,
        target="Lcom/mojang/blaze3d/platform/NativeImage;upload(IIIIIIIZZZZ)V"))
    private void bass$grinderRed(CallbackInfo callback) {
        // Vanilla uses row 3 for damage and row 10 for normal shading.
        // A separate texel gives the held pose a stronger red in both texture pipelines.
        texture.getPixels().setPixelRGBA(BassArt.GRINDER_OVERLAY_U, BassArt.GRINDER_OVERLAY_V, 0x590B16EE);
    }
}
