package pl.aridlin.hammer.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import pl.aridlin.hammer.FunctionalStickers;

@Mixin(Entity.class)
abstract class FunctionalStickerMovement {
    @Redirect(method = "move", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/Entity;getOnPosLegacy()Lnet/minecraft/core/BlockPos;"))
    private BlockPos stickers$landingSurface(Entity entity) {
        return FunctionalStickers.movementSurface(entity, entity.getOnPosLegacy());
    }

    @Inject(method = "getBlockPosBelowThatAffectsMyMovement", at = @At("RETURN"), cancellable = true)
    private void stickers$tractionSurface(CallbackInfoReturnable<BlockPos> callback) {
        var entity = (Entity) (Object) this;
        if (entity.onGround()) {
            callback.setReturnValue(FunctionalStickers.movementSurface(entity, callback.getReturnValue()));
        }
    }
}
