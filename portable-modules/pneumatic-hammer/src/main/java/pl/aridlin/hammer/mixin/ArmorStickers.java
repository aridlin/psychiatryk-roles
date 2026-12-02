package pl.aridlin.hammer.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pl.aridlin.hammer.StickerClient;

@Mixin(HumanoidArmorLayer.class)
abstract class ArmorStickers {
    @Inject(method="renderArmorPiece(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/EquipmentSlot;ILnet/minecraft/client/model/HumanoidModel;FFFFFF)V",
        at=@At("TAIL"))
    private void stamp$armor(PoseStack pose,MultiBufferSource buffers,LivingEntity entity,EquipmentSlot slot,int light,
                             HumanoidModel<?> model,float a,float b,float c,float d,float e,float f,CallbackInfo info) {
        StickerClient.onArmor(entity,slot,model,pose,buffers,light);
    }
}
