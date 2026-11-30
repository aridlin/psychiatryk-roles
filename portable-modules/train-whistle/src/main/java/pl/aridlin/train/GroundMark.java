package pl.aridlin.train;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.ClipContext.Block;
import net.minecraft.world.level.ClipContext.Fluid;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult.Type;
import net.minecraft.world.phys.shapes.CollisionContext;

final class GroundMark {
   private static final int REACH = 4;
   private final double[][] height = new double[9][9];
   private BlockPos center;
   private int sampledTick = -100;

   void update(ClientLevel var1, Vec3 var2, int var3) {
      BlockPos var4 = BlockPos.containing(var2);
      if (!var4.equals(this.center) || var3 - this.sampledTick >= 12) {
         this.center = var4;
         this.sampledTick = var3;

         for (int var5 = -4; var5 <= 4; var5++) {
            for (int var6 = -4; var6 <= 4; var6++) {
               double var7 = this.center.getX() + var5 + 0.5;
               double var9 = this.center.getZ() + var6 + 0.5;
               BlockHitResult var11 = var1.clip(
                  new ClipContext(
                     new Vec3(var7, var2.y + 0.65, var9), new Vec3(var7, var2.y - 10.0, var9), Block.COLLIDER, Fluid.NONE, CollisionContext.empty()
                  )
               );
               this.height[var5 + 4][var6 + 4] = var11.getType() == Type.BLOCK && var11.getDirection() == Direction.UP
                  ? var11.getLocation().y + 0.035
                  : Double.NaN;
            }
         }
      }
   }

   Vec3 at(double var1, double var3) {
      if (this.center == null) {
         return null;
      } else {
         int var5 = (int)Math.floor(var1) - this.center.getX() + 4;
         int var6 = (int)Math.floor(var3) - this.center.getZ() + 4;
         if (var5 >= 0 && var6 >= 0 && var5 < this.height.length && var6 < this.height.length) {
            double var7 = this.height[var5][var6];
            return Double.isFinite(var7) ? new Vec3(var1, var7, var3) : null;
         } else {
            return null;
         }
      }
   }

   void clear() {
      this.center = null;
   }
}
