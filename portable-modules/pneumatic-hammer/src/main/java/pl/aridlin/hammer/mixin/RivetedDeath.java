package pl.aridlin.hammer.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pl.aridlin.hammer.Riveter;

@Mixin(LivingEntity.class)
abstract class RivetedDeath {
    @Inject(method="tickDeath", at=@At("HEAD"), cancellable=true)
    private void hammer$keepPinned(CallbackInfo callback) {
        if (Riveter.holdCorpse((LivingEntity)(Object)this)) callback.cancel();
    }
}
