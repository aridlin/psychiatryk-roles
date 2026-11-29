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

@Mixin(FlowingFluid.class)
abstract class SphereFluid {
    @Inject(method = "canSpreadTo", at = @At("HEAD"), cancellable = true)
    private void holdFluid(BlockGetter area, BlockPos origin, BlockState from, Direction direction, BlockPos target,
                           BlockState to, FluidState state, Fluid fluid, CallbackInfoReturnable<Boolean> callback) {
        if (area instanceof ServerLevel level
            && CaptureSessions.boundaryBetween(level, Vec3.atCenterOf(origin), Vec3.atCenterOf(target))) callback.setReturnValue(false);
    }
}
