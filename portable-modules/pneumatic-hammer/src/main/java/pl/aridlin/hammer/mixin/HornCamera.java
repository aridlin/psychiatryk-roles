package pl.aridlin.hammer.mixin;

import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pl.aridlin.hammer.HornKneel;

@Mixin(Camera.class)
abstract class HornCamera {
    @Shadow public abstract Vec3 getPosition();
    @Shadow protected abstract void setPosition(Vec3 position);

    @Inject(method = "setup", at = @At("TAIL"))
    private void lowerForFloorHorn(BlockGetter level, Entity camera, boolean detached, boolean mirrored, float partial,
                                   CallbackInfo info) {
        if (!detached && camera instanceof Player player) {
            float amount = HornKneel.amount(player, partial);
            if (amount > 0) setPosition(getPosition().add(0, -.30F * amount, 0));
        }
    }
}
