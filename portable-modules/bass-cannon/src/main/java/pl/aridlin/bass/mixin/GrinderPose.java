package pl.aridlin.bass.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import pl.aridlin.bass.BassArt;

@Mixin(LivingEntityRenderer.class)
abstract class GrinderPose {
    @Shadow protected abstract float getFlipDegrees(LivingEntity entity);

    @Inject(method="render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
        at=@At(value="INVOKE",target="Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V",ordinal=0,shift=At.Shift.AFTER))
    private void bass$squeeze(LivingEntity entity,float yaw,float partial,PoseStack pose,MultiBufferSource buffers,
                               int light,CallbackInfo callback) {
        BassArt.grinderPose(entity,partial,pose);
    }

    @Inject(method="getOverlayCoords",at=@At("RETURN"),cancellable=true)
    private static void bass$hurtOverlay(LivingEntity entity, float whiteOverlay, CallbackInfoReturnable<Integer> result) {
        if (BassArt.grinderRed(entity)) {
            result.setReturnValue(OverlayTexture.pack(BassArt.GRINDER_OVERLAY_U, BassArt.GRINDER_OVERLAY_V));
        }
    }

    @Redirect(method="setupRotations", at=@At(value="INVOKE", ordinal=0,
        target="Lnet/minecraft/client/renderer/entity/LivingEntityRenderer;getFlipDegrees(Lnet/minecraft/world/entity/LivingEntity;)F"))
    private float bass$keepUpright(LivingEntityRenderer<?, ?> renderer, LivingEntity entity) {
        return BassArt.grinderRed(entity) ? 0 : getFlipDegrees(entity);
    }
}
