package pl.aridlin.evidence.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import pl.aridlin.evidence.CaptureSessions;

@Mixin({FlowingFluid.class})
abstract class SphereFluid {
   @Inject(
      method = {"canSpreadTo"},
      at = {@At("HEAD")},
      cancellable = true
   )
   private void holdFluid(
      BlockGetter var1,
      BlockPos var2,
      BlockState var3,
      Direction var4,
      BlockPos var5,
      BlockState var6,
      FluidState var7,
      Fluid var8,
      CallbackInfoReturnable<Boolean> var9
   ) {
      if (var1 instanceof ServerLevel var10 && CaptureSessions.boundaryBetween(var10, Vec3.atCenterOf(var2), Vec3.atCenterOf(var5))) {
         var9.setReturnValue(false);
      }
   }
}
