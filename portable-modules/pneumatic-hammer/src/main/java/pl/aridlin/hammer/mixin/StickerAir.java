package pl.aridlin.hammer.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import pl.aridlin.hammer.StickerEffects;

@Mixin(Entity.class)
abstract class StickerAir {
    @Inject(method="getMaxAirSupply", at=@At("RETURN"), cancellable=true)
    private void stickers$extraAir(CallbackInfoReturnable<Integer> result) {
        if ((Object)this instanceof Player player && player.getInventory()!=null && StickerEffects.moreAir(player)) {
            result.setReturnValue(result.getReturnValue() + 20);
        }
    }
}
