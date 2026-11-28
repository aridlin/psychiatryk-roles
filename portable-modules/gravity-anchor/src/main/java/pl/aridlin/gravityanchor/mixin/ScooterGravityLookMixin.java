package pl.aridlin.gravityanchor.mixin;

import gravitychanger.RotationAnimation;
import gravitychanger.util.RotationUtil;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import pl.aridlin.gravityanchor.AnchorGravity;

@Mixin(value = RotationAnimation.class, remap = false)
public abstract class ScooterGravityLookMixin {
    @Inject(method = "getNewLookingDirection", at = @At("HEAD"), cancellable = true)
    private void gravityAnchor$steerThroughTransition(Direction next, Direction old, Entity entity,
                                                       boolean rotateView, CallbackInfoReturnable<Vec3> callback) {
        Entity vehicle = entity.getVehicle();
        if (!AnchorGravity.isScooter(entity) && (vehicle == null || !AnchorGravity.isScooter(vehicle))) return;
        Vec3 look = Vec3.directionFromRotation(entity.getXRot(), entity.getYRot());
        Vec3 world = RotationUtil.vecPlayerToWorld(look, old);
        callback.setReturnValue(new Vec3(world.toVector3f().rotate(RotationUtil.getRotationBetween(old, next))));
    }
}
