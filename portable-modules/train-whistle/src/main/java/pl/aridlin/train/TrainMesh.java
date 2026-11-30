package pl.aridlin.train;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack.Pose;
import net.minecraft.world.phys.Vec3;

final class TrainMesh {
   private static final int BLACK = 2437691;
   private static final int STEEL = 5465976;
   private static final int GOLD = 14854491;
   private static final int CREAM = 15129022;
   private static final int RED = 10235188;
   private static final int GREEN = 3237470;
   private static final int WHEEL = 2435634;
   private static final double[] NOSE_Z = new double[]{-5.8, -5.54, -4.9, -4.0, -2.0, -0.3, 0.56, 1.31, 1.94, 2.48, 2.88, 3.14, 3.26};
   private static final double[] NOSE_WIDTH = new double[]{0.25, 0.7, 1.04, 1.24, 1.26, 1.26, 1.24, 1.16, 1.02, 0.81, 0.58, 0.33, 0.045};
   private static final double[] NOSE_ROOF = new double[]{0.24, 0.51, 0.76, 1.05, 1.06, 1.06, 1.03, 0.9, 0.74, 0.56, 0.39, 0.24, 0.1};
   private static final double[] COACH_Z = new double[]{-5.8, -5.55, -5.27, -3.52, -1.65, 0.2, 2.35, 3.0, 3.26};
   private static final double[] COACH_WIDTH = new double[]{0.98, 1.12, 1.25, 1.26, 1.26, 1.26, 1.26, 1.14, 1.01};
   private static final double[] COACH_ROOF = new double[]{0.8, 0.91, 1.03, 1.06, 1.06, 1.06, 1.06, 0.94, 0.82};

   private TrainMesh() {
   }

   static void locomotive(VertexConsumer var0, Pose var1, double var2) {
      box(var0, var1, -1.06, 0.35, -2.3, 1.06, 0.65, 2.27, 2437691);
      box(var0, var1, -0.99, 0.51, 1.93, 0.99, 0.78, 2.38, 14854491);
      box(var0, var1, -0.71, 0.8, -0.29, 0.71, 1.82, 1.7, 2437691);
      box(var0, var1, -0.54, 1.82, -0.29, 0.54, 2.03, 1.67, 2437691);
      box(var0, var1, -0.49, 0.72, -0.28, 0.49, 0.84, 1.65, 2437691);

      for (double var7 : new double[]{0.09, 1.07}) {
         box(var0, var1, -0.742, 0.77, var7, 0.742, 1.89, var7 + 0.08, 14854491);
         box(var0, var1, -0.58, 1.87, var7, 0.58, 2.065, var7 + 0.08, 14854491);
      }

      for (int var26 : new int[]{-1, 1}) {
         double var8 = var26 < 0 ? -0.744 : 0.706;
         double var10 = var26 < 0 ? -0.706 : 0.744;

         for (int var12 = 0; var12 < 3; var12++) {
            double var13 = -0.18 + var12 * 0.58;
            box(var0, var1, var8, 0.96, var13, var10, 1.55, var13 + 0.46, var12 % 2 == 0 ? 3556944 : 2898500);
            box(var0, var1, var8 - 0.007, 1.47, var13 + 0.06, var10 + 0.007, 1.53, var13 + 0.12, 8885146);
            box(var0, var1, var8 - 0.007, 1.47, var13 + 0.34, var10 + 0.007, 1.53, var13 + 0.4, 8885146);
         }
      }

      box(var0, var1, -0.71, 0.78, 1.68, 0.71, 1.88, 1.84, 5465976);
      box(var0, var1, -0.54, 0.9, 1.82, 0.54, 1.73, 1.87, 2437691);
      box(var0, var1, -0.8, 0.7, -1.95, 0.8, 0.96, -0.34, 3237470);
      box(var0, var1, -0.81, 0.93, -1.95, -0.68, 1.145, -0.35, 3237470);
      box(var0, var1, 0.68, 0.93, -1.95, 0.81, 1.145, -0.35, 3237470);
      box(var0, var1, -0.96, 2.28, -2.09, 0.96, 2.52, -0.28, 2437691);

      for (int var27 : new int[]{-1, 1}) {
         double var29 = var27 * 0.74;
         box(var0, var1, var29 - 0.083, 1.12, -1.96, var29 + 0.083, 2.31, -1.8, 3237470);
         box(var0, var1, var29 - 0.083, 1.12, -0.52, var29 + 0.083, 2.31, -0.34, 3237470);
      }

      box(var0, var1, -0.61, 0.94, -1.68, 0.59, 1.08, -1.02, 15129022);
      box(var0, var1, -0.35, 1.2, 1.818, 0.35, 1.53, 1.87, 2437691);
      box(var0, var1, -0.16, 1.43, 1.86, 0.16, 1.71, 1.98, 16767625);
      box(var0, var1, -0.2, 1.98, 1.0, 0.2, 2.79, 1.43, 2437691);
      box(var0, var1, -0.31, 2.63, 0.88, 0.31, 2.91, 1.53, 5465976);
      box(var0, var1, -0.24, 1.98, 0.0, 0.24, 2.2, 0.45, 14854491);
      box(var0, var1, -0.83, 0.18, 1.73, 0.83, 0.48, 2.45, 10235188);

      for (int var17 = -3; var17 <= 3; var17++) {
         double var21 = var17 * 0.21;
         box(var0, var1, var21 - 0.057, 0.24, 2.34, var21 + 0.057, 0.6, 2.49, var17 % 2 == 0 ? 5465976 : 2437691);
      }

      wheels(var0, var1, var2, 10235188);

      for (int var28 : new int[]{-1, 1}) {
         double var30 = var28 * 1.095;
         double var31 = Math.sin(var2) * 0.18;
         double var32 = Math.cos(var2) * 0.18;
         box(var0, var1, var30 - 0.041, 0.43 + var32, -1.43 + var31, var30 + 0.041, 0.51 + var32, 1.54 + var31, 14854491);
      }

      box(var0, var1, -0.17, 0.42, -2.65, 0.17, 0.66, -2.22, 5465976);
   }

   static void coach(VertexConsumer var0, Pose var1, int var2, double var3) {
      int var5 = var2 == 2 ? 10235188 : 3237470;
      box(var0, var1, -0.99, 0.36, -2.22, 0.99, 0.64, 2.22, 2437691);
      box(var0, var1, -0.95, 0.64, -2.15, 0.95, 0.82, 2.15, var5);
      box(var0, var1, -0.96, 0.8, -2.12, -0.78, 1.13, 2.12, var5);
      box(var0, var1, 0.78, 0.8, -2.12, 0.96, 1.13, 2.12, var5);
      box(var0, var1, -0.96, 0.81, -2.14, 0.96, 1.43, -1.99, var5);
      box(var0, var1, -0.96, 0.81, 1.99, 0.96, 1.43, 2.14, var5);

      for (int var9 : new int[]{-1, 1}) {
         box(var0, var1, var9 * 0.86 - 0.09, 1.1, -2.14, var9 * 0.86 + 0.09, 1.2, 2.14, 14854491);
      }

      if (var2 == 2) {
         box(var0, var1, -0.65, 0.82, -0.78, 0.64, 1.58, 0.6, 10710849);
         box(var0, var1, -0.67, 1.47, -0.8, 0.66, 1.64, 0.63, 12421202);
         box(var0, var1, -0.13, 1.36, 0.6, 0.13, 1.57, 0.654, 14854491);
      } else {
         box(var0, var1, -0.59, 0.83, -1.42, 0.61, 1.04, -0.74, 15129022);
         box(var0, var1, -0.59, 0.83, 0.66, 0.61, 1.04, 1.32, 15129022);
         box(var0, var1, -0.62, 1.02, -1.48, 0.63, 1.29, -1.34, var5);
         box(var0, var1, -0.62, 1.02, 1.23, 0.63, 1.29, 1.37, var5);
      }

      wheels(var0, var1, var3, var5);
      box(var0, var1, -0.16, 0.42, -2.68, 0.16, 0.62, -2.12, 5465976);
   }

   private static void wheels(VertexConsumer var0, Pose var1, double var2, int var4) {
      for (int var8 : new int[]{-1, 1}) {
         for (double var12 : new double[]{-1.49, 1.35}) {
            double var14 = var8 * 1.01;
            Vec3 var16 = new Vec3(var14, 0.44, var12);
            int var17 = var8;

            for (int var18 = 0; var18 < 16; var18++) {
               double var19 = var18 * Math.PI / 8.0;
               double var21 = (var18 + 1) * Math.PI / 8.0;
               Vec3 var23 = var16.add(0.0, Math.cos(var19) * 0.43, Math.sin(var19) * 0.43);
               Vec3 var24 = var16.add(0.0, Math.cos(var21) * 0.43, Math.sin(var21) * 0.43);
               triangle(var0, var1, var16, var23, var24, var18 % 3 == 0 ? var4 : 2435634, 255);
               quad(var0, var1, var23, var24, var24.add(-var17 * 0.16, 0.0, 0.0), var23.add(-var17 * 0.16, 0.0, 0.0), 5465976, 255);
            }

            Vec3 var25 = var16.add(var8 * 0.007, Math.cos(var2) * 0.32, Math.sin(var2) * 0.32);
            Vec3 var26 = var16.add(var8 * 0.007, -Math.cos(var2) * 0.32, -Math.sin(var2) * 0.32);
            Vec3 var20 = new Vec3(0.0, -Math.sin(var2) * 0.035, Math.cos(var2) * 0.035);
            quad(var0, var1, var25.add(var20), var26.add(var20), var26.subtract(var20), var25.subtract(var20), 14854491, 255);
         }
      }
   }

   static void bullet(VertexConsumer var0, Pose var1, boolean var2, double var3, double var5) {
      double[] var7 = var2 ? NOSE_Z : COACH_Z;
      double[] var8 = var2 ? NOSE_WIDTH : COACH_WIDTH;
      double[] var9 = var2 ? NOSE_ROOF : COACH_ROOF;
      byte var10 = 32;

      for (int var11 = 0; var11 < var7.length - 1; var11++) {
         if (!(var7[var11] >= var5) && !(var7[var11 + 1] <= var3)) {
            double var12 = Math.max(var7[var11], var3);
            double var14 = Math.min(var7[var11 + 1], var5);
            double var16 = (var12 - var7[var11]) / (var7[var11 + 1] - var7[var11]);
            double var18 = (var14 - var7[var11]) / (var7[var11 + 1] - var7[var11]);

            for (int var20 = 0; var20 < var10; var20++) {
               double var21 = var20 * Math.PI * 2.0 / var10;
               double var23 = (var20 + 1) * Math.PI * 2.0 / var10;
               double var25 = (var21 + var23) * 0.5;
               double var27 = Math.sin(var25);
               boolean var29 = var2 && var11 >= 5 && var11 <= 7 && var27 > 0.42;
               boolean var30 = var27 > -0.3 && var27 < 0.03;
               int var31 = var29 ? 1518141 : (var30 ? 3563475 : (var27 < -0.55 ? 2700872 : 15002091));
               int var32 = shade(var31, 0.72 + 0.25 * Math.max(0.0, var27) + 0.1 * Math.cos(var25));
               Vec3 var33 = bulletRing(var7, var8, var9, var11, var21);
               Vec3 var34 = bulletRing(var7, var8, var9, var11, var23);
               Vec3 var35 = bulletRing(var7, var8, var9, var11 + 1, var23);
               Vec3 var36 = bulletRing(var7, var8, var9, var11 + 1, var21);
               quad(var0, var1, var33.lerp(var36, var16), var34.lerp(var35, var16), var34.lerp(var35, var18), var33.lerp(var36, var18), var32, 255);
            }
         }
      }

      for (int var39 : new int[]{-1, 1}) {
         if (var2 && var3 < 2.34 && var5 > 2.19) {
            box(var0, var1, var39 * 0.65 - 0.12, -0.03, Math.max(2.19, var3), var39 * 0.65 + 0.12, 0.03, Math.min(2.34, var5), 13956095);
         }

         for (int var15 = 0; var15 < (var2 ? 3 : 5); var15++) {
            double var40 = -4.7 + var15 * 1.38;
            if (!(var3 > var40 + 0.89) && !(var5 < var40)) {
               double var41 = var39 * 1.235;
               box(var0, var1, var41 - 0.021, 0.16, Math.max(var40, var3), var41 + 0.021, 0.52, Math.min(var40 + 0.89, var5), 2637140);
            }
         }
      }
   }

   private static Vec3 bulletRing(double[] var0, double[] var1, double[] var2, int var3, double var4) {
      return new Vec3(Math.cos(var4) * var1[var3], Math.sin(var4) * var2[var3], var0[var3]);
   }

   static void box(VertexConsumer var0, Pose var1, double var2, double var4, double var6, double var8, double var10, double var12, int var14) {
      Vec3 var15 = new Vec3(var2, var4, var6);
      Vec3 var16 = new Vec3(var8, var4, var6);
      Vec3 var17 = new Vec3(var2, var10, var6);
      Vec3 var18 = new Vec3(var8, var10, var6);
      Vec3 var19 = new Vec3(var2, var4, var12);
      Vec3 var20 = new Vec3(var8, var4, var12);
      Vec3 var21 = new Vec3(var2, var10, var12);
      Vec3 var22 = new Vec3(var8, var10, var12);
      quad(var0, var1, var15, var16, var18, var17, shade(var14, 0.79), 255);
      quad(var0, var1, var19, var20, var22, var21, shade(var14, 0.82), 255);
      quad(var0, var1, var15, var19, var21, var17, shade(var14, 0.74), 255);
      quad(var0, var1, var16, var20, var22, var18, shade(var14, 0.91), 255);
      quad(var0, var1, var17, var18, var22, var21, var14, 255);
      quad(var0, var1, var15, var16, var20, var19, shade(var14, 0.69), 255);
   }

   static void quad(VertexConsumer var0, Pose var1, Vec3 var2, Vec3 var3, Vec3 var4, Vec3 var5, int var6, int var7) {
      triangle(var0, var1, var2, var3, var4, var6, var7);
      triangle(var0, var1, var2, var4, var5, var6, var7);
   }

   static void triangle(VertexConsumer var0, Pose var1, Vec3 var2, Vec3 var3, Vec3 var4, int var5, int var6) {
      vertex(var0, var1, var2, var5, var6);
      vertex(var0, var1, var3, var5, var6);
      vertex(var0, var1, var4, var5, var6);
   }

   private static void vertex(VertexConsumer var0, Pose var1, Vec3 var2, int var3, int var4) {
      var0.addVertex(var1, (float)var2.x, (float)var2.y, (float)var2.z).setColor(var4 << 24 | var3);
   }

   private static int shade(int var0, double var1) {
      return (int)((var0 >> 16 & 0xFF) * var1) << 16 | (int)((var0 >> 8 & 0xFF) * var1) << 8 | (int)((var0 & 0xFF) * var1);
   }
}
