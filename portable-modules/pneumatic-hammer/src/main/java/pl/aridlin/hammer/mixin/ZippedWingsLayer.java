package pl.aridlin.hammer.mixin;

import net.minecraft.client.renderer.entity.layers.ElytraLayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import pl.aridlin.hammer.ZipperHarness;

@Mixin(ElytraLayer.class)
abstract class ZippedWingsLayer {
    @Redirect(method="render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/LivingEntity;FFFFFF)V",
        at=@At(value="INVOKE", target="Lnet/minecraft/world/entity/LivingEntity;getItemBySlot(Lnet/minecraft/world/entity/EquipmentSlot;)Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack psychiatryk$wings(LivingEntity entity, EquipmentSlot slot) {
        ItemStack armor = entity.getItemBySlot(slot);
        return ZipperHarness.attached(armor) ? ZipperHarness.wings(armor, entity.registryAccess()) : armor;
    }
}
