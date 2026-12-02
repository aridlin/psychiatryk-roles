package pl.aridlin.hammer.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import pl.aridlin.hammer.StickerClient;
import pl.aridlin.hammer.ThinkPadClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

@Mixin(ItemRenderer.class)
abstract class ItemStickers {
    @Inject(method="render",at=@At(value="INVOKE",target="Lcom/mojang/blaze3d/vertex/PoseStack;popPose()V"))
    private void stamp$draw(ItemStack item,ItemDisplayContext display,boolean left,PoseStack pose,
                            MultiBufferSource buffers,int light,int overlay,BakedModel model,CallbackInfo info) {
        ThinkPadClient.screen(item,pose,buffers);
        StickerClient.onItem(item,pose,buffers,light,StickerClient.remover(item,model));
    }

    @Inject(method="getModel",at=@At("RETURN"),cancellable=true)
    private void stamp$remover(ItemStack stack,Level level,LivingEntity entity,int seed,CallbackInfoReturnable<BakedModel> info) {
        BakedModel model=info.getReturnValue();
        BakedModel state=StickerClient.remover(stack,model);
        if (state!=model) info.setReturnValue(state);
    }
}
