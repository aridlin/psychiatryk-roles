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

@Mixin(ItemRenderer.class)
abstract class HammerCrank {
    @Inject(method = "render", at = @At("RETURN"))
    private void spinningCrank(ItemStack item, ItemDisplayContext context, boolean left, PoseStack pose,
                               MultiBufferSource buffers, int light, int overlay, BakedModel base, CallbackInfo callback) {
        if (!item.is(HammerMod.HAMMER.get())) return;
        var mc = Minecraft.getInstance();
        var part = mc.getModelManager().getModel(HammerClient.CRANK);
        pose.pushPose();
        base.applyTransform(context, pose, left);
        pose.translate(-.5, -.5, -.5);
        if (HammerClient.modelActor != null) {
            float angle = HammerClient.crank(HammerClient.modelActor, mc.getTimer().getGameTimeDeltaPartialTick(false));
            if (context.firstPerson()) HammerClient.firstGrips(pose.last().pose(), angle, left, buffers, light);
            pose.translate(0, 12.5 / 16, .5);
            pose.mulPose(Axis.XP.rotationDegrees(angle));
            pose.translate(0, -12.5 / 16, -.5);
        }
        ((ItemRenderer)(Object)this).renderModelLists(part, item, light, overlay, pose, buffers.getBuffer(Sheets.cutoutBlockSheet()));
        pose.popPose();
    }
}
