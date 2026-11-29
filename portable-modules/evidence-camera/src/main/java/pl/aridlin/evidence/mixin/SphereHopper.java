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

@Mixin(HopperBlockEntity.class)
abstract class SphereHopper {
    @Inject(method = "tryMoveItems", at = @At("HEAD"), cancellable = true)
    private static void holdAtBoundary(Level level, BlockPos pos, BlockState state, HopperBlockEntity hopper,
        BooleanSupplier extract, CallbackInfoReturnable<Boolean> callback) {
        if (!state.hasProperty(HopperBlock.FACING)) return;
        Direction output = state.getValue(HopperBlock.FACING);
        Vec3 origin = Vec3.atCenterOf(pos);
        if (CaptureSessions.boundaryBetween(level, origin, Vec3.atCenterOf(pos.above()))
            || CaptureSessions.boundaryBetween(level, origin, Vec3.atCenterOf(pos.relative(output)))) callback.setReturnValue(false);
    }
}
