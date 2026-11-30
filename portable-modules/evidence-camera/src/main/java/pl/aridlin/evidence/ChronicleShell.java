package pl.aridlin.evidence;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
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
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import org.joml.Vector3f;

final class ChronicleShell extends RenderType {
   private static final int READ_FRAMEBUFFER = 36008;
   private static final int DRAW_FRAMEBUFFER = 36009;
   private static final int COLOR_BUFFER_BIT = 16384;
   private static final int NEAREST = 9728;
   private static final Vec3 SUN = new Vec3(-0.39, 0.77, -0.51).normalize();
   private static final int RINGS = 24;
   private static final int SLICES = 48;
   private static final Vec3[][] NORMALS = new Vec3[25][49];
   private static ShaderInstance shader;
   private static ShaderInstance airShader;
   private static TextureTarget snapshot;
   static final RenderType LAYER = RenderType.create(
      "chronicle_shell",
      DefaultVertexFormat.POSITION_COLOR,
      Mode.TRIANGLES,
      65536,
      false,
      false,
      CompositeState.builder()
         .setShaderState(new ShaderStateShard(() -> shader))
         .setTransparencyState(NO_TRANSPARENCY)
         .setDepthTestState(LEQUAL_DEPTH_TEST)
         .setWriteMaskState(COLOR_WRITE)
         .setCullState(CULL)
         .createCompositeState(false)
   );
   static final RenderType FALLBACK = RenderType.create(
      "chronicle_shell_fallback", DefaultVertexFormat.POSITION_COLOR, Mode.TRIANGLES, 65536, false, false,
      CompositeState.builder().setShaderState(POSITION_COLOR_SHADER).setTransparencyState(TRANSLUCENT_TRANSPARENCY)
          .setDepthTestState(LEQUAL_DEPTH_TEST).setWriteMaskState(COLOR_WRITE).setCullState(CULL).createCompositeState(false)
   );
   static final RenderType AIR = RenderType.create(
      "chronicle_air",
      DefaultVertexFormat.POSITION_COLOR,
      Mode.TRIANGLES,
      65536,
      false,
      false,
      CompositeState.builder()
         .setShaderState(new ShaderStateShard(() -> airShader))
         .setTransparencyState(NO_TRANSPARENCY)
         .setDepthTestState(LEQUAL_DEPTH_TEST)
         .setWriteMaskState(COLOR_WRITE)
         .setCullState(CULL)
         .createCompositeState(false)
   );

   private ChronicleShell(String var1, VertexFormat var2, Mode var3, int var4, boolean var5, boolean var6, Runnable var7, Runnable var8) {
      super(var1, var2, var3, var4, var5, var6, var7, var8);
   }

   static void register(RegisterShadersEvent var0) {
      try {
         var0.registerShader(
            new ShaderInstance(var0.getResourceProvider(), EvidenceCamera.id("chronicle_shell"), DefaultVertexFormat.POSITION_COLOR), var0x -> shader = var0x
         );
         var0.registerShader(
            new ShaderInstance(var0.getResourceProvider(), EvidenceCamera.id("chronicle_air"), DefaultVertexFormat.POSITION_COLOR), var0x -> airShader = var0x
         );
      } catch (IOException var2) {
         throw new UncheckedIOException("Could not load Chronicle shell shader", var2);
      }
   }

   static boolean copyScene(Minecraft var0) {
      if (shader == null) {
         return false;
      } else {
         RenderTarget var1 = var0.getMainRenderTarget();
         int var2 = var1.width;
         int var3 = var1.height;
         if (var2 >= 1 && var3 >= 1 && var1.frameBufferId >= 0
            && GlStateManager._getInteger(36006) == var1.frameBufferId) {
            int readFramebuffer = GlStateManager._getInteger(36010);
            if (snapshot == null) {
               snapshot = new TextureTarget(var2, var3, false, Minecraft.ON_OSX);
               snapshot.setFilterMode(9729);
            } else if (snapshot.width != var2 || snapshot.height != var3) {
               snapshot.resize(var2, var3, Minecraft.ON_OSX);
               snapshot.setFilterMode(9729);
            }

            GlStateManager._glBindFramebuffer(36008, var1.frameBufferId);
            GlStateManager._glBindFramebuffer(36009, snapshot.frameBufferId);
            GlStateManager._glBlitFrameBuffer(0, 0, var2, var3, 0, 0, var2, var3, 16384, 9728);
            var1.bindWrite(true);
            GlStateManager._glBindFramebuffer(READ_FRAMEBUFFER, readFramebuffer);
            shader.setSampler("SceneColor", snapshot.getColorTextureId());
            if (airShader != null) {
               airShader.setSampler("SceneColor", snapshot.getColorTextureId());
            }

            shader.setSampler("PressAtlas", var0.getTextureManager().getTexture(EvidenceCamera.id("textures/effects/press_atlas.png")).getId());
            return true;
         } else {
            return false;
         }
      }
   }

   static void draw(VertexConsumer var0, Pose var1, Vec3 var2, Vec3 var3, double var4, float var6, float var7, double var8, boolean refraction) {
      Vec3 var10 = var2.subtract(var3);
      boolean var11 = var10.lengthSqr() < var4 * var4;

      for (int var12 = 0; var12 < 24; var12++) {
         for (int var13 = 0; var13 < 48; var13++) {
            Vec3 var14 = NORMALS[var12][var13];
            Vec3 var15 = NORMALS[var12 + 1][var13];
            Vec3 var16 = NORMALS[var12 + 1][var13 + 1];
            Vec3 var17 = NORMALS[var12][var13 + 1];
            vertex(var0, var1, var3, var10, var4, var14, var6, var7, var8, refraction);
            vertex(var0, var1, var3, var10, var4, var11 ? var16 : var15, var6, var7, var8, refraction);
            vertex(var0, var1, var3, var10, var4, var11 ? var15 : var16, var6, var7, var8, refraction);
            vertex(var0, var1, var3, var10, var4, var14, var6, var7, var8, refraction);
            vertex(var0, var1, var3, var10, var4, var11 ? var17 : var16, var6, var7, var8, refraction);
            vertex(var0, var1, var3, var10, var4, var11 ? var16 : var17, var6, var7, var8, refraction);
         }
      }
   }

   static void drawFork(VertexConsumer out, Pose pose, Vec3 eye, Vec3 center, double radius, boolean dome, float pulse, boolean refraction) {
      Vec3 offset = eye.subtract(center);
      boolean inside = offset.lengthSqr() < radius * radius && (!dome || offset.y >= 0);
      for (int row = dome ? 12 : 0; row < 24; row++) {
         for (int column = 0; column < 48; column++) {
            Vec3 a = NORMALS[row][column], b = NORMALS[row + 1][column];
            Vec3 c = NORMALS[row + 1][column + 1], d = NORMALS[row][column + 1];
            forkVertex(out,pose,center,radius,a,pulse, refraction);
            forkVertex(out,pose,center,radius,inside ? c : b,pulse, refraction);
            forkVertex(out,pose,center,radius,inside ? b : c,pulse, refraction);
            forkVertex(out,pose,center,radius,a,pulse, refraction);
            forkVertex(out,pose,center,radius,inside ? d : c,pulse, refraction);
            forkVertex(out,pose,center,radius,inside ? c : d,pulse, refraction);
         }
      }
      if (dome) {
         boolean above = eye.y >= center.y;
         for (int i = 0; i < 48; i++) {
            Vec3 a = NORMALS[12][i], b = NORMALS[12][i + 1];
            forkVertex(out,pose,center,radius,Vec3.ZERO,pulse,.75f, refraction);
            forkVertex(out,pose,center,radius,above ? b : a,pulse,.75f, refraction);
            forkVertex(out,pose,center,radius,above ? a : b,pulse,.75f, refraction);
         }
      }
   }

   private static void forkVertex(VertexConsumer out, Pose pose, Vec3 center, double radius, Vec3 axis, float pulse, boolean refraction) {
      forkVertex(out, pose, center, radius, axis, pulse, 1f, refraction);
   }

   private static void forkVertex(VertexConsumer out, Pose pose, Vec3 center, double radius, Vec3 axis, float pulse, float surface, boolean refraction) {
      Vec3 point = center.add(axis.scale(radius));
      float pattern = surface < 1f ? .2f : Math.abs(axis.y) < .14 ? .4f : axis.x * axis.y > 0 ? .6f : .8f;
      var vertex = out.addVertex(pose, (float)point.x, (float)point.y, (float)point.z);
      if (refraction) vertex.setColor(pattern, pulse * .66f, surface, 0f);
      else vertex.setColor(surface < 1 ? .56f : .22f, .88f, .30f, .18f + pulse * .3f);
   }

   static void drawAir(VertexConsumer var0, Pose var1, Camera var2, Vec3 var3, double var4, float var6) {
      Vec3 var7 = var2.getPosition().subtract(var3);
      Vector3f var8 = var2.getUpVector();
      Vector3f var9 = var2.getLeftVector();
      Vec3 var10 = new Vec3(var8.x, var8.y, var8.z);
      Vec3 var11 = new Vec3(-var9.x, -var9.y, -var9.z);
      boolean var12 = var7.lengthSqr() < var4 * var4;

      for (byte var13 = 0; var13 < 24; var13 += 2) {
         for (byte var14 = 0; var14 < 48; var14 += 2) {
            Vec3 var15 = NORMALS[var13][var14];
            Vec3 var16 = NORMALS[var13 + 2][var14];
            Vec3 var17 = NORMALS[var13 + 2][var14 + 2];
            Vec3 var18 = NORMALS[var13][var14 + 2];
            airVertex(var0, var1, var3, var7, var11, var10, var15, var4, var6);
            airVertex(var0, var1, var3, var7, var11, var10, var12 ? var17 : var16, var4, var6);
            airVertex(var0, var1, var3, var7, var11, var10, var12 ? var16 : var17, var4, var6);
            airVertex(var0, var1, var3, var7, var11, var10, var15, var4, var6);
            airVertex(var0, var1, var3, var7, var11, var10, var12 ? var18 : var17, var4, var6);
            airVertex(var0, var1, var3, var7, var11, var10, var12 ? var17 : var18, var4, var6);
         }
      }
   }

   private static void airVertex(VertexConsumer var0, Pose var1, Vec3 var2, Vec3 var3, Vec3 var4, Vec3 var5, Vec3 var6, double var7, float var9) {
      Vec3 var10 = var6.scale(var7);
      float var11 = (float)Math.abs(var6.dot(var3.subtract(var10).normalize()));
      var0.addVertex(var1, (float)(var2.x + var10.x), (float)(var2.y + var10.y), (float)(var2.z + var10.z))
         .setColor((float)(0.5 + var6.dot(var4) * 0.5), (float)(0.5 + var6.dot(var5) * 0.5), var11, var9);
   }

   private static void vertex(VertexConsumer var0, Pose var1, Vec3 var2, Vec3 var3, double var4, Vec3 var6, float var7, float var8, double var9, boolean refraction) {
      Vec3 var11 = var3.subtract(var6.scale(var4)).normalize();
      float var12 = (float)Math.pow(1.0 - Math.abs(var6.dot(var11)), 2.7);
      Vec3 var13 = SUN.add(var11).normalize();
      float var14 = (float)Math.pow(Math.max(0.0, var6.dot(var13)), 27.0);
      float var15 = (float)Math.pow(Math.max(0.0, Math.sin(var6.x * 37.0 + var6.y * 26.0 + Math.sin(var6.z * 24.0) * 2.0)), 13.0);
      float var16 = (float)Math.pow(0.5 + 0.5 * Math.cos(var6.y * 34.0 + var6.x * 4.0 - var9 * 10.0), 15.0);
      float var17 = Math.abs((float)var6.y) > 0.72F ? 1.0F : (var6.x * var6.y >= 0.0 ? 3.0F : 4.0F);
      if (Math.abs(var6.y) < 0.16) {
         var17 = 2.0F;
      }

      float var18 = var8 > 0.5F
         ? Mth.clamp(0.18F * var12 + 0.79F * var14 + 0.38F * var15, 0.0F, 1.0F)
         : Mth.clamp(0.58F * var7 + 0.31F * var7 * var16, 0.0F, 1.0F);
      var vertex = var0.addVertex(var1, (float)(var2.x + var6.x * var4),
         (float)(var2.y + var6.y * var4), (float)(var2.z + var6.z * var4));
      if (refraction) vertex.setColor(var17 / 5.0F, var18, 0.0F, var8);
      else if (var8 > .5f) vertex.setColor(.58f, .82f, 1f, .22f + var12 * .34f);
      else vertex.setColor(1f, .38f + var17 * .045f, .10f, .19f + var12 * .32f + var18 * .12f);
   }

   static {
      for (int var0 = 0; var0 <= 24; var0++) {
         double var1 = (-Math.PI / 2) + var0 * Math.PI / 24.0;

         for (int var3 = 0; var3 <= 48; var3++) {
            double var4 = var3 * Math.PI * 2.0 / 48.0;
            NORMALS[var0][var3] = new Vec3(Math.cos(var1) * Math.cos(var4), Math.sin(var1), Math.cos(var1) * Math.sin(var4));
         }
      }
   }
}
