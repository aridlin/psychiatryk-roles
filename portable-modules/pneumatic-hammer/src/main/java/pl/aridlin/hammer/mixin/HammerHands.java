package pl.aridlin.hammer.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.MultiBufferSource.BufferSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.At.Shift;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pl.aridlin.hammer.ChairArt;
import pl.aridlin.hammer.HammerClient;
import pl.aridlin.hammer.HandbrakeArt;
import pl.aridlin.hammer.HammerMod;
import pl.aridlin.hammer.HornArt;
import pl.aridlin.hammer.RivetArt;

@Mixin({ItemInHandRenderer.class})
abstract class HammerHands {
   @Inject(
      method = {"renderHandsWithItems"},
      at = {@At("HEAD")},
      cancellable = true
   )
   private void inkHands(float var1, PoseStack var2, BufferSource var3, LocalPlayer var4, int var5, CallbackInfo var6) {
      if (HammerClient.hideHands()) {
         var6.cancel();
      } else if (HornArt.firstPerson(var4, var1, var2, var3, var5) || ChairArt.firstPerson(var4, var2, var3, var5) || HandbrakeArt.firstPerson(var4, var2, var3, var5)) {
         var3.endBatch();
         var6.cancel();
      }
   }

   @Inject(
      method = {"renderArmWithItem"},
      at = {@At(
         value = "INVOKE",
         target = "Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V",
         shift = Shift.AFTER
      )}
   )
   private void hammerArms(
      AbstractClientPlayer var1,
      float var2,
      float var3,
      InteractionHand var4,
      float var5,
      ItemStack var6,
      float var7,
      PoseStack var8,
      MultiBufferSource var9,
      int var10,
      CallbackInfo var11
   ) {
      if (var4 == InteractionHand.MAIN_HAND && HammerMod.isHammer(var6)) {
         HammerClient.firstPerson(var1, var2, var8);
      } else if (var4 == InteractionHand.MAIN_HAND && var6.is(HammerMod.RIVETER.get())) {
         RivetArt.captureCamera(var8);
      }
   }

   @Inject(
      method = {"renderItem"},
      at = {@At("HEAD")}, cancellable = true
   )
   private void hammerActor(
      LivingEntity var1, ItemStack var2, ItemDisplayContext var3, boolean var4, PoseStack var5, MultiBufferSource var6, int var7, CallbackInfo var8
   ) {
      if (var1 instanceof Player player && HornArt.suppressThirdItem(player, var2, var3)) {
         var8.cancel();
         return;
      }
      if (var1 != null && var2.is(HammerMod.HANDBRAKE.get())
         && (var3 == ItemDisplayContext.THIRD_PERSON_LEFT_HAND || var3 == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND)) {
         HandbrakeArt.thirdItem(var1, var2, var3, var4, var5, var6, var7);
         var8.cancel();
         return;
      }
      if (var2.is(HammerMod.RIVETER.get())) RivetArt.actor = var1;
      if (HammerMod.isHammer(var2) && var1 instanceof Player var9) {
         HammerClient.modelActor = var9;
      }
   }

   @Inject(
      method = {"renderItem"},
      at = {@At("RETURN")}
   )
   private void clearHammerActor(
      LivingEntity var1, ItemStack var2, ItemDisplayContext var3, boolean var4, PoseStack var5, MultiBufferSource var6, int var7, CallbackInfo var8
   ) {
      if (var2.is(HammerMod.RIVETER.get())) RivetArt.actor = null;
      if (HammerMod.isHammer(var2)) {
         HammerClient.modelActor = null;
      }
   }
}
