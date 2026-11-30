package pl.aridlin.hammer.mixin;

import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pl.aridlin.hammer.Handbrake;

@Pseudo
@Mixin(targets = "pl.aridlin.kukirin.Scooter", remap = false)
abstract class ParkedScooter {
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void hammer$parkVehicle(CallbackInfo info) {
        if (Handbrake.parked((Entity)(Object)this)) info.cancel();
    }
}
