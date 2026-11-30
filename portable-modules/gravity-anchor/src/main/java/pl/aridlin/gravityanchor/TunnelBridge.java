package pl.aridlin.gravityanchor;

import gravitychanger.api.GravityChangerAPI;
import gravitychanger.util.RotationUtil;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class TunnelBridge {
   private static final double HALF_WIDTH = 1.3;
   private static final double THICKNESS = 0.13;
   private static final int LANES = 6;
   private static final ThreadLocal<TunnelBridge.Walk> WALK = new ThreadLocal<>();
   private static final Vec3 FLOOR_OFFSET = new Vec3(0.0, -0.053, 0.0);
   private final List<TunnelBridge.Tile> tiles;
   private final List<TunnelBridge.Span> spans;

   TunnelBridge(List<AnchorFields.Point> var1) {
      ArrayList var2 = new ArrayList();
      ArrayList var3 = new ArrayList();
      Vec3 var4 = null;

      for (int var5 = 1; var5 < var1.size(); var5++) {
         AnchorFields.Point var6 = (AnchorFields.Point)var1.get(var5 - 1);
         AnchorFields.Point var7 = (AnchorFields.Point)var1.get(var5);
         Vec3 var8 = var7.position().subtract(var6.position());
         double var9 = var8.length();
         if (!(var9 < 1.0E-6)) {
            Vec3 var11 = var8.scale(1.0 / var9);
            Vec3 var12 = var11.cross(var6.outward().add(var7.outward())).normalize();
            if (var12.lengthSqr() < 1.0E-6 && var4 != null) {
               var12 = var4.subtract(var11.scale(var4.dot(var11))).normalize();
            }

            if (var12.lengthSqr() < 1.0E-6) {
               var12 = var11.cross(Math.abs(var11.y) < 0.9 ? new Vec3(0.0, 1.0, 0.0) : new Vec3(1.0, 0.0, 0.0)).normalize();
            }

            if (var4 != null && var4.dot(var12) < 0.0) {
               var12 = var12.reverse();
            }

            if (var4 == null) {
               var4 = var12;
            }

            int var13 = (int)Math.ceil(var9 / 0.24);

            for (int var14 = 0; var14 < var13; var14++) {
               double var15 = (double)var14 / var13;
               double var17 = (double)(var14 + 1) / var13;
               Vec3 var19 = var6.position().lerp(var7.position(), var15);
               Vec3 var20 = var6.position().lerp(var7.position(), var17);
               Vec3 var21 = var4.lerp(var12, var15).normalize();
               Vec3 var22 = var4.lerp(var12, var17).normalize();
               Vec3 var23 = var6.outward().lerp(var7.outward(), (var15 + var17) * 0.5).normalize();
               Vec3 var24 = FLOOR_OFFSET.scale(Math.clamp((var23.y - 0.82) / 0.18, 0.0, 1.0));
               var19 = var19.add(var24);
               var20 = var20.add(var24);
               var3.add(new TunnelBridge.Span(var19, var20, var21, var22));
               var23 = var21.add(var22).cross(var20.subtract(var19)).normalize();

               for (int var25 = 0; var25 < 6; var25++) {
                  double var26 = -1.3 + 2.6 * var25 / 6.0;
                  double var28 = -1.3 + 2.6 * (var25 + 1) / 6.0;
                  var2.add(
                     tile(
                        var19.add(var21.scale(var26)),
                        var19.add(var21.scale(var28)),
                        var20.add(var22.scale(var28)),
                        var20.add(var22.scale(var26)),
                        var23,
                        var25 == 0 || var25 == 5
                     )
                  );
               }
            }

            var4 = var12;
         }
      }

      this.tiles = List.copyOf(var2);
      this.spans = List.copyOf(var3);
   }

   List<TunnelBridge.Tile> tiles() {
      return this.tiles;
   }

   TunnelBridge.Pull pullAt(Vec3 var1) {
      double var2 = Double.POSITIVE_INFINITY;
      Vec3 var4 = null;

      for (TunnelBridge.Span var6 : this.spans) {
         Vec3 var7 = var6.end.subtract(var6.start);
         double var8 = Math.clamp(var1.subtract(var6.start).dot(var7) / var7.lengthSqr(), 0.0, 1.0);
         Vec3 var10 = var6.start.add(var7.scale(var8));
         Vec3 var11 = var6.startSide.lerp(var6.endSide, var8).normalize();
         Vec3 var12 = var11.scale(Math.clamp(var1.subtract(var10).dot(var11), -1.3, 1.3));
         double var13 = var1.distanceToSqr(var10.add(var12));
         if (!(var13 >= var2)) {
            var2 = var13;
            var4 = var7.cross(var11).normalize();
         }
      }

      return var4 == null ? null : new TunnelBridge.Pull(var2, var4);
   }

   private static TunnelBridge.Tile tile(Vec3 var0, Vec3 var1, Vec3 var2, Vec3 var3, Vec3 var4, boolean var5) {
      Vec3 var6 = var0.add(var1).add(var2).add(var3).scale(0.25);
      Vec3 var7 = var4.scale(-0.13);
      AABB var8 = new AABB(var0, var1).minmax(new AABB(var2, var3));
      AABB var9 = var8.minmax(var8.move(var7));
      return new TunnelBridge.Tile(var0, var1, var2, var3, var6.add(var4.scale(-0.11)), var9, Shapes.create(var9), var5);
   }

   private static boolean usesRamp(Entity var0) {
      return var0 instanceof Player || AnchorGravity.isScooter(var0);
   }

   public static Vec3 followDeck(Entity var0, Vec3 var1) {
      if (AnchorGravity.eligible(var0) && !AnchorFields.snapshot(var0.level()).links().isEmpty() && usesRamp(var0)) {
         Direction var2 = GravityChangerAPI.getGravityDirection(var0);
         Vec3 var3 = RotationUtil.vecWorldToPlayer(var0.position(), var2);
         double var4 = var3.x + var1.x;
         double var6 = var3.z + var1.z;
         TunnelBridge.Surface var8 = surfaceAt(var0.level(), var2, var4, var6, var3.y);
         double var9 = var8 == null ? Double.POSITIVE_INFINITY : var8.y - var3.y;
         boolean var11 = var0.onGround() || var1.y >= -0.13 && nearSurface(var0.level(), var2, var3);
         boolean var12 = var1.y <= 0.01 && var11 && Math.abs(var9) <= 0.75 + var1.horizontalDistance();
         WALK.set(new TunnelBridge.Walk(var0, var2, var8, var4, var6, var12));
         return !var12 ? var1 : new Vec3(var1.x, var9, var1.z);
      } else {
         return var1;
      }
   }

   public static void endWalk(Entity var0) {
      TunnelBridge.Walk var1 = WALK.get();
      if (var1 != null && var1.walker == var0) {
         WALK.remove();
         Vec3 var2 = RotationUtil.vecWorldToPlayer(var0.position(), var1.gravity);
         if (var1.follow && Math.abs(var2.x - var1.x) < 0.01 && Math.abs(var2.z - var1.z) < 0.01 && Math.abs(var2.y - var1.surface.y) < 0.006) {
            var0.setOnGround(true);
            var0.verticalCollisionBelow = true;
            Vec3 var3 = var0.getDeltaMovement();
            if (var3.y < 0.0) {
               var0.setDeltaMovement(var3.x, 0.0, var3.z);
            }

            var0.fallDistance = 0.0F;
         }
      }
   }

   private static boolean nearSurface(Level var0, Direction var1, Vec3 var2) {
      TunnelBridge.Surface var3 = surfaceAt(var0, var1, var2.x, var2.z, var2.y);
      return var3 != null && Math.abs(var3.y - var2.y) < 0.28;
   }

   private static TunnelBridge.Surface surfaceAt(Level var0, Direction var1, double var2, double var4, double var6) {
      Vec3 var8 = RotationUtil.vecPlayerToWorld(var2, var6, var4, var1);
      double var9 = Double.POSITIVE_INFINITY;
      TunnelBridge.Surface var11 = null;

      for (AnchorFields.Link var13 : AnchorFields.snapshot(var0).links()) {
         if (var13.complete() && var13.bounds().contains(var8)) {
            for (TunnelBridge.Tile var15 : var13.bridge().tiles()) {
               AABB var16 = RotationUtil.boxWorldToPlayer(var15.box, var1);
               if (!(var2 < var16.minX - 1.0E-6) && !(var2 > var16.maxX + 1.0E-6) && !(var4 < var16.minZ - 1.0E-6) && !(var4 > var16.maxZ + 1.0E-6)) {
                  double var17 = var15.heightAt(var1, var2, var4);
                  double var19 = Math.abs(var17 - var6);
                  if (var19 < var9 && var15.exposed(var0)) {
                     var9 = var19;
                     var11 = new TunnelBridge.Surface(var17);
                  }
               }
            }
         }
      }

      return var11;
   }

   public static List<VoxelShape> collisions(Level var0, Entity var1, AABB var2) {
      if (!AnchorGravity.eligible(var1)) {
         return List.of();
      } else {
         List<AnchorFields.Link> var3 = AnchorFields.snapshot(var0).links();
         if (var3.isEmpty()) {
            return List.of();
         } else {
            ArrayList var4 = new ArrayList();
            boolean var5 = usesRamp(var1);
            if (var5) {
               TunnelBridge.Walk var16 = WALK.get();
               Direction var17 = GravityChangerAPI.getGravityDirection(var1);
               AABB var18 = RotationUtil.boxWorldToPlayer(var2, var17);
               Vec3 var19 = var18.getCenter();
               boolean var10 = var16 != null && var16.walker == var1;
               double var11 = var10 ? var16.x : var19.x;
               double var13 = var10 ? var16.z : var19.z;
               TunnelBridge.Surface var15 = var10 ? (var16.follow ? null : var16.surface) : surfaceAt(var0, var17, var11, var13, var18.minY);
               return var15 != null && var18.minY < var15.y + 1.0E-6 && var18.maxY > var15.y - 0.13
                  ? List.of(Shapes.create(RotationUtil.boxPlayerToWorld(var15.collision(var11, var13).bounds(), var17)))
                  : List.of();
            } else {
               for (AnchorFields.Link var7 : var3) {
                  if (var7.complete() && var7.bounds().intersects(var2)) {
                     for (TunnelBridge.Tile var9 : var7.bridge().tiles()) {
                        if (var9.box.intersects(var2) && var9.exposed(var0)) {
                           var4.add(var9.collision);
                        }
                     }
                  }
               }

               return var4;
            }
         }
      }
   }

   record Pull(double distanceSquared, Vec3 down) {
   }

   private record Span(Vec3 start, Vec3 end, Vec3 startSide, Vec3 endSide) {
   }

   private record Surface(double y) {
      VoxelShape collision(double var1, double var3) {
         return Shapes.box(var1 - 0.3, this.y - 0.13, var3 - 0.3, var1 + 0.3, this.y - 0.002, var3 + 0.3);
      }
   }

   record Tile(Vec3 a, Vec3 b, Vec3 c, Vec3 d, Vec3 support, AABB box, VoxelShape collision, boolean rail) {
      double heightAt(Direction var1, double var2, double var4) {
         Vec3 var6 = RotationUtil.vecWorldToPlayer(this.a, var1);
         Vec3 var7 = RotationUtil.vecWorldToPlayer(this.c, var1);
         double var8 = triangleHeight(var6, RotationUtil.vecWorldToPlayer(this.b, var1), var7, var2, var4);
         return Double.isNaN(var8) ? triangleHeight(var6, var7, RotationUtil.vecWorldToPlayer(this.d, var1), var2, var4) : var8;
      }

      private static double triangleHeight(Vec3 var0, Vec3 var1, Vec3 var2, double var3, double var5) {
         double var7 = (var1.z - var2.z) * (var0.x - var2.x) + (var2.x - var1.x) * (var0.z - var2.z);
         if (Math.abs(var7) < 1.0E-7) {
            return Double.NaN;
         } else {
            double var9 = ((var1.z - var2.z) * (var3 - var2.x) + (var2.x - var1.x) * (var5 - var2.z)) / var7;
            double var11 = ((var2.z - var0.z) * (var3 - var2.x) + (var0.x - var2.x) * (var5 - var2.z)) / var7;
            return !(var9 < -1.0E-6) && !(var11 < -1.0E-6) && !(var9 + var11 > 1.000001)
               ? var0.y * var9 + var1.y * var11 + var2.y * (1.0 - var9 - var11)
               : Double.NaN;
         }
      }

      boolean exposed(Level var1) {
         BlockPos var2 = BlockPos.containing(this.support);
         if (!var1.hasChunkAt(var2)) {
            return false;
         } else {
            VoxelShape var3 = var1.getBlockState(var2).getCollisionShape(var1, var2);
            if (var3.isEmpty()) {
               return true;
            } else {
               for (AABB var5 : var3.toAabbs()) {
                  if (var5.contains(this.support.x - var2.getX(), this.support.y - var2.getY(), this.support.z - var2.getZ())) {
                     return false;
                  }
               }

               return true;
            }
         }
      }
   }

   private record Walk(Entity walker, Direction gravity, TunnelBridge.Surface surface, double x, double z, boolean follow) {
   }
}
