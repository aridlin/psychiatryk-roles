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
import pl.aridlin.hammer.WinchHitStop;

@Mixin(Entity.class)
abstract class ParkedMotion {
    @Inject(method = "move", at = @At("HEAD"), cancellable = true)
    private void hammer$holdPosition(MoverType type, Vec3 movement, CallbackInfo info) {
        Entity actor = (Entity)(Object)this;
        if (Handbrake.parked(actor) || WinchHitStop.frozen(actor)) info.cancel();
    }

    @Inject(method = "getGravity", at = @At("HEAD"), cancellable = true)
    private void hammer$holdGravity(CallbackInfoReturnable<Double> result) {
        Entity actor = (Entity)(Object)this;
        if (Handbrake.parked(actor) || WinchHitStop.frozen(actor)) result.setReturnValue(0.0);
    }

    @Inject(method = "setDeltaMovement(Lnet/minecraft/world/phys/Vec3;)V", at = @At("HEAD"), cancellable = true)
    private void hammer$holdVelocity(Vec3 motion, CallbackInfo info) {
        Entity actor = (Entity)(Object)this;
        if (motion.lengthSqr() > 0 && (Handbrake.parked(actor) || WinchHitStop.frozen(actor))) info.cancel();
    }

    @Inject(method = "turn", at = @At("HEAD"), cancellable = true)
    private void hammer$holdLook(double dx, double dy, CallbackInfo info) {
        if (WinchHitStop.frozen((Entity)(Object)this)) info.cancel();
    }
}
