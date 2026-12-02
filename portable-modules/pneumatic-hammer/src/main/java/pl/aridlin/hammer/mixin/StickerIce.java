package pl.aridlin.hammer.mixin;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.level.block.Blocks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pl.aridlin.hammer.StickerEffects;

@Mixin(LocalPlayer.class)
abstract class StickerIce {
    @Inject(method="aiStep", at=@At("TAIL"))
    private void stickers$brake(CallbackInfo info) {
        var player = (LocalPlayer)(Object)this;
        if (player.onGround() && player.isCrouching() && Math.abs(player.input.leftImpulse) < .001F
            && Math.abs(player.input.forwardImpulse) < .001F
            && player.level().getBlockState(player.getBlockPosBelowThatAffectsMyMovement()).is(Blocks.ICE)
            && StickerEffects.ICE_TREAD.worn(player, EquipmentSlot.FEET)) {
            player.setDeltaMovement(player.getDeltaMovement().multiply(.90, 1, .90));
        }
    }
}
