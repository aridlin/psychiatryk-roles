package pl.aridlin.gravityanchor.mixin;

import gravitychanger.api.GravityChangerAPI;
import gravitychanger.util.RotationUtil;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pl.aridlin.gravityanchor.AnchorGravity;
import pl.aridlin.gravityanchor.TunnelBridge;

@Mixin(Entity.class)
public abstract class BridgeWalkingMixin {
    @ModifyVariable(method = "move", at = @At("HEAD"), argsOnly = true)
    private Vec3 gravityAnchor$followDeck(Vec3 movement) {
        return TunnelBridge.followDeck((Entity) (Object) this, movement);
    }

    @Inject(method = "move", at = @At("RETURN"))
    private void gravityAnchor$endWalk(MoverType type, Vec3 movement, CallbackInfo callback) {
        TunnelBridge.endWalk((Entity) (Object) this);
    }

    @Inject(method = "positionRider(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/Entity$MoveFunction;)V",
        at = @At("HEAD"), cancellable = true)
    private void gravityAnchor$rotateScooterSeat(Entity passenger, Entity.MoveFunction move, CallbackInfo callback) {
        Entity scooter = (Entity) (Object) this;
        if (!AnchorGravity.isScooter(scooter)) return;
        Direction down = GravityChangerAPI.getGravityDirection(scooter);
        if (down == Direction.DOWN) return;
        Vec3 origin = scooter.position();
        Vec3 seat = scooter.getPassengerRidingPosition(passenger).subtract(origin)
            .subtract(passenger.getVehicleAttachmentPoint(scooter));
        Vec3 position = origin.add(RotationUtil.vecPlayerToWorld(seat, down));
        move.accept(passenger, position.x, position.y, position.z);
        callback.cancel();
    }
}
