package pl.aridlin.train;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

final class TrainPath {
   static final int MAX_FLAGS = 18;
   static final double MAX_LEG = 48.0;
   final List<Vec3> points;
   private final List<Vec3> samples = new ArrayList<>();
   private final double[] distance;
   private final double[] stations;

   TrainPath(List<Vec3> var1) {
      this.points = List.copyOf(var1);
      this.stations = new double[var1.size()];
      this.samples.add((Vec3)var1.getFirst());
      ArrayList<Double> var2 = new ArrayList<>();
      var2.add(0.0);

      for (int var3 = 0; var3 < var1.size() - 1; var3++) {
         Vec3 var4 = (Vec3)var1.get(Math.max(0, var3 - 1));
         Vec3 var5 = (Vec3)var1.get(var3);
         Vec3 var6 = (Vec3)var1.get(var3 + 1);
         Vec3 var7 = (Vec3)var1.get(Math.min(var1.size() - 1, var3 + 2));
         int var8 = Math.max(4, (int)Math.ceil(var5.distanceTo(var6) * 4.0));

         for (int var9 = 1; var9 <= var8; var9++) {
            double var10 = (double)var9 / var8;
            Vec3 var12 = catmull(var4, var5, var6, var7, var10);
            var2.add((Double)var2.getLast() + var12.distanceTo(this.samples.getLast()));
            this.samples.add(var12);
         }

         this.stations[var3 + 1] = (Double)var2.getLast();
      }

      this.distance = var2.stream().mapToDouble(Double::doubleValue).toArray();
   }

   private static Vec3 catmull(Vec3 var0, Vec3 var1, Vec3 var2, Vec3 var3, double var4) {
      Vec3 var6 = var2.subtract(var1);
      double var7 = var6.length();
      Vec3 var9 = var2.subtract(var0).normalize().scale(var7 * 0.84);
      Vec3 var10 = var3.subtract(var1).normalize().scale(var7 * 0.84);
      double var11 = var4 * var4;
      double var13 = var11 * var4;
      return var1.scale(2.0 * var13 - 3.0 * var11 + 1.0)
         .add(var9.scale(var13 - 2.0 * var11 + var4))
         .add(var2.scale(-2.0 * var13 + 3.0 * var11))
         .add(var10.scale(var13 - var11));
   }

   double length() {
      return this.distance[this.distance.length - 1];
   }

   double station(int var1) {
      return this.stations[var1];
   }

   Vec3 at(double var1) {
      if (var1 < 0.0) {
         return this.samples.getFirst().add(this.endTangent(false).scale(var1));
      } else if (var1 > this.length()) {
         return this.samples.getLast().add(this.endTangent(true).scale(var1 - this.length()));
      } else {
         int var3 = Arrays.binarySearch(this.distance, var1);
         if (var3 >= 0) {
            return this.samples.get(var3);
         } else {
            int var4 = -var3 - 1;
            double var5 = this.distance[var4] - this.distance[var4 - 1];
            return this.samples.get(var4 - 1).lerp(this.samples.get(var4), var5 < 1.0E-8 ? 0.0 : (var1 - this.distance[var4 - 1]) / var5);
         }
      }
   }

   Vec3 direction(double var1) {
      return this.at(var1 + 0.23).subtract(this.at(var1 - 0.23)).normalize();
   }

   private Vec3 endTangent(boolean var1) {
      int var2 = this.samples.size() - 1;
      return var1 ? this.samples.get(var2).subtract(this.samples.get(var2 - 1)).normalize() : this.samples.get(1).subtract(this.samples.getFirst()).normalize();
   }

   static Vec3 horizontal(Vec3 var0) {
      Vec3 var1 = new Vec3(var0.x, 0.0, var0.z);
      return var1.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : var1.normalize();
   }

   static float yaw(Vec3 var0) {
      return (float)(Mth.atan2(-var0.x, var0.z) * 180.0 / Math.PI);
   }
}
