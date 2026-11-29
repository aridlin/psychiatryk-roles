package pl.aridlin.hammer.mixin;

import net.minecraft.client.model.PlayerModel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pl.aridlin.hammer.HammerClient;
import pl.aridlin.hammer.HammerMod;

@Mixin(PlayerModel.class)
abstract class HammerPlayerArms {
    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void hammerShoulder(LivingEntity actor, float stride, float speed, float age, float yaw, float pitch, CallbackInfo callback) {
        if (!HammerClient.drawingGrip && actor instanceof Player player && player.getMainHandItem().is(HammerMod.HAMMER.get())) {
            HammerClient.thirdPerson(player, (PlayerModel<?>)(Object)this, age - (float)Math.floor(age));
        }
    }
}
