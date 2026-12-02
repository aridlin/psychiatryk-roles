package pl.aridlin.hammer.mixin;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pl.aridlin.hammer.StickerEffects;

@Mixin(FishingHook.class)
abstract class StickerFishing {
    @Inject(method="<init>(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/level/Level;II)V", at=@At("RETURN"))
    private void stickers$cast(Player player, Level level, int luck, int lure, CallbackInfo info) {
        if (player.getMainHandItem().is(net.minecraft.world.item.Items.FISHING_ROD)
            && level.isRainingAt(player.blockPosition()) && StickerEffects.DRY_WRAP.present(player.getOffhandItem())) {
            FishingHook hook = (FishingHook)(Object)this;
            var speed = hook.getDeltaMovement();
            hook.setDeltaMovement(speed.multiply(1.10, 1, 1.10));
        }
    }
}
