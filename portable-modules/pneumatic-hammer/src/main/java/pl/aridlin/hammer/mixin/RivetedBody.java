package pl.aridlin.hammer.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import pl.aridlin.hammer.RivetArt;

@Mixin(LivingEntityRenderer.class)
abstract class RivetedBody {
    @Shadow protected EntityModel<?> model;

    private static final String RENDER = "render(Lnet/minecraft/world/entity/LivingEntity;FF"
        + "Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V";

    @Inject(method=RENDER,
        at=@At(value="INVOKE", target="Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V", ordinal=0, shift=At.Shift.AFTER))
    private void hammer$pivot(LivingEntity entity, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light,
                              CallbackInfo callback) {
        RivetArt.rotateBody(entity,pose,partial);
    }

    @Inject(method=RENDER, at=@At(value="INVOKE", shift=At.Shift.AFTER,
        target="Lnet/minecraft/client/model/EntityModel;setupAnim(Lnet/minecraft/world/entity/Entity;FFFFF)V"))
    private void hammer$sag(LivingEntity entity, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light,
                            CallbackInfo callback) {
        if (model instanceof HumanoidModel<?> humanoid) RivetArt.sag(entity,humanoid);
    }

    @Inject(method="setupRotations",at=@At("HEAD"),cancellable=true)
    private void hammer$skipFall(LivingEntity entity, PoseStack pose, float bob, float yaw, float partial, float scale,
                                 CallbackInfo callback) {
        if (RivetArt.hanging(entity)) {
            pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(180-RivetArt.hangingYaw(entity)));
            callback.cancel();
        }
    }

    @Inject(method="getOverlayCoords", at=@At("RETURN"), cancellable=true)
    private static void hammer$fadeHurtFlash(LivingEntity entity, float overlay, CallbackInfoReturnable<Integer> result) {
        if (entity.deathTime > 6 && RivetArt.hanging(entity)) {
            result.setReturnValue(OverlayTexture.pack(overlay, false));
        }
    }
}
