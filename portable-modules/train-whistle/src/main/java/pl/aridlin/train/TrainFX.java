package pl.aridlin.train;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.shaders.Uniform;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.PoseStack.Pose;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import java.io.IOException;
import java.io.UncheckedIOException;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.RenderStateShard.ShaderStateShard;
import net.minecraft.client.renderer.RenderType.CompositeState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Vector3f;
import org.joml.Vector4f;

final class TrainFX extends RenderType {
   static final RenderType SOLID = create(
      "train_mesh",
      DefaultVertexFormat.POSITION_COLOR,
      Mode.TRIANGLES,
      65536,
      false,
      false,
      CompositeState.builder().setShaderState(POSITION_COLOR_SHADER).setCullState(NO_CULL).setDepthTestState(LEQUAL_DEPTH_TEST).createCompositeState(false)
   );
   static final RenderType LIGHT = create(
      "train_light",
      DefaultVertexFormat.POSITION_COLOR,
      Mode.TRIANGLES,
      24576,
      false,
      false,
      CompositeState.builder()
         .setShaderState(POSITION_COLOR_SHADER)
         .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
         .setWriteMaskState(COLOR_WRITE)
         .setCullState(NO_CULL)
         .setDepthTestState(LEQUAL_DEPTH_TEST)
         .createCompositeState(false)
   );
   static final RenderType WAVE = create(
      "train_refraction",
      DefaultVertexFormat.POSITION_COLOR,
      Mode.TRIANGLES,
      65536,
      false,
      false,
      CompositeState.builder()
         .setShaderState(new ShaderStateShard(() -> TrainFX.wave))
         .setWriteMaskState(COLOR_WRITE)
         .setDepthTestState(LEQUAL_DEPTH_TEST)
         .setCullState(CULL)
         .createCompositeState(false)
   );
   static final RenderType INK = create(
      "train_hit_frame",
      DefaultVertexFormat.POSITION_COLOR,
      Mode.TRIANGLES,
      512,
      false,
      false,
      CompositeState.builder()
         .setShaderState(new ShaderStateShard(() -> TrainFX.ink))
         .setWriteMaskState(COLOR_WRITE)
         .setDepthTestState(NO_DEPTH_TEST)
         .setCullState(NO_CULL)
         .createCompositeState(false)
   );
   private static ShaderInstance wave;
   private static ShaderInstance ink;
   private static TextureTarget scene;
   private static final int RINGS = 14;
   private static final int SLICES = 44;
   private static final Vec3[][] SPHERE = new Vec3[15][45];

   private TrainFX(String var1, VertexFormat var2, Mode var3, int var4, boolean var5, boolean var6, Runnable var7, Runnable var8) {
      super(var1, var2, var3, var4, var5, var6, var7, var8);
   }

   static void register(RegisterShadersEvent var0) {
      try {
         var0.registerShader(new ShaderInstance(var0.getResourceProvider(), TrainMod.id("wave"), DefaultVertexFormat.POSITION_COLOR), var0x -> wave = var0x);
         var0.registerShader(new ShaderInstance(var0.getResourceProvider(), TrainMod.id("ink"), DefaultVertexFormat.POSITION_COLOR), var0x -> ink = var0x);
      } catch (IOException var2) {
         throw new UncheckedIOException(var2);
      }
   }

   static boolean snapshot(Minecraft var0, boolean capture) {
      if (wave != null && ink != null) {
         RenderTarget var1 = var0.getMainRenderTarget();
         if (var1.width >= 1 && var1.height >= 1 && var1.frameBufferId >= 0) {
            capture |= scene == null || scene.width != var1.width || scene.height != var1.height;
            if (scene == null) {
               scene = new TextureTarget(var1.width, var1.height, false, Minecraft.ON_OSX);
            } else if (scene.width != var1.width || scene.height != var1.height) {
               scene.resize(var1.width, var1.height, Minecraft.ON_OSX);
            }

            scene.setFilterMode(9729);
            if (capture) {
               GlStateManager._glBindFramebuffer(36008, var1.frameBufferId);
               GlStateManager._glBindFramebuffer(36009, scene.frameBufferId);
               GlStateManager._glBlitFrameBuffer(0, 0, var1.width, var1.height, 0, 0, scene.width, scene.height, 16384, 9728);
               var1.bindWrite(false);
            }
            wave.setSampler("SceneColor", scene.getColorTextureId());
            ink.setSampler("SceneColor", scene.getColorTextureId());
            return true;
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   static void hit(VertexConsumer var0, RenderLevelStageEvent var1, Vec3 var2, int var3, boolean project) {
      if (project) {
         Vec3 var4 = var2.subtract(var1.getCamera().getPosition());
         Vector4f var5 = new Vector4f((float)var4.x, (float)var4.y, (float)var4.z, 1.0F);
         var1.getModelViewMatrix().transform(var5);
         var1.getProjectionMatrix().transform(var5);
         Uniform var6 = ink.getUniform("HitFocus");
         if (var5.w > 0.001F) {
            var6.set(0.5F + 0.5F * var5.x / var5.w, 0.5F + 0.5F * var5.y / var5.w, 1.0F);
         } else {
            var6.set(0.0F, 0.0F, 0.0F);
         }

      }
      int var7 = var3 == 0 ? 0 : (var3 == 1 ? 255 : 128);
      var0.addVertex(-1.0F, -1.0F, 0.0F).setColor(var7, 0, 0, 255);
      var0.addVertex(1.0F, -1.0F, 0.0F).setColor(var7, 0, 0, 255);
      var0.addVertex(1.0F, 1.0F, 0.0F).setColor(var7, 0, 0, 255);
      var0.addVertex(-1.0F, -1.0F, 0.0F).setColor(var7, 0, 0, 255);
      var0.addVertex(1.0F, 1.0F, 0.0F).setColor(var7, 0, 0, 255);
      var0.addVertex(-1.0F, 1.0F, 0.0F).setColor(var7, 0, 0, 255);
   }

   static void sphere(VertexConsumer var0, Pose var1, Camera var2, Vec3 var3, double var4, float var6) {
      Vec3 var7 = var2.getPosition().subtract(var3);
      Vector3f var8 = var2.getLeftVector();
      Vector3f var9 = var2.getUpVector();
      Vec3 var10 = new Vec3(-var8.x, -var8.y, -var8.z);
      Vec3 var11 = new Vec3(var9.x, var9.y, var9.z);
      boolean var12 = var7.lengthSqr() < var4 * var4;

      for (int var13 = 0; var13 < 14; var13++) {
         for (int var14 = 0; var14 < 44; var14++) {
            Vec3 var15 = SPHERE[var13][var14];
            Vec3 var16 = SPHERE[var13 + 1][var14];
            Vec3 var17 = SPHERE[var13 + 1][var14 + 1];
            Vec3 var18 = SPHERE[var13][var14 + 1];
            spherePoint(var0, var1, var3, var7, var10, var11, var15, var4, var6);
            spherePoint(var0, var1, var3, var7, var10, var11, var12 ? var17 : var16, var4, var6);
            spherePoint(var0, var1, var3, var7, var10, var11, var12 ? var16 : var17, var4, var6);
            spherePoint(var0, var1, var3, var7, var10, var11, var15, var4, var6);
            spherePoint(var0, var1, var3, var7, var10, var11, var12 ? var18 : var17, var4, var6);
            spherePoint(var0, var1, var3, var7, var10, var11, var12 ? var17 : var18, var4, var6);
         }
      }
   }

   private static void spherePoint(VertexConsumer var0, Pose var1, Vec3 var2, Vec3 var3, Vec3 var4, Vec3 var5, Vec3 var6, double var7, float var9) {
      Vec3 var10 = var6.scale(var7);
      Vec3 var11 = var2.add(var10);
      float var12 = (float)Math.abs(var6.dot(var3.subtract(var10).normalize()));
      var0.addVertex(var1, (float)var11.x, (float)var11.y, (float)var11.z)
         .setColor((float)(0.5 + var6.dot(var4) * 0.5), (float)(0.5 + var6.dot(var5) * 0.5), var12, Math.min(1.0F, var9));
   }

   static void portal(VertexConsumer var0, Pose var1, Vec3 var2, Vec3 var3, float var4, float var5) {
      Vec3 var6 = new Vec3(var3.z, 0.0, -var3.x);
      double var7 = var4 * 1.02;
      double var9 = var4 * 1.2;
      byte var11 = 72;

      for (int var12 = 0; var12 < var11; var12++) {
         double var13 = var12 * 2 * Math.PI / var11;
         double var15 = (var12 + 1) * 2 * Math.PI / var11;
         float var17 = 0.5F + 0.5F * (float)Math.sin(var13 * 13.0 + var5 * 12.0F);
         Vec3 var18 = oval(var2, var6, var7, var9, var13);
         Vec3 var19 = oval(var2, var6, var7, var9, var15);
         TrainMesh.triangle(var0, var1, var2, var18, var19, 658728, 221);
         band(var0, var1, var2, var6, var7, var9, var13, var15, 1.0, 1.058, 9219839, 217);
         band(var0, var1, var2, var6, var7, var9, var13, var15, 1.065, 1.13, 6639853, 88 + (int)(var17 * 71.0F));
         band(var0, var1, var2, var6, var7, var9, var13, var15, 0.918, 0.961, 4019109, 135);
         if (var12 % 5 < 2) {
            band(var0, var1, var2, var6, var7, var9, var13 + var5 * 0.9, var15 + var5 * 0.9, 1.15, 1.23, 13221371, 165);
         }
      }
   }

   static void sigil(VertexConsumer var0, Pose var1, GroundMark var2, Vec3 var3, double var4, double var6) {
      for (int var8 = 0; var8 < 112; var8++) {
         double var9 = (Math.PI * 2) * var8 / 112.0 + var6;
         double var11 = var9 + 0.05609986881410345;
         int var13 = var8 % 14;
         if (var13 < 11) {
            groundBand(var0, var1, var2, var3, var4, var9, var11, 0.94, 0.983, 16763532, 238);
         }

         if (var13 >= 4 && var13 < 12) {
            groundBand(var0, var1, var2, var3, var4, var9, var11, 0.8, 0.829, 15043410, 217);
         }

         if (var13 == 5 || var13 == 8) {
            groundBand(var0, var1, var2, var3, var4, var9, var11, 0.8, 0.94, 15964259, 214);
         }

         if (var8 % 9 < 4) {
            groundBand(var0, var1, var2, var3, var4, -var11 + 2.0 * var6, -var9 + 2.0 * var6, 0.68, 0.708, 15706995, 196);
         }

         if (var8 % 14 == 1) {
            groundBand(var0, var1, var2, var3, var4, var9, var11, 1.03, 1.15, 16769443, 235);
         }
      }
   }

   private static void groundBand(
      VertexConsumer var0, Pose var1, GroundMark var2, Vec3 var3, double var4, double var6, double var8, double var10, double var12, int var14, int var15
   ) {
      Vec3 var16 = groundPoint(var2, var3, var4 * var10, var6);
      Vec3 var17 = groundPoint(var2, var3, var4 * var10, var8);
      Vec3 var18 = groundPoint(var2, var3, var4 * var12, var8);
      Vec3 var19 = groundPoint(var2, var3, var4 * var12, var6);
      if (var16 != null && var17 != null && var18 != null && var19 != null) {
         double var20 = Math.min(Math.min(var16.y, var17.y), Math.min(var18.y, var19.y));
         double var22 = Math.max(Math.max(var16.y, var17.y), Math.max(var18.y, var19.y));
         if (var22 - var20 <= 0.18) {
            TrainMesh.quad(var0, var1, var16, var17, var18, var19, var14, var15);
         }
      }
   }

   private static Vec3 groundPoint(GroundMark var0, Vec3 var1, double var2, double var4) {
      return var0.at(var1.x + Math.cos(var4) * var2, var1.z + Math.sin(var4) * var2);
   }

   static void band(
      VertexConsumer var0,
      Pose var1,
      Vec3 var2,
      Vec3 var3,
      double var4,
      double var6,
      double var8,
      double var10,
      double var12,
      double var14,
      int var16,
      int var17
   ) {
      TrainMesh.quad(
         var0,
         var1,
         oval(var2, var3, var4 * var12, var6 * var12, var8),
         oval(var2, var3, var4 * var12, var6 * var12, var10),
         oval(var2, var3, var4 * var14, var6 * var14, var10),
         oval(var2, var3, var4 * var14, var6 * var14, var8),
         var16,
         var17
      );
   }

   static void beam(VertexConsumer var0, Pose var1, Vec3 var2, Vec3 var3, Vec3 var4, int var5, int var6) {
      TrainMesh.quad(var0, var1, var2.add(var4), var3.add(var4), var3.subtract(var4), var2.subtract(var4), var5, var6);
   }

   private static Vec3 oval(Vec3 var0, Vec3 var1, double var2, double var4, double var6) {
      return var0.add(var1.scale(Math.cos(var6) * var2)).add(0.0, Math.sin(var6) * var4, 0.0);
   }

   static {
      for (int var0 = 0; var0 <= 14; var0++) {
         for (int var1 = 0; var1 <= 44; var1++) {
            double var2 = (-Math.PI / 2) + var0 * Math.PI / 14.0;
            double var4 = var1 * 2 * Math.PI / 44.0;
            SPHERE[var0][var1] = new Vec3(Math.cos(var2) * Math.cos(var4), Math.sin(var2), Math.cos(var2) * Math.sin(var4));
         }
      }
   }
}
