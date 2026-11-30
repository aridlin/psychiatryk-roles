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

@Mixin({PlayerModel.class})
abstract class HammerPlayerArms {
   @Inject(
      method = {"setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V"},
      at = {@At("TAIL")}
   )
   private void hammerShoulder(LivingEntity var1, float var2, float var3, float var4, float var5, float var6, CallbackInfo var7) {
      if (!HammerClient.drawingGrip && var1 instanceof Player var8 && HammerMod.isHammer(var8.getMainHandItem())) {
         HammerClient.thirdPerson(var8, (PlayerModel<?>)(Object)this, var4 - (float)Math.floor(var4));
      }
   }
}
