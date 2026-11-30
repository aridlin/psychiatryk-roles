package pl.aridlin.evidence.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import pl.aridlin.evidence.CaptureSessions;

@Mixin({Level.class})
abstract class CheckpointBlocks {
   @Inject(
      method = {"setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z"},
      at = {@At("RETURN")}
   )
   private void evidenceBlockChange(BlockPos var1, BlockState var2, int var3, int var4, CallbackInfoReturnable<Boolean> var5) {
      if ((Boolean)var5.getReturnValue() && (Object)this instanceof ServerLevel var6) {
         CaptureSessions.checkBlockChange(var6, var1, var2);
      }
   }
}
