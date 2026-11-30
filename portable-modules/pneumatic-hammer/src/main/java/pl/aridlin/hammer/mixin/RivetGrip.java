package pl.aridlin.hammer.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pl.aridlin.hammer.HammerMod;
import pl.aridlin.hammer.RivetArt;

@Mixin(ItemRenderer.class)
abstract class RivetGrip {
    @Inject(method="render",at=@At(value="INVOKE", target="Lcom/mojang/blaze3d/vertex/PoseStack;translate(FFF)V",ordinal=0))
    private void hammer$spinReload(ItemStack stack, ItemDisplayContext context, boolean leftHand, PoseStack poses,
                                   MultiBufferSource buffers, int light, int overlay, BakedModel model, CallbackInfo callback) {
        if (stack.is(HammerMod.RIVETER.get())) {
            RivetArt.animate(context,poses);
            if (context.firstPerson()) RivetArt.firstGrips(poses,leftHand,buffers,light);
            RivetArt.muzzleFastener(stack,context,poses,buffers);
        }
    }
}
