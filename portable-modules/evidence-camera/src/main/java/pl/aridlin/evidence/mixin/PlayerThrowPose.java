package pl.aridlin.evidence.mixin;

import net.minecraft.client.model.PlayerModel;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pl.aridlin.evidence.CameraClient;

@Mixin(PlayerModel.class)
abstract class PlayerThrowPose {
    @Inject(method = "setupAnim", at = @At("TAIL"))
    private void evidencePose(LivingEntity entity, float stride, float amount, float age, float yaw, float pitch, CallbackInfo ci) {
        if (!(entity instanceof Player player)) return;
        float pose = CameraClient.overhead(player, age - (float)Math.floor(age));
        if (pose == 0) return;
        var model = (PlayerModel<?>) (Object)this;
        boolean left = player.getUsedItemHand() == net.minecraft.world.InteractionHand.OFF_HAND
            ? player.getMainArm() == HumanoidArm.RIGHT : player.getMainArm() == HumanoidArm.LEFT;
        var arm = left ? model.leftArm : model.rightArm;
        var sleeve = left ? model.leftSleeve : model.rightSleeve;
        float side = left ? 1f : -1f;
        arm.xRot += pose * 2.30f;
        arm.zRot += side * Math.abs(pose) * .39f;
        arm.yRot -= side * Math.abs(pose) * .29f;
        model.body.yRot += side * pose * .16f;
        model.jacket.copyFrom(model.body);
        sleeve.copyFrom(arm);
    }
}
