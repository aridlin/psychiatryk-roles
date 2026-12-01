package pl.aridlin.hammer.mixin;

import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import pl.aridlin.hammer.ChairArt;
import pl.aridlin.hammer.HammerClient;
import pl.aridlin.hammer.HandbrakeArt;
import pl.aridlin.hammer.HammerMod;
import pl.aridlin.hammer.HornArt;
import pl.aridlin.hammer.HornKneel;
import pl.aridlin.hammer.RivetArt;

@Mixin({PlayerModel.class})
abstract class HammerPlayerArms {
   @Unique private boolean hammer$loadingHorn;
   @Unique private final HornKneel hammer$kneel = new HornKneel();

   @Inject(method = "bodyParts", at = @At("RETURN"), cancellable = true)
   private void renderKneelingLegs(CallbackInfoReturnable<Iterable<ModelPart>> info) {
      info.setReturnValue(hammer$kneel.parts((PlayerModel<?>)(Object)this, info.getReturnValue()));
   }

   @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("HEAD"))
   private void resetHornReach(LivingEntity entity, float limbSwing, float swingAmount, float age, float yaw,
                               float pitch, CallbackInfo info) {
      hammer$kneel.restore();
      if (!hammer$loadingHorn) return;
      PlayerModel<?> model = (PlayerModel<?>)(Object)this;
      model.rightArm.yScale = model.rightSleeve.yScale = 1;
      model.leftArm.yScale = model.leftSleeve.yScale = 1;
      hammer$loadingHorn = false;
   }

   @Inject(
      method = {"setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V"},
      at = {@At("TAIL")}
   )
   private void hammerShoulder(LivingEntity var1, float var2, float var3, float var4, float var5, float var6, CallbackInfo var7) {
      if (!HammerClient.drawingGrip && var1 instanceof Player player) {
         PlayerModel<?> model = (PlayerModel<?>)(Object)this;
         float partial = var4 - (float)Math.floor(var4);
         float kneel = HornKneel.amount(player, partial);
         if (kneel > 0) hammer$kneel.apply(model, player, kneel);
         hammer$loadingHorn = HornArt.thirdPerson(player, model, partial);
         if (hammer$loadingHorn) return;
         if (ChairArt.thirdPerson(player, model)) return;
         if (HandbrakeArt.hand(player) != null && !player.isPassenger()) {
            HandbrakeArt.thirdPerson(player, model, HandbrakeArt.hand(player));
         } else if (HammerMod.isHammer(player.getMainHandItem())) {
            HammerClient.thirdPerson(player, model, var4 - (float)Math.floor(var4));
         } else if (player.getMainHandItem().is(HammerMod.RIVETER.get())) {
            RivetArt.thirdGrips(player,model);
         }
      }
   }
}
