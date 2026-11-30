package pl.aridlin.evidence.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pl.aridlin.evidence.CaptureSessions;

@Mixin({ServerLevel.class})
abstract class WorldStasis {
   @Inject(
      method = {"tickBlock"},
      at = {@At("HEAD")},
      cancellable = true
   )
   private void deferBlock(BlockPos var1, Block var2, CallbackInfo var3) {
      ServerLevel var4 = (ServerLevel)(Object)this;
      if (CaptureSessions.pausedBlock(var4, var1)) {
         if (!CaptureSessions.isStage(var4)) {
            var4.scheduleTick(var1, var2, 4);
         }

         var3.cancel();
      }
   }

   @Inject(
      method = {"tickFluid"},
      at = {@At("HEAD")},
      cancellable = true
   )
   private void deferFluid(BlockPos var1, Fluid var2, CallbackInfo var3) {
      ServerLevel var4 = (ServerLevel)(Object)this;
      if (CaptureSessions.pausedBlock(var4, var1)) {
         if (!CaptureSessions.isStage(var4)) {
            var4.scheduleTick(var1, var2, 4);
         }

         var3.cancel();
      }
   }

   @Redirect(
      method = {"tickChunk"},
      at = @At(
         value = "INVOKE",
         target = "Lnet/minecraft/world/level/block/state/BlockState;randomTick(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;Lnet/minecraft/util/RandomSource;)V"
      )
   )
   private void pauseRandomBlock(BlockState var1, ServerLevel var2, BlockPos var3, RandomSource var4) {
      if (!CaptureSessions.pausedBlock(var2, var3)) {
         var1.randomTick(var2, var3, var4);
      }
   }

   @Redirect(
      method = {"tickChunk"},
      at = @At(
         value = "INVOKE",
         target = "Lnet/minecraft/world/level/material/FluidState;randomTick(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/util/RandomSource;)V"
      )
   )
   private void pauseRandomFluid(FluidState var1, Level var2, BlockPos var3, RandomSource var4) {
      if (!(var2 instanceof ServerLevel var5 && CaptureSessions.pausedBlock(var5, var3))) {
         var1.randomTick(var2, var3, var4);
      }
   }
}
