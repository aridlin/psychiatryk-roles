package pl.aridlin.hammer.mixin;

import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pl.aridlin.hammer.StickerHandling;

@Mixin(MouseHandler.class)
abstract class StickerPointer {
    @Shadow private double accumulatedDX;
    @Shadow private double accumulatedDY;

    @Inject(method="turnPlayer",at=@At("HEAD"),cancellable=true)
    private void stamp$steerHand(double dt,CallbackInfo info) {
        if (!StickerHandling.move(accumulatedDX,accumulatedDY)) return;
        accumulatedDX=0;
        accumulatedDY=0;
        info.cancel();
    }
}
