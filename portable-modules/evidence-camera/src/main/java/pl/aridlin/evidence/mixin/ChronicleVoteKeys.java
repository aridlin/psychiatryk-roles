package pl.aridlin.evidence.mixin;

import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pl.aridlin.evidence.CameraClient;

@Mixin({KeyboardHandler.class})
abstract class ChronicleVoteKeys {
   @Inject(
      method = {"keyPress"},
      at = {@At("HEAD")},
      cancellable = true
   )
   private void evidenceVote(long var1, int var3, int var4, int var5, int var6, CallbackInfo var7) {
      if (var1 == Minecraft.getInstance().getWindow().getWindow() && var5 == 1 && CameraClient.voteKey(var3)) {
         var7.cancel();
      }
   }
}
