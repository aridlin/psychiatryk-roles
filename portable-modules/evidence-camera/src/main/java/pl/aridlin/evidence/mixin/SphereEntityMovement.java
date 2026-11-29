package pl.aridlin.evidence.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pl.aridlin.evidence.CaptureSessions;

@Mixin(Entity.class)
abstract class SphereEntityMovement {
    @Unique private boolean evidence$placingAtBoundary;

    @Inject(method = "setPosRaw", at = @At("HEAD"), cancellable = true)
    private void enforceShell(double x, double y, double z, CallbackInfo callback) {
        var actor = (Entity)(Object)this;
        if (evidence$placingAtBoundary || actor.level().isClientSide()) return;
        Vec3 target = new Vec3(x, y, z);
        Vec3 limited = CaptureSessions.limitMovement(actor, actor.position(), target);
        if (limited == target) return;
        evidence$placingAtBoundary = true;
        try {
            actor.setPosRaw(limited.x, limited.y, limited.z);
            actor.setDeltaMovement(Vec3.ZERO);
        } finally {
            evidence$placingAtBoundary = false;
        }
        callback.cancel();
    }
}
