package pl.aridlin.psychiatryk.confetti.mixin;

import net.minecraft.client.model.PlayerModel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pl.aridlin.psychiatryk.confetti.ConfettiWandMod;
import pl.aridlin.psychiatryk.confetti.WandClient;

@Mixin(PlayerModel.class)
abstract class PlayerBonkPoseMixin {
    @Inject(method = "setupAnim", at = @At("TAIL"))
    private void confetti$poseBonk(LivingEntity entity, float limbSwing, float swingAmount,
                                    float age, float yaw, float pitch, CallbackInfo callback) {
        if (!(entity instanceof Player player) || !player.getMainHandItem().is(ConfettiWandMod.WAND.get())) return;
        float progress = WandClient.bonkProgress(player.getUUID());
        if (progress >= 1) return;
        var model = (PlayerModel<?>) (Object) this;
        boolean left = player.getMainArm() == HumanoidArm.LEFT;
        var arm = left ? model.leftArm : model.rightArm;
        var sleeve = left ? model.leftSleeve : model.rightSleeve;
        float strike = WandClient.rebound(progress);
        float blend = Math.min(1, Math.min(progress * 12, (1 - progress) * 6));
        float side = left ? 1 : -1;
        arm.xRot = Mth.lerp(blend, arm.xRot, .48F - strike * 2.49F);
        arm.yRot = Mth.lerp(blend, arm.yRot, side * (.08F + strike * .36F));
        arm.zRot = Mth.lerp(blend, arm.zRot, side * (.25F - strike * .60F));
        sleeve.copyFrom(arm);
    }
}
