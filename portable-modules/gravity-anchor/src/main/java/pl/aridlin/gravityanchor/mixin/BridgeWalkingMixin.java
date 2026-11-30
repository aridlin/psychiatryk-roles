package pl.aridlin.gravityanchor.mixin;

import gravitychanger.api.GravityChangerAPI;
import gravitychanger.util.RotationUtil;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.Entity.MoveFunction;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pl.aridlin.gravityanchor.AnchorGravity;
import pl.aridlin.gravityanchor.TunnelBridge;

@Mixin({Entity.class})
public abstract class BridgeWalkingMixin {
   @ModifyVariable(
      method = {"move"},
      at = @At(
         value = "INVOKE_ASSIGN",
         target = "Lnet/minecraft/world/entity/Entity;maybeBackOffFromEdge(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/entity/MoverType;)Lnet/minecraft/world/phys/Vec3;"
      ),
      argsOnly = true
   )
   private Vec3 gravityAnchor$followDeck(Vec3 var1) {
      Entity var2 = (Entity)(Object)this;
      Direction var3 = GravityChangerAPI.getGravityDirection(var2);
      Vec3 var4 = RotationUtil.vecWorldToPlayer(var1, var3);
      Vec3 var5 = TunnelBridge.followDeck(var2, var4);
      return var5 == var4 ? var1 : RotationUtil.vecPlayerToWorld(var5, var3);
   }

   @Inject(
      method = {"move"},
      at = {@At("RETURN")}
   )
   private void gravityAnchor$endWalk(MoverType var1, Vec3 var2, CallbackInfo var3) {
      TunnelBridge.endWalk((Entity)(Object)this);
   }

   @Inject(
      method = {"positionRider(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/Entity$MoveFunction;)V"},
      at = {@At("HEAD")},
      cancellable = true
   )
   private void gravityAnchor$rotateScooterSeat(Entity var1, MoveFunction var2, CallbackInfo var3) {
      Entity var4 = (Entity)(Object)this;
      if (AnchorGravity.isScooter(var4)) {
         Direction var5 = GravityChangerAPI.getGravityDirection(var4);
         if (var5 != Direction.DOWN) {
            Vec3 var6 = var4.position();
            Vec3 var7 = var4.getPassengerRidingPosition(var1).subtract(var6).subtract(var1.getVehicleAttachmentPoint(var4));
            Vec3 var8 = var6.add(RotationUtil.vecPlayerToWorld(var7, var5));
            var2.accept(var1, var8.x, var8.y, var8.z);
            var3.cancel();
         }
      }
   }
}
