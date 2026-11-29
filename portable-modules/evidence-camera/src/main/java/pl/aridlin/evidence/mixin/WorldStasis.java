package pl.aridlin.evidence.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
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

@Mixin(ServerLevel.class)
abstract class WorldStasis {
    @Inject(method = "tickBlock", at = @At("HEAD"), cancellable = true)
    private void deferBlock(BlockPos pos, Block block, CallbackInfo ci) {
        var level = (ServerLevel)(Object)this;
        if (!CaptureSessions.pausedBlock(level, pos)) return;
        if (!CaptureSessions.isStage(level)) level.scheduleTick(pos, block, 4);
        ci.cancel();
    }

    @Inject(method = "tickFluid", at = @At("HEAD"), cancellable = true)
    private void deferFluid(BlockPos pos, Fluid fluid, CallbackInfo ci) {
        var level = (ServerLevel)(Object)this;
        if (!CaptureSessions.pausedBlock(level, pos)) return;
        if (!CaptureSessions.isStage(level)) level.scheduleTick(pos, fluid, 4);
        ci.cancel();
    }

    @Redirect(method = "tickChunk", at = @At(value = "INVOKE", target =
        "Lnet/minecraft/world/level/block/state/BlockState;randomTick(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;Lnet/minecraft/util/RandomSource;)V"))
    private void pauseRandomBlock(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!CaptureSessions.pausedBlock(level, pos)) state.randomTick(level, pos, random);
    }

    @Redirect(method = "tickChunk", at = @At(value = "INVOKE", target =
        "Lnet/minecraft/world/level/material/FluidState;randomTick(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/util/RandomSource;)V"))
    private void pauseRandomFluid(FluidState state, net.minecraft.world.level.Level level, BlockPos pos, RandomSource random) {
        if (!(level instanceof ServerLevel serverLevel) || !CaptureSessions.pausedBlock(serverLevel, pos)) {
            state.randomTick(level, pos, random);
        }
    }
}
