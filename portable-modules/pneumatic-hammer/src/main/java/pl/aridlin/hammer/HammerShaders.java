package pl.aridlin.hammer;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.shaders.Uniform;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.PoseStack.Pose;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.MultiBufferSource.BufferSource;
import net.minecraft.client.renderer.RenderStateShard.ShaderStateShard;
import net.minecraft.client.renderer.RenderType.CompositeState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent.Stage;
import org.joml.Vector3f;
import org.joml.Vector4f;

public final class HammerShaders extends RenderType {
   private static final int SLICES = 64;
   private static final int RINGS = 12;
   private static final int READ_FRAMEBUFFER = 36008;
   private static final int DRAW_FRAMEBUFFER = 36009;
   private static final int COLOR_BUFFER_BIT = 16384;
   private static final int NEAREST = 9728;
   private static final Vec3[][] NORMALS = new Vec3[13][65];
   private static final ArrayList<HammerShaders.Wave> WAVES = new ArrayList<>();
   private static final ArrayList<CardWake> CARD_WAKES = new ArrayList<>();
   private static final long CARD_WAKE_NS = 230_000_000L;
   private static ShaderInstance airShader;
   private static ShaderInstance inkShader;
   private static TextureTarget scene;
   private static long hitAt;
   private static Vec3 hitPoint;
   private static Vec3 rivetPoint;
   private static long rivetAt;
   private static final long TICK_NS = 50000000L;
   private static final long INK_FULL_NS = 40000000L;
   private static final long INK_TOTAL_NS = 68000000L;
   private static long inkStart;
   private static long inkDuration = 100_000_000L;
   static boolean inkDrawn;
   private static final RenderType AIR = create(
      "pneumatic_air",
      DefaultVertexFormat.POSITION_COLOR,
      Mode.TRIANGLES,
      65536,
      false,
      false,
      CompositeState.builder()
         .setShaderState(new ShaderStateShard(() -> airShader))
         .setDepthTestState(LEQUAL_DEPTH_TEST)
         .setCullState(CULL)
         .setWriteMaskState(COLOR_WRITE)
         .createCompositeState(false)
   );
   private static final RenderType INK = create(
      "pneumatic_ink",
      DefaultVertexFormat.POSITION_COLOR,
      Mode.TRIANGLES,
      512,
      false,
      false,
      CompositeState.builder()
         .setShaderState(new ShaderStateShard(() -> inkShader))
         .setDepthTestState(NO_DEPTH_TEST)
         .setCullState(NO_CULL)
         .setWriteMaskState(COLOR_WRITE)
         .createCompositeState(false)
   );

   private HammerShaders(String var1, VertexFormat var2, Mode var3, int var4, boolean var5, boolean var6, Runnable var7, Runnable var8) {
      super(var1, var2, var3, var4, var5, var6, var7, var8);
   }

   static void register(RegisterShadersEvent var0) {
      try {
         var0.registerShader(
            new ShaderInstance(var0.getResourceProvider(), HammerMod.id("air"), DefaultVertexFormat.POSITION_COLOR), var0x -> airShader = var0x
         );
         var0.registerShader(
            new ShaderInstance(var0.getResourceProvider(), HammerMod.id("ink"), DefaultVertexFormat.POSITION_COLOR), var0x -> inkShader = var0x
         );
      } catch (IOException var2) {
         throw new UncheckedIOException("Could not load pneumatic hammer shaders", var2);
      }
   }

   static final long HIT_STOP_NS = HammerCombat.HIT_STOP * 50_000_000L;
   private static final long WAVE_NS = 520_000_000L;

   static void wave(Vec3 contact, long impactAt, boolean entityImpact) {
      if (WAVES.size() >= 12) WAVES.removeFirst();
      WAVES.add(new Wave(contact, impactAt + HIT_STOP_NS, entityImpact ? 8.0 : 12.0, 1.65f, .15));
   }

   static void cardTrail(Vec3 start, Vec3 end, long now) {
      if (CARD_WAKES.size() >= 8) CARD_WAKES.removeFirst();
      CARD_WAKES.add(new CardWake(start, end, now));
   }

   static void hit(Vec3 contact, long impactAt) {
      inkDuration = HIT_STOP_NS;
      hitPoint = contact;
      hitAt = impactAt;
      inkStart = 0L;
   }

   static void rivet(Vec3 contact, long impactAt) {
      rivetPoint = contact;
      rivetAt = impactAt;
   }

   static void rivetFinish(Vec3 contact, long impactAt) {
      hit(contact,impactAt);
      inkDuration = 200_000_000L;
   }

   static void pipeAccent(Vec3 contact, long impactAt) {
      hit(contact, impactAt);
      inkDuration = 49_000_000L;
   }

   static void scooter(Vec3 contact, long impactAt) {
      hit(contact, impactAt);
      inkDuration = 85_000_000L;
   }

   static void winchLatch(Vec3 contact, long impactAt) {
      hit(contact, impactAt);
      inkDuration = 90_000_000L;
   }

   static void mace(Vec3 contact, long now, float damage, boolean attacker) {
      double scale = Math.clamp((damage - 9) / 36, 0, 1);
      long hold = Math.round(55 + scale * 55) * 1_000_000L;
      if (WAVES.size() >= 12) WAVES.removeFirst();
      WAVES.add(new Wave(contact, now + hold, 4.5 + 10.5 * scale, (float)(.72 + scale * .9), .033));
      if (attacker) { hit(contact, now); inkDuration = hold; }
   }

   public static void forkImpact(Vec3 contact, boolean participant) {
      long now = System.nanoTime();
      if (WAVES.size() >= 12) WAVES.removeFirst();
      WAVES.add(new Wave(contact, now + HIT_STOP_NS, 8.5, 1.2f, .10));
      if (participant) hit(contact, now);
   }

   static void clear() {
      hitAt = 0L;
      inkStart = 0L;
      inkDrawn = false;
      rivetPoint = null;
      WAVES.clear();
      CARD_WAKES.clear();
   }

   static void render(RenderLevelStageEvent event) {
      if (event.getStage() != Stage.AFTER_PARTICLES) return;
      inkDrawn = false;
      long now = System.nanoTime();
      if (hitAt != 0L && (inkStart == 0L ? now - hitAt > 250_000_000L : now - inkStart >= inkDuration)) hitAt = 0L;
      WAVES.removeIf(wave -> now - wave.start() >= WAVE_NS);
      CARD_WAKES.removeIf(wake -> now - wake.startAt() >= CARD_WAKE_NS);
      if (rivetPoint != null) {
         Vec3 contact = rivetPoint;
         rivetPoint = null;
         if (hitAt == 0L && now - rivetAt < 230_000_000L && snapshot(Minecraft.getInstance(), true)) {
            projectHit(event, contact);
            var buffer = Minecraft.getInstance().renderBuffers().bufferSource();
            inkDrawn = true;
            drawInk(buffer.getBuffer(INK), 2);
            buffer.endBatch(INK);
            return;
         }
      }
      if (hitAt == 0L && CARD_WAKES.isEmpty() && WAVES.stream().noneMatch(wave -> now >= wave.start())) return;

      Minecraft minecraft = Minecraft.getInstance();
      BufferSource buffers = minecraft.renderBuffers().bufferSource();
      if (hitAt != 0L) {
         boolean firstFrame = inkStart == 0L;
         if (!snapshot(minecraft, firstFrame)) return;
         if (firstFrame) {
            inkStart = now;
            projectHit(event, hitPoint);
         }
         long age = now - inkStart;
         inkDrawn = true;
         drawInk(buffers.getBuffer(INK), age < inkDuration * .19 ? 3 : age < inkDuration * .65 ? 2 : 1);
         buffers.endBatch(INK);
         return;
      }

      if (!snapshot(minecraft, true)) return;
      PoseStack poses = event.getPoseStack();
      Camera camera = event.getCamera();
      Vec3 eye = camera.getPosition();
      poses.pushPose();
      try {
         poses.translate(-eye.x, -eye.y, -eye.z);
         for (Wave wave : WAVES) {
            if (now < wave.start()) continue;
            double age = (now - wave.start()) / (double) WAVE_NS;
            double radius = .30 + wave.reach() * (1 - Math.pow(1 - age, 1.4));
            float strength = (float) (wave.strength() * Math.pow(1 - age, .75));
            drawWave(buffers.getBuffer(AIR), poses.last(), camera, wave.center(), radius, strength, wave.verticalScale());
         }
         for (CardWake wake : CARD_WAKES) {
            drawCardWake(buffers.getBuffer(AIR), poses.last(), camera, wake, (now - wake.startAt()) / (double)CARD_WAKE_NS);
         }
         buffers.endBatch(AIR);
      } finally {
         poses.popPose();
      }
   }

   private static void projectHit(RenderLevelStageEvent var0, Vec3 var1) {
      Vec3 var2 = var1.subtract(var0.getCamera().getPosition());
      Vector4f var3 = new Vector4f((float)var2.x, (float)var2.y, (float)var2.z, 1.0F);
      var0.getModelViewMatrix().transform(var3);
      var0.getProjectionMatrix().transform(var3);
      Uniform var4 = inkShader.getUniform("HitFocus");
      if (var3.w > 0.001F) {
         var4.set(0.5F + 0.5F * var3.x / var3.w, 0.5F + 0.5F * var3.y / var3.w, 1.0F);
      } else {
         var4.set(0.0F, 0.0F, 0.0F);
      }
   }

   private static boolean snapshot(Minecraft var0, boolean capture) {
      if (airShader != null && inkShader != null) {
         RenderTarget var1 = var0.getMainRenderTarget();
         if (var1.frameBufferId >= 0 && var1.width >= 1 && var1.height >= 1) {
            capture |= scene == null || scene.width != var1.width || scene.height != var1.height;
            if (scene == null) {
               scene = new TextureTarget(var1.width, var1.height, false, Minecraft.ON_OSX);
               scene.setFilterMode(9729);
            } else if (scene.width != var1.width || scene.height != var1.height) {
               scene.resize(var1.width, var1.height, Minecraft.ON_OSX);
               scene.setFilterMode(9729);
            }

            if (capture) {
               GlStateManager._glBindFramebuffer(36008, var1.frameBufferId);
               GlStateManager._glBindFramebuffer(36009, scene.frameBufferId);
               GlStateManager._glBlitFrameBuffer(0, 0, var1.width, var1.height, 0, 0, scene.width, scene.height, 16384, 9728);
               var1.bindWrite(false);
            }
            airShader.setSampler("SceneColor", scene.getColorTextureId());
            inkShader.setSampler("SceneColor", scene.getColorTextureId());
            return true;
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   private static void drawInk(VertexConsumer var0, int var1) {
      int var2 = var1 == 3 ? 0 : (var1 == 2 ? 255 : 128);
      var0.addVertex(-1.0F, -1.0F, 0.0F).setColor(var2, 0, 0, 255);
      var0.addVertex(1.0F, -1.0F, 0.0F).setColor(var2, 0, 0, 255);
      var0.addVertex(1.0F, 1.0F, 0.0F).setColor(var2, 0, 0, 255);
      var0.addVertex(-1.0F, -1.0F, 0.0F).setColor(var2, 0, 0, 255);
      var0.addVertex(1.0F, 1.0F, 0.0F).setColor(var2, 0, 0, 255);
      var0.addVertex(-1.0F, 1.0F, 0.0F).setColor(var2, 0, 0, 255);
   }

   private static void drawCardWake(VertexConsumer out, Pose pose, Camera camera, CardWake wake, double age) {
      Vec3 forward = wake.end().subtract(wake.start()).normalize();
      Vec3 view = camera.getPosition().subtract(wake.start().lerp(wake.end(), .5));
      Vec3 side = forward.cross(view).normalize();
      if (side.lengthSqr() < 1e-6) return;
      var left = camera.getLeftVector();
      var up = camera.getUpVector();
      float red = (float)(-(side.x * left.x + side.y * left.y + side.z * left.z) * .5);
      float green = (float)((side.x * up.x + side.y * up.y + side.z * up.z) * .5);
      float strength = (float)Math.pow(1 - age, .75);
      Vec3 startWidth = side.scale(.12 + age * .38);
      Vec3 endWidth = side.scale(.28 + age * .62);
      Vec3 start = wake.start();
      Vec3 end = wake.end();
      Vec3 startRim = startWidth.scale(.58);
      Vec3 endRim = endWidth.scale(.58);
      wakeStrip(out, pose, start.subtract(startWidth), end.subtract(endWidth),
         start.subtract(startRim), end.subtract(endRim), -red, -green, 0, 0, 0, strength);
      wakeStrip(out, pose, start.subtract(startRim), end.subtract(endRim),
         start, end, -red, -green, 0, 1, strength, strength);
      wakeStrip(out, pose, start, end, start.add(startRim), end.add(endRim),
         red, green, 1, 0, strength, strength);
      wakeStrip(out, pose, start.add(startRim), end.add(endRim), start.add(startWidth), end.add(endWidth),
         red, green, 0, 0, strength, 0);
   }

   private static void wakeStrip(VertexConsumer out, Pose pose, Vec3 startLeft, Vec3 endLeft, Vec3 startRight, Vec3 endRight,
                                 float red, float green, int leftRim, int rightRim, float leftStrength, float rightStrength) {
      wakeVertex(out, pose, startLeft, red, green, leftRim, leftStrength);
      wakeVertex(out, pose, startRight, red, green, rightRim, rightStrength);
      wakeVertex(out, pose, endLeft, red, green, leftRim, leftStrength);
      wakeVertex(out, pose, endLeft, red, green, leftRim, leftStrength);
      wakeVertex(out, pose, startRight, red, green, rightRim, rightStrength);
      wakeVertex(out, pose, endRight, red, green, rightRim, rightStrength);
   }

   private static void wakeVertex(VertexConsumer out, Pose pose, Vec3 point, float red, float green, int rim, float strength) {
      out.addVertex(pose, (float)point.x, (float)point.y, (float)point.z).setColor(.5F + red, .5F + green, rim, strength);
   }

   private static void drawWave(VertexConsumer var0, Pose var1, Camera var2, Vec3 var3, double var4, float var6, double verticalScale) {
      Vec3 var7 = var2.getPosition().subtract(var3);
      double var8 = .16 + var4 * verticalScale;
      boolean var10 = new Vec3(var7.x / var4, var7.y / var8, var7.z / var4).lengthSqr() < 1.0;
      Vector3f var11 = var2.getLeftVector();
      Vector3f var12 = var2.getUpVector();
      Vec3 var13 = new Vec3(-var11.x, -var11.y, -var11.z);
      Vec3 var14 = new Vec3(var12.x, var12.y, var12.z);

      for (int var15 = 0; var15 < 12; var15++) {
         for (int var16 = 0; var16 < 64; var16++) {
            Vec3 var17 = NORMALS[var15][var16];
            Vec3 var18 = NORMALS[var15 + 1][var16];
            Vec3 var19 = NORMALS[var15 + 1][var16 + 1];
            Vec3 var20 = NORMALS[var15][var16 + 1];
            vertex(var0, var1, var3, var7, var13, var14, var17, var4, var8, var6);
            vertex(var0, var1, var3, var7, var13, var14, var10 ? var19 : var18, var4, var8, var6);
            vertex(var0, var1, var3, var7, var13, var14, var10 ? var18 : var19, var4, var8, var6);
            vertex(var0, var1, var3, var7, var13, var14, var17, var4, var8, var6);
            vertex(var0, var1, var3, var7, var13, var14, var10 ? var20 : var19, var4, var8, var6);
            vertex(var0, var1, var3, var7, var13, var14, var10 ? var19 : var20, var4, var8, var6);
         }
      }
   }

   private static void vertex(VertexConsumer var0, Pose var1, Vec3 var2, Vec3 var3, Vec3 var4, Vec3 var5, Vec3 var6, double var7, double var9, float var11) {
      Vec3 var12 = new Vec3(var6.x * var7, var6.y * var9, var6.z * var7);
      Vec3 var13 = new Vec3(var6.x, var6.y * 0.5, var6.z).normalize();
      float var14 = (float)Math.abs(var13.dot(var3.subtract(var12).normalize()));
      var0.addVertex(var1, (float)(var2.x + var12.x), (float)(var2.y + var12.y), (float)(var2.z + var12.z))
         .setColor((float)(0.5 + var13.dot(var4) * 0.5), (float)(0.5 + var13.dot(var5) * 0.5), var14, Math.min(1.0F, var11));
   }

   static {
      for (int var0 = 0; var0 <= 12; var0++) {
         double var1 = (-Math.PI / 2) + var0 * Math.PI / 12.0;

         for (int var3 = 0; var3 <= 64; var3++) {
            double var4 = (Math.PI * 2) * var3 / 64.0;
            NORMALS[var0][var3] = new Vec3(Math.cos(var1) * Math.cos(var4), Math.sin(var1), Math.cos(var1) * Math.sin(var4));
         }
      }
   }

   private record Wave(Vec3 center, long start, double reach, float strength, double verticalScale) {
   }

   private record CardWake(Vec3 start, Vec3 end, long startAt) {}
}
