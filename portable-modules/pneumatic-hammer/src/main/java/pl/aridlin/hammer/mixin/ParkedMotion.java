package pl.aridlin.hammer.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import pl.aridlin.hammer.Handbrake;

@Mixin(Entity.class)
abstract class ParkedMotion {
    @Inject(method = "move", at = @At("HEAD"), cancellable = true)
    private void hammer$holdPosition(MoverType type, Vec3 movement, CallbackInfo info) {
        if (Handbrake.parked((Entity)(Object)this)) info.cancel();
    }

    @Inject(method = "isNoGravity", at = @At("HEAD"), cancellable = true)
    private void hammer$holdGravity(CallbackInfoReturnable<Boolean> result) {
        if (Handbrake.parked((Entity)(Object)this)) result.setReturnValue(true);
    }

    @Inject(method = "setDeltaMovement(Lnet/minecraft/world/phys/Vec3;)V", at = @At("HEAD"), cancellable = true)
    private void hammer$holdVelocity(Vec3 motion, CallbackInfo info) {
        if (motion.lengthSqr() > 0 && Handbrake.parked((Entity)(Object)this)) info.cancel();
    }
}
