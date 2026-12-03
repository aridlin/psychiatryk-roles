package pl.aridlin.hammer.mixin;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.extensions.IItemExtension;
import org.spongepowered.asm.mixin.Mixin;
import pl.aridlin.hammer.ZipperHarness;

@Mixin(Item.class)
abstract class ZippedFlight implements IItemExtension {
    @Override public boolean canElytraFly(ItemStack stack, LivingEntity entity) {
        if (!ZipperHarness.attached(stack)) return IItemExtension.super.canElytraFly(stack, entity);
        return ZipperHarness.wings(stack, entity.registryAccess()).canElytraFly(entity);
    }

    @Override public boolean elytraFlightTick(ItemStack stack, LivingEntity entity, int flightTicks) {
        if (!ZipperHarness.attached(stack)) return IItemExtension.super.elytraFlightTick(stack, entity, flightTicks);
        return ZipperHarness.fly(stack, entity, flightTicks);
    }
}
