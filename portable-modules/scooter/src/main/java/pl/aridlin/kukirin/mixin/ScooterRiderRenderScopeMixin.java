package pl.aridlin.kukirin.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Mixin;
import pl.aridlin.kukirin.Scooter;

@Mixin(PlayerRenderer.class)
abstract class ScooterRiderRenderScopeMixin {
    @WrapMethod(method = "render(Lnet/minecraft/client/player/AbstractClientPlayer;FF"
        + "Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V")
    private void kukirin$renderRider(AbstractClientPlayer player, float yaw, float partialTick, PoseStack pose,
                                     MultiBufferSource buffers, int light, Operation<Void> render) {
        if (!(player.getVehicle() instanceof Scooter scooter)) {
            render.call(player, yaw, partialTick, pose, buffers, light);
            return;
        }
        float oldBodyYaw = player.yBodyRot;
        float oldPreviousBodyYaw = player.yBodyRotO;
        pose.pushPose();
        try {
            player.yBodyRot = riderYaw(scooter.getYRot(), player.getYRot());
            player.yBodyRotO = riderYaw(scooter.yRotO, player.yRotO);
            pose.translate(0, scooter.suspension(partialTick) + scooter.stepOffset(partialTick), 0);
            render.call(player, yaw, partialTick, pose, buffers, light);
        } finally {
            player.yBodyRot = oldBodyYaw;
            player.yBodyRotO = oldPreviousBodyYaw;
            pose.popPose();
        }
    }

    private static float riderYaw(float vehicleYaw, float headYaw) {
        return vehicleYaw + Mth.clamp(Mth.wrapDegrees(headYaw - vehicleYaw) * .06F, -4, 4);
    }
}
