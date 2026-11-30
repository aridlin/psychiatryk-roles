package pl.aridlin.gravityanchor.mixin;

import com.google.common.collect.Iterables;
import java.util.List;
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

@Mixin({CollisionGetter.class})
public interface BridgeCollisionMixin {
   @Inject(
      method = {"getBlockCollisions"},
      at = {@At("RETURN")},
      cancellable = true
   )
   private void gravityAnchor$includeBridge(Entity var1, AABB var2, CallbackInfoReturnable<Iterable<VoxelShape>> var3) {
      if (this instanceof Level var4) {
         List var5 = TunnelBridge.collisions(var4, var1, var2);
         if (!var5.isEmpty()) {
            var3.setReturnValue(Iterables.concat((Iterable)var3.getReturnValue(), var5));
         }
      }
   }
}
