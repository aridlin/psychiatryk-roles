package pl.aridlin.evidence.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pl.aridlin.evidence.CaptureSessions;

@Mixin(
   targets = {"net.minecraft.world.level.chunk.LevelChunk$BoundTickingBlockEntity"}
)
abstract class BlockEntityStasis {
   @Shadow
   @Final
   private BlockEntity blockEntity;

   @Inject(
      method = {"tick"},
      at = {@At("HEAD")},
      cancellable = true
   )
   private void pauseMachine(CallbackInfo var1) {
      if (this.blockEntity.getLevel() instanceof ServerLevel var2 && CaptureSessions.pausedMachine(var2, this.blockEntity.getBlockPos())) {
         var1.cancel();
      }
   }
}
