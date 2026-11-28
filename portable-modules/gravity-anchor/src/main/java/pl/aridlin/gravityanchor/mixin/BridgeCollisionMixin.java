package pl.aridlin.gravityanchor.mixin;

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
import pl.aridlin.gravityanchor.TunnelBridge;

@Mixin(CollisionGetter.class)
public interface BridgeCollisionMixin {
    @Inject(method = "getBlockCollisions", at = @At("RETURN"), cancellable = true)
    private void gravityAnchor$includeBridge(Entity entity, AABB box, CallbackInfoReturnable<Iterable<VoxelShape>> callback) {
        if (!((Object) this instanceof Level level)) return;
        var bridge = TunnelBridge.collisions(level, entity, box);
        if (!bridge.isEmpty()) callback.setReturnValue(Iterables.concat(callback.getReturnValue(), bridge));
    }
}
