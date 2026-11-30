package pl.aridlin.evidence.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pl.aridlin.evidence.CaptureSessions;

@Mixin({Entity.class})
abstract class SphereEntityMovement {
   @Unique
   private boolean evidence$placingAtBoundary;

   @ModifyVariable(
      method = {"move"},
      at = @At("HEAD"),
      argsOnly = true
   )
   private Vec3 evidence$clampMove(Vec3 var1) {
      Entity var2 = (Entity)(Object)this;
      Vec3 bounded = pl.aridlin.evidence.ForkFields.constrainMove(var2,var2.position(),var2.position().add(var1));
      var1 = bounded.subtract(var2.position());
      return var2.level().isClientSide()
         ? CaptureSessions.clientMovement.apply(var2, var1)
         : CaptureSessions.limitMovement(var2, var2.position(), var2.position().add(var1)).subtract(var2.position());
   }

   @Inject(
      method = {"setPosRaw"},
      at = {@At("HEAD")},
      cancellable = true
   )
   private void enforceShell(double var1, double var3, double var5, CallbackInfo var7) {
      Entity var8 = (Entity)(Object)this;
      if (!this.evidence$placingAtBoundary && !var8.level().isClientSide()) {
         Vec3 var9 = new Vec3(var1, var3, var5);
         Vec3 var10 = pl.aridlin.evidence.ForkFields.constrain(var8,var8.position(),var9);
         var10 = CaptureSessions.limitMovement(var8, var8.position(), var10);
         if (var10 != var9) {
            this.evidence$placingAtBoundary = true;

            try {
               var8.setPosRaw(var10.x, var10.y, var10.z);
               var8.setDeltaMovement(Vec3.ZERO);
            } finally {
               this.evidence$placingAtBoundary = false;
            }

            var7.cancel();
         }
      }
   }
}
