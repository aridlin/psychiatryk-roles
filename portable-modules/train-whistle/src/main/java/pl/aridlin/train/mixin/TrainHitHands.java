package pl.aridlin.train.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource.BufferSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pl.aridlin.train.TrainClient;

@Mixin({ItemInHandRenderer.class})
abstract class TrainHitHands {
   @Inject(
      method = {"renderHandsWithItems"},
      at = {@At("HEAD")},
      cancellable = true
   )
   private void hideDuringImpact(float var1, PoseStack var2, BufferSource var3, LocalPlayer var4, int var5, CallbackInfo var6) {
      if (TrainClient.impactFrame()) {
         var6.cancel();
      }
   }
}
