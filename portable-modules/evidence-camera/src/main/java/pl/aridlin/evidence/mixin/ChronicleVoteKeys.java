package pl.aridlin.evidence.mixin;

import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.platform.InputConstants;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pl.aridlin.evidence.CameraClient;

@Mixin(KeyboardHandler.class)
abstract class ChronicleVoteKeys {
    @Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
    private void evidenceVote(long window, int key, int scanCode, int action, int modifiers, CallbackInfo callback) {
        if (window == Minecraft.getInstance().getWindow().getWindow() && action == InputConstants.PRESS
            && CameraClient.voteKey(key)) callback.cancel();
    }
}
