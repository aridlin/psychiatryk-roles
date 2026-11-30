package pl.aridlin.evidence.mixin;

import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import pl.aridlin.evidence.CaptureSessions;

@Mixin({HopperBlockEntity.class})
abstract class SphereHopper {
   @Inject(
      method = {"tryMoveItems"},
      at = {@At("HEAD")},
      cancellable = true
   )
   private static void holdAtBoundary(
      Level var0, BlockPos var1, BlockState var2, HopperBlockEntity var3, BooleanSupplier var4, CallbackInfoReturnable<Boolean> var5
   ) {
      if (var2.hasProperty(HopperBlock.FACING)) {
         Direction var6 = (Direction)var2.getValue(HopperBlock.FACING);
         Vec3 var7 = Vec3.atCenterOf(var1);
         if (CaptureSessions.boundaryBetween(var0, var7, Vec3.atCenterOf(var1.above()))
            || CaptureSessions.boundaryBetween(var0, var7, Vec3.atCenterOf(var1.relative(var6)))) {
            var5.setReturnValue(false);
         }
      }
   }
}
