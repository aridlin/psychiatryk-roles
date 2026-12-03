package pl.aridlin.hammer.mixin;

import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.platform.InputConstants;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pl.aridlin.hammer.StickerHandling;

@Mixin(KeyboardHandler.class)
abstract class StickerEscape {
    @Unique private boolean stickers$escHeld;

    @Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
    private void stickers$escape(long window, int key, int scanCode, int action, int modifiers, CallbackInfo callback) {
        if (window != Minecraft.getInstance().getWindow().getWindow() || key != InputConstants.KEY_ESCAPE) return;
        if (stickers$escHeld) {
            if (action == InputConstants.RELEASE) stickers$escHeld = false;
            callback.cancel();
        } else if (action == InputConstants.PRESS && Minecraft.getInstance().screen == null && StickerHandling.escape()) {
            stickers$escHeld = true;
            callback.cancel();
        }
    }
}
