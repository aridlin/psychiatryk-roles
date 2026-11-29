package pl.aridlin.hammer.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pl.aridlin.hammer.HammerClient;
import pl.aridlin.hammer.HammerMod;

@Mixin(ItemInHandRenderer.class)
abstract class HammerHands {
    @Inject(method = "renderHandsWithItems", at = @At("HEAD"), cancellable = true)
    private void inkHands(float partial, PoseStack pose, MultiBufferSource.BufferSource buffers,
                         net.minecraft.client.player.LocalPlayer player, int light, CallbackInfo callback) {
        if (HammerClient.hideHands()) callback.cancel();
    }

    @Inject(method = "renderArmWithItem", at = @At(value = "INVOKE",
        target = "Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V", shift = At.Shift.AFTER))
    private void hammerArms(AbstractClientPlayer player, float partial, float pitch, InteractionHand hand, float swing,
                            ItemStack item, float equip, PoseStack pose, MultiBufferSource buffers, int light, CallbackInfo callback) {
        if (hand == InteractionHand.MAIN_HAND && item.is(HammerMod.HAMMER.get())) {
            HammerClient.firstPerson(player, partial, pose);
        }
    }

    @Inject(method = "renderItem", at = @At("HEAD"))
    private void hammerActor(LivingEntity entity, ItemStack item, ItemDisplayContext context, boolean left,
                             PoseStack pose, MultiBufferSource buffers, int light, CallbackInfo callback) {
        if (item.is(HammerMod.HAMMER.get()) && entity instanceof Player player) HammerClient.modelActor = player;
    }

    @Inject(method = "renderItem", at = @At("RETURN"))
    private void clearHammerActor(LivingEntity entity, ItemStack item, ItemDisplayContext context, boolean left,
                                  PoseStack pose, MultiBufferSource buffers, int light, CallbackInfo callback) {
        if (item.is(HammerMod.HAMMER.get())) HammerClient.modelActor = null;
    }
}
