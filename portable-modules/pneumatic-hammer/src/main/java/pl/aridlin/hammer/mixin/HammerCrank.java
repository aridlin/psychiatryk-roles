package pl.aridlin.hammer.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pl.aridlin.hammer.HammerClient;
import pl.aridlin.hammer.HammerMod;

@Mixin({ItemRenderer.class})
abstract class HammerCrank {
   @Inject(
      method = {"render"},
      at = {@At("RETURN")}
   )
   private void spinningCrank(
      ItemStack var1, ItemDisplayContext var2, boolean var3, PoseStack var4, MultiBufferSource var5, int var6, int var7, BakedModel var8, CallbackInfo var9
   ) {
      if (HammerMod.isHammer(var1)) {
         Minecraft var10 = Minecraft.getInstance();
         BakedModel var11 = var10.getModelManager().getModel(HammerClient.CRANK);
         var4.pushPose();
         var8.applyTransform(var2, var4, var3);
         var4.translate(-0.5, -0.5, -0.5);
         if (HammerClient.modelActor != null) {
            float var12 = HammerClient.crank(HammerClient.modelActor, var10.getTimer().getGameTimeDeltaPartialTick(false));
            if (var2.firstPerson()) {
               HammerClient.firstGrips(var4.last().pose(), var12, var3, var5, var6);
            }

            var4.translate(0.0, 0.78125, 0.5);
            var4.mulPose(Axis.XP.rotationDegrees(var12));
            var4.translate(0.0, -0.78125, -0.5);
         }

         ((ItemRenderer)(Object)this).renderModelLists(var11, var1, var6, var7, var4, var5.getBuffer(Sheets.cutoutBlockSheet()));
         var4.popPose();
      }
   }
}
