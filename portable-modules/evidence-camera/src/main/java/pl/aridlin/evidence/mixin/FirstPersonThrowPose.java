package pl.aridlin.evidence.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.At.Shift;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pl.aridlin.evidence.CameraClient;
import pl.aridlin.evidence.EvidenceCamera;

@Mixin({ItemInHandRenderer.class})
abstract class FirstPersonThrowPose {
   @Inject(
      method = {"renderArmWithItem"},
      at = {@At(
         value = "INVOKE",
         target = "Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V",
         shift = Shift.AFTER
      )}
   )
   private void evidenceSwing(
      AbstractClientPlayer var1,
      float var2,
      float var3,
      InteractionHand var4,
      float var5,
      ItemStack var6,
      float var7,
      PoseStack var8,
      MultiBufferSource var9,
      int var10,
      CallbackInfo var11
   ) {
      if (var6.is((Item)EvidenceCamera.CAMERA.get()) || var6.isEmpty() && var4 == InteractionHand.MAIN_HAND) {
         float var12 = CameraClient.overhead(var1, var2);
         float var13 = var4 == InteractionHand.MAIN_HAND == (var1.getMainArm() == HumanoidArm.RIGHT) ? 1.0F : -1.0F;
         var8.translate(var13 * 0.13F * Math.abs(var12), -0.17F * var12, -0.17F * Math.abs(var12));
         var8.mulPose(Axis.XP.rotationDegrees(var12 * 64.0F));
         var8.mulPose(Axis.ZP.rotationDegrees(var13 * var12 * 19.0F));
      }
   }
}
