package pl.aridlin.evidence.mixin;

import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pl.aridlin.evidence.CameraClient;

@Mixin({PlayerModel.class})
abstract class PlayerThrowPose {
   @Inject(
      method = {"setupAnim"},
      at = {@At("TAIL")}
   )
   private void evidencePose(LivingEntity var1, float var2, float var3, float var4, float var5, float var6, CallbackInfo var7) {
      if (var1 instanceof Player var8) {
         float var9 = CameraClient.overhead(var8, var4 - (float)Math.floor(var4));
         if (var9 != 0.0F) {
            PlayerModel var10 = (PlayerModel)(Object)this;
            boolean var11 = var8.getUsedItemHand() == InteractionHand.OFF_HAND ? var8.getMainArm() == HumanoidArm.RIGHT : var8.getMainArm() == HumanoidArm.LEFT;
            ModelPart var12 = var11 ? var10.leftArm : var10.rightArm;
            ModelPart var13 = var11 ? var10.leftSleeve : var10.rightSleeve;
            float var14 = var11 ? 1.0F : -1.0F;
            var12.xRot += var9 * 2.3F;
            var12.zRot = var12.zRot + var14 * Math.abs(var9) * 0.39F;
            var12.yRot = var12.yRot - var14 * Math.abs(var9) * 0.29F;
            var10.body.yRot += var14 * var9 * 0.16F;
            var10.jacket.copyFrom(var10.body);
            var13.copyFrom(var12);
         }
      }
   }
}
