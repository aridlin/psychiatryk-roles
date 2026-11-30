package pl.aridlin.evidence;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack.Pose;
import net.minecraft.world.phys.Vec3;

final class ChronicleEffects {
   private static final double TURN = Math.PI * 2;
   private static final String[] ZERO = new String[]{"111", "101", "101", "101", "111"};
   private static final String[] ONE = new String[]{"010", "110", "010", "010", "111"};

   private ChronicleEffects() {
   }

   static void draw(VertexConsumer var0, Pose var1, Vec3 var2, Vec3 var3, int var4, double var5, boolean var7) {
      if (var7) {
         drawIceCracks(var0, var1, var2, var3, var4, var5);
      } else {
         launchFlare(var0, var1, var2, var3, var4, var5);
         double var8 = Math.max(0.0, (var5 - 0.085) / 0.915);
         double var10 = var4 * (0.25 + 0.67 * (1.0 - Math.pow(1.0 - var8, 3.05)));
         double var12 = 0.1 + var8 * 1.23;
         int var14 = (int)(248.0 * Math.pow(1.0 - var5, 0.39));
         int var15 = var14 << 24 | 16747074;
         int var16 = var14 << 24 | 16769709;

         for (int var17 = 0; var17 < 8; var17++) {
            double var18 = var17 * (Math.PI * 2) / 8.0 - var5 * 0.43;
            arc(var0, var1, var3, var18, var10, var12, var15);
            arc(var0, var1, var3, var18 + 0.23, var10 * 0.83, var12 + 0.025, var16);
            if (var17 % 2 == 0) {
               arc(var0, var1, var3, var18 + 0.1, var10 * 1.05, var12 - 0.63, var15);
            }

            double var20 = var18 + 0.42;
            Vec3 var22 = new Vec3(Math.cos(var20), 0.0, Math.sin(var20));
            Vec3 var23 = new Vec3(-var22.z, 0.0, var22.x);
            Vec3 var24 = var3.add(var22.scale(var10 * 0.92)).add(0.0, var12 + 0.04, 0.0);

            for (int var25 = 0; var25 < 3; var25++) {
               glyph(var0, var1, var24.add(var23.scale((var25 - 1) * 0.29)), var23, var22, (var17 * 7 + var25 * 5 & 3) > 1 ? ZERO : ONE, var16);
            }
         }
      }
   }

   private static void launchFlare(VertexConsumer var0, Pose var1, Vec3 var2, Vec3 var3, int var4, double var5) {
      if (!(var5 >= 0.64)) {
         Vec3 var7 = var2.subtract(var3).normalize();
         if (var7.lengthSqr() < 0.5) {
            var7 = new Vec3(0.0, 0.0, 1.0);
         }

         Vec3 var8 = new Vec3(var7.z, 0.0, -var7.x).normalize();
         if (var8.lengthSqr() < 0.5) {
            var8 = new Vec3(1.0, 0.0, 0.0);
         }

         Vec3 var9 = var7.cross(var8).normalize();
         double var10 = Math.max(0.0, (var5 - 0.065) / 0.575);
         double var12 = 1.0 - Math.pow(1.0 - var10, 2.9);
         double var14 = var5 < 0.065 ? 0.32 * (1.0 - var5 / 0.065) : 0.0;
         double var16 = 0.38 + var4 * 0.67 * var12 + var14;
         double var18 = Math.max(0.05, var16 * (0.28 + var10 * 0.55));
         int var20 = (int)(253.0 * Math.pow(1.0 - var10, 1.05));
         Vec3 var21 = var3.add(var7.scale(0.25));

         for (int var22 = 0; var22 < 14; var22++) {
            double var23 = var22 * (Math.PI * 2) / 14.0 + var5 * 0.19;
            Vec3 var25 = var8.scale(Math.cos(var23)).add(var9.scale(Math.sin(var23)));
            Vec3 var26 = var8.scale(-Math.sin(var23)).add(var9.scale(Math.cos(var23)));
            double var27 = var16 * (var22 % 2 == 0 ? 1.0 : 0.67);
            Vec3 var29 = var21.add(var25.scale(var18));
            Vec3 var30 = var21.add(var25.scale(var27));
            Vec3 var31 = var29.lerp(var30, 0.56).add(var26.scale(0.12 + var12 * 0.22));
            crackRibbon(var0, var1, var29, var31, var7, 0.09, var20 << 24 | 16748602);
            crackRibbon(var0, var1, var31, var30, var7, 0.053, var20 << 24 | 16771788);
            if (var22 % 2 == 0) {
               Vec3 var32 = var30.add(var26.scale(0.11)).add(var25.scale(0.19));
               crackRibbon(var0, var1, var30, var32, var7, 0.065, var20 << 24 | 16051674);
            }
         }

         if (var10 < 0.36) {
            double var33 = 0.12 + 0.49 * Math.sin(Math.min(1.0, var10 * 2.2) * Math.PI);
            int var24 = var20 * 9 / 10 << 24 | 16774612;
            quad(
               var0,
               var1,
               var21.add(var8.scale(var33)),
               var21.add(var9.scale(var33)),
               var21.subtract(var8.scale(var33)),
               var21.subtract(var9.scale(var33)),
               var24
            );
         }
      }
   }

   private static void arc(VertexConsumer var0, Pose var1, Vec3 var2, double var3, double var5, double var7, int var9) {
      for (int var10 = 0; var10 < 5; var10++) {
         double var11 = var3 + var10 * 0.075;
         quad(
            var0,
            var1,
            orbit(var2, var11, var5, var7),
            orbit(var2, var11 + 0.061, var5, var7),
            orbit(var2, var11 + 0.061, var5 - 0.13, var7),
            orbit(var2, var11, var5 - 0.13, var7),
            var9
         );
      }
   }

   private static Vec3 orbit(Vec3 var0, double var1, double var3, double var5) {
      return var0.add(Math.cos(var1) * var3, var5, Math.sin(var1) * var3);
   }

   private static void glyph(VertexConsumer var0, Pose var1, Vec3 var2, Vec3 var3, Vec3 var4, String[] var5, int var6) {
      double var7 = 0.07;

      for (int var9 = 0; var9 < var5.length; var9++) {
         for (int var10 = 0; var10 < 3; var10++) {
            if (var5[var9].charAt(var10) == '1') {
               Vec3 var11 = var2.add(var3.scale((var10 - 1.5) * var7)).add(var4.scale((var9 - 2.5) * var7));
               Vec3 var12 = var3.scale(var7 * 0.91);
               Vec3 var13 = var4.scale(var7 * 0.91);
               quad(var0, var1, var11, var11.add(var12), var11.add(var12).add(var13), var11.add(var13), var6);
            }
         }
      }
   }

   private static void drawIceCracks(VertexConsumer var0, Pose var1, Vec3 var2, Vec3 var3, int var4, double var5) {
      Vec3 var7 = var2.subtract(var3).normalize();
      if (!(var7.lengthSqr() < 0.5)) {
         Vec3 var8 = new Vec3(var7.z, 0.0, -var7.x).normalize();
         if (var8.lengthSqr() < 0.5) {
            var8 = new Vec3(1.0, 0.0, 0.0);
         }

         Vec3 var9 = var8.cross(var7).normalize();
         double var10 = Math.min(1.0, var5 * 4.8);
         int var12 = (int)(255.0 * Math.pow(1.0 - var5, 0.82));
         double var13 = var4 + 0.04;

         for (int var15 = 0; var15 < 9; var15++) {
            double var16 = var15 * (Math.PI * 2) / 9.0 + 0.17;
            Vec3 var18 = var8.scale(Math.cos(var16)).add(var9.scale(Math.sin(var16)));
            Vec3 var19 = var8.scale(-Math.sin(var16)).add(var9.scale(Math.cos(var16)));
            Vec3 var20 = var7.add(var8.scale((var15 % 3 - 1) * 0.19)).add(var9.scale(var15 % 2 * 0.12));
            Vec3 var21 = surfacePoint(var3, var20, var13);

            for (int var22 = 1; var22 <= 6; var22++) {
               double var23 = var22 * 0.157 * var10;
               double var25 = ((var22 & 1) == 0 ? -0.095 : 0.052) * var10 * (var15 % 3 + 1) * 0.69;
               Vec3 var27 = surfacePoint(var3, var20.add(var18.scale(var23)).add(var19.scale(var25)), var13);
               crackRibbon(var0, var1, var21, var27, var7, 0.063 + (6 - var22) * 0.008, var12 << 24 | 15858943);
               if (var22 == 3 || var22 == 5) {
                  Vec3 var28 = surfacePoint(
                     var3, var20.add(var18.scale(var23 + 0.11 * var10)).add(var19.scale((var25 + (var22 == 3 ? 0.24 : -0.2)) * var10)), var13
                  );
                  crackRibbon(var0, var1, var27, var28, var7, 0.033, var12 * 3 / 4 << 24 | 11394806);
               }

               var21 = var27;
            }
         }
      }
   }

   private static Vec3 surfacePoint(Vec3 var0, Vec3 var1, double var2) {
      return var0.add(var1.normalize().scale(var2));
   }

   private static void crackRibbon(VertexConsumer var0, Pose var1, Vec3 var2, Vec3 var3, Vec3 var4, double var5, int var7) {
      Vec3 var8 = var3.subtract(var2).cross(var4).normalize().scale(var5);
      quad(var0, var1, var2.add(var8), var3.add(var8), var3.subtract(var8), var2.subtract(var8), var7);
   }

   private static void quad(VertexConsumer var0, Pose var1, Vec3 var2, Vec3 var3, Vec3 var4, Vec3 var5, int var6) {
      vertex(var0, var1, var2, var6);
      vertex(var0, var1, var3, var6);
      vertex(var0, var1, var4, var6);
      vertex(var0, var1, var5, var6);
   }

   private static void vertex(VertexConsumer var0, Pose var1, Vec3 var2, int var3) {
      var0.addVertex(var1, (float)var2.x, (float)var2.y, (float)var2.z).setColor(var3);
   }
}
