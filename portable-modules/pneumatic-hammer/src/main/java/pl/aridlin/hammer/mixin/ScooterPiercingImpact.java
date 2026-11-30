package pl.aridlin.hammer.mixin;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import pl.aridlin.hammer.HammerNet;

@Pseudo
@Mixin(targets = "pl.aridlin.kukirin.Scooter", remap = false)
abstract class ScooterPiercingImpact {
    @Redirect(method = "tick", require = 0, at = @At(value = "INVOKE", target =
        "Lnet/minecraft/world/entity/LivingEntity;hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z"))
    private boolean hammer$piercingDamage(LivingEntity target, DamageSource source, float damage) {
        float previous = target.getHealth() + target.getAbsorptionAmount();
        boolean hit = target.hurt(source, damage);
        Entity scooter = (Entity)(Object)this;
        if (hit && target.getHealth() + target.getAbsorptionAmount() < previous
            && scooter.getFirstPassenger() instanceof ServerPlayer driver) {
            var box = target.getBoundingBox();
            Vec3 point = new Vec3(Mth.clamp(scooter.getX(), box.minX, box.maxX),
                Mth.clamp(scooter.getY() + .55, box.minY, box.maxY),
                Mth.clamp(scooter.getZ(), box.minZ, box.maxZ));
            HammerNet.scooterImpact(driver, target, point);
        }
        return hit;
    }
}
