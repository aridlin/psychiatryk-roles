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

@Mixin(Level.class)
abstract class CheckpointBlocks {
    @Inject(method = "setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z",
        at = @At("RETURN"))
    private void evidenceBlockChange(BlockPos pos, BlockState state, int flags, int recursion,
        CallbackInfoReturnable<Boolean> callback) {
        if (callback.getReturnValue() && (Object)this instanceof ServerLevel level) {
            CaptureSessions.checkBlockChange(level, pos, state);
        }
    }
}
