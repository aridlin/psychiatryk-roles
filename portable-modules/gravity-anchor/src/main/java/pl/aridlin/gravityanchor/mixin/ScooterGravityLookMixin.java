package pl.aridlin.gravityanchor.mixin;

import gravitychanger.RotationAnimation;
import gravitychanger.util.RotationUtil;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import pl.aridlin.gravityanchor.AnchorGravity;

@Mixin(
   value = {RotationAnimation.class},
   remap = false
)
public abstract class ScooterGravityLookMixin {
   @Inject(
      method = {"getNewLookingDirection"},
      at = {@At("HEAD")},
      cancellable = true
   )
   private void gravityAnchor$steerThroughTransition(Direction var1, Direction var2, Entity var3, boolean var4, CallbackInfoReturnable<Vec3> var5) {
      Entity var6 = var3.getVehicle();
      if (AnchorGravity.isScooter(var3) || var6 != null && AnchorGravity.isScooter(var6)) {
         Vec3 var7 = Vec3.directionFromRotation(var3.getXRot(), var3.getYRot());
         Vec3 var8 = RotationUtil.vecPlayerToWorld(var7, var2);
         var5.setReturnValue(new Vec3(var8.toVector3f().rotate(RotationUtil.getRotationBetween(var2, var1))));
      }
   }
}
