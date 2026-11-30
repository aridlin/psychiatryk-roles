package pl.aridlin.evidence.mixin;

import com.google.common.collect.Iterables;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.CollisionGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import pl.aridlin.evidence.ForkFields;

@Mixin(CollisionGetter.class)
public interface ForkFloor {
    @Inject(method="getBlockCollisions",at=@At("RETURN"),cancellable=true)
    private void evidence$floor(Entity actor, AABB box, CallbackInfoReturnable<Iterable<VoxelShape>> result) {
        if (!((Object)this instanceof Level world)) return;
        var floors = ForkFields.floors(world,actor,box);
        if(!floors.isEmpty()) result.setReturnValue(Iterables.concat(result.getReturnValue(),floors));
    }
}
