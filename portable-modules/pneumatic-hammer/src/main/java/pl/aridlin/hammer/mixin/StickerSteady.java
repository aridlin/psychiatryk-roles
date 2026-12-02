package pl.aridlin.hammer.mixin;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import pl.aridlin.hammer.BatchStickerEffects;

@Mixin(LivingEntity.class)
abstract class StickerSteady {
    @ModifyArg(method="knockback", at=@At(value="INVOKE",
        target="Lnet/minecraft/world/entity/LivingEntity;setDeltaMovement(DDD)V"), index=0, require=0)
    private double stickers$steadyX(double x) {
        if ((Object)this instanceof ServerPlayer player && BatchStickerEffects.steady(player)) {
            double previous = player.getDeltaMovement().x * .5;
            return previous + (x - previous) * .8;
        }
        return x;
    }

    @ModifyArg(method="knockback", at=@At(value="INVOKE",
        target="Lnet/minecraft/world/entity/LivingEntity;setDeltaMovement(DDD)V"), index=2, require=0)
    private double stickers$steadyZ(double z) {
        if ((Object)this instanceof ServerPlayer player && BatchStickerEffects.steady(player)) {
            double previous = player.getDeltaMovement().z * .5;
            return previous + (z - previous) * .8;
        }
        return z;
    }
}
