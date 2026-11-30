package pl.aridlin.bass.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pl.aridlin.bass.BassArt;

@Mixin(ItemInHandRenderer.class)
abstract class HeldScissors {
    @Inject(method="renderItem", at=@At("HEAD"))
    private void bass$begin(LivingEntity entity, ItemStack item, ItemDisplayContext display, boolean left,
                            PoseStack pose, MultiBufferSource buffers, int light, CallbackInfo callback) {
        if (BassArt.scissors(item)) BassArt.heldBy(entity);
    }

    @Inject(method="renderItem", at=@At("RETURN"))
    private void bass$end(LivingEntity entity, ItemStack item, ItemDisplayContext display, boolean left,
                          PoseStack pose, MultiBufferSource buffers, int light, CallbackInfo callback) {
        if (BassArt.scissors(item)) BassArt.heldBy(null);
    }
}
