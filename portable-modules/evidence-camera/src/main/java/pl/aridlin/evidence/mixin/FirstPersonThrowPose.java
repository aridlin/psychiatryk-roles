package pl.aridlin.evidence.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pl.aridlin.evidence.CameraClient;
import pl.aridlin.evidence.EvidenceCamera;

@Mixin(ItemInHandRenderer.class)
abstract class FirstPersonThrowPose {
    @Inject(method = "renderArmWithItem", at = @At(value = "INVOKE",
        target = "Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V", shift = At.Shift.AFTER))
    private void evidenceSwing(AbstractClientPlayer player, float partial, float pitch, InteractionHand hand, float swing, ItemStack item,
                               float equip, PoseStack pose, MultiBufferSource buffers, int light, CallbackInfo ci) {
        if (!item.is(EvidenceCamera.CAMERA.get()) && !(item.isEmpty() && hand == InteractionHand.MAIN_HAND)) return;
        float arc = CameraClient.overhead(player, partial);
        float side = hand == InteractionHand.MAIN_HAND == (player.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT) ? 1f : -1f;
        pose.translate(side * .13f * Math.abs(arc), -.17f * arc, -.17f * Math.abs(arc));
        pose.mulPose(Axis.XP.rotationDegrees(arc * 64));
        pose.mulPose(Axis.ZP.rotationDegrees(side * arc * 19));
    }
}
