package pl.aridlin.hammer.mixin;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import pl.aridlin.hammer.StickerEffects;

@Mixin(AbstractMinecart.class)
abstract class StickerRail {
    @ModifyConstant(method="moveAlongTrack", constant=@Constant(doubleValue=.06))
    private double stickers$poweredRail(double boost) {
        var cart = (AbstractMinecart)(Object)this;
        return cart.getFirstPassenger() instanceof Player rider
            && StickerEffects.RAIL_WAX.worn(rider, net.minecraft.world.entity.EquipmentSlot.LEGS) ? boost * 1.15 : boost;
    }
}
