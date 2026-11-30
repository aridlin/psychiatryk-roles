package pl.aridlin.bass.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EnderDragonRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pl.aridlin.bass.BassArt;

// The dragon draws its body directly rather than using LivingEntityRenderer.
@Mixin(EnderDragonRenderer.class)
abstract class DragonGrinderPose {
    private static final String RENDER = "render(Lnet/minecraft/world/entity/boss/enderdragon/EnderDragon;FF"
        + "Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V";

    @Inject(method=RENDER,
        at=@At(value="INVOKE", target="Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V", ordinal=0, shift=At.Shift.AFTER))
    private void bass$lower(EnderDragon dragon, float yaw, float partial, PoseStack pose, MultiBufferSource buffers,
                            int light, CallbackInfo callback) {
        BassArt.grinderPose(dragon, partial, pose);
    }

    @Redirect(method=RENDER,
        at=@At(value="INVOKE", target="Lnet/minecraft/client/renderer/texture/OverlayTexture;pack(FZ)I"))
    private int bass$hurtTint(float white, boolean hurt, EnderDragon dragon, float yaw, float partial,
                              PoseStack pose, MultiBufferSource buffers, int light) {
        if (BassArt.grinderRed(dragon)) return OverlayTexture.pack(BassArt.GRINDER_OVERLAY_U, BassArt.GRINDER_OVERLAY_V);
        return OverlayTexture.pack(white, hurt);
    }
}
