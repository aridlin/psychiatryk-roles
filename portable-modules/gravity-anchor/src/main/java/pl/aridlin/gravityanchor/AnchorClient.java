package pl.aridlin.gravityanchor;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack.Pose;
import com.mojang.math.Axis;
import java.util.List;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.MultiBufferSource.BufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider.Context;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent.Stage;
import net.neoforged.neoforge.client.event.ViewportEvent.ComputeCameraAngles;
import net.neoforged.neoforge.common.NeoForge;

final class AnchorClient {
   private static final RenderType BRIDGE = RenderType.debugQuads();
   private static final RenderType LINES = RenderType.lines();
   private static final int LINK = -12008468;
   private static final int LINK_HIGHLIGHT = -2557441;
   private static final int GUIDE = 945279231;
   private static final double FULL_CIRCLE = Math.PI * 2;
   private static long impactTime;
   private static float impactStrength;

   static void install(IEventBus var0) {
      var0.addListener((net.neoforged.neoforge.client.event.EntityRenderersEvent.RegisterRenderers var0x) -> var0x.registerEntityRenderer(GravityAnchor.BOLT.get(), AnchorClient.BoltRenderer::new));
      NeoForge.EVENT_BUS.addListener(AnchorClient::renderFields);
      NeoForge.EVENT_BUS.addListener(AnchorClient::shake);
   }

   static void rattle(Vec3 var0) {
      Camera var1 = Minecraft.getInstance().gameRenderer.getMainCamera();
      impactStrength = (float)Math.max(0.0, 1.0 - var0.distanceTo(var1.getPosition()) / 15.0);
      impactTime = System.nanoTime();
   }

   private static void shake(ComputeCameraAngles var0) {
      double var1 = (System.nanoTime() - impactTime) / 2.4E8;
      if (!(var1 >= 1.0)) {
         double var3 = impactStrength * (1.0 - var1) * (1.0 - var1);
         var0.setRoll(var0.getRoll() + (float)(1.3 * Math.sin(var1 * 18.0) * var3));
         var0.setPitch(var0.getPitch() + (float)(1.1 * Math.sin(var1 * 23.0) * var3));
         var0.setYaw(var0.getYaw() + (float)(0.55 * Math.sin(var1 * 15.0) * var3));
      }
   }

   private static void renderFields(RenderLevelStageEvent var0) {
      if (var0.getStage() == Stage.AFTER_PARTICLES) {
         Minecraft var1 = Minecraft.getInstance();
         if (var1.level != null && var1.player != null) {
            AnchorFields.Snapshot var2 = AnchorFields.snapshot(var1.level);
            if (!var2.domes().isEmpty() || !var2.links().isEmpty()) {
               BufferSource var3 = var1.renderBuffers().bufferSource();
               Vec3 var4 = var0.getCamera().getPosition();
               PoseStack var5 = var0.getPoseStack();
               var5.pushPose();

               try {
                  var5.translate(-var4.x, -var4.y, -var4.z);
                  Pose var6 = var5.last();
                  VertexConsumer var7 = var3.getBuffer(BRIDGE);

                  for (AnchorFields.Link var9 : var2.links()) {
                     if (var9.complete() && var9.bounds().inflate(56.0).contains(var4)) {
                        for (TunnelBridge.Tile var11 : var9.bridge().tiles()) {
                           if (var11.exposed(var1.level)) {
                              int var12 = var11.rail() ? -1435377665 : 1616100840;
                              bridgeVertex(var7, var6, var11.a(), var12);
                              bridgeVertex(var7, var6, var11.b(), var12);
                              bridgeVertex(var7, var6, var11.c(), var12);
                              bridgeVertex(var7, var6, var11.d(), var12);
                           }
                        }
                     }
                  }

                  var3.endBatch(BRIDGE);
                  VertexConsumer var16 = var3.getBuffer(LINES);
                  boolean var17 = var1.player.isHolding(GravityAnchor.LAUNCHER.get());
                  if (var17) {
                     for (AnchorFields.Dome var20 : var2.domes()) {
                        if (var4.distanceToSqr(var20.point().position()) <= 2304.0) {
                           drawDome(var16, var6, var20.point());
                        }
                     }
                  }

                  for (AnchorFields.Link var21 : var2.links()) {
                     if (!var21.curve().stream().noneMatch(var1x -> var4.distanceToSqr(var1x.position()) <= 3136.0)) {
                        drawLinks(var16, var6, var21.curve());
                        if (var17 && var21.complete()) {
                           drawTube(var16, var6, var21.curve());
                        }
                     }
                  }

                  var3.endBatch(LINES);
               } finally {
                  var5.popPose();
               }
            }
         }
      }
   }

   private static void bridgeVertex(VertexConsumer var0, Pose var1, Vec3 var2, int var3) {
      var0.addVertex(var1, (float)var2.x, (float)var2.y, (float)var2.z).setColor(var3);
   }

   private static void drawDome(VertexConsumer var0, Pose var1, AnchorFields.Point var2) {
      Vec3 var3 = var2.outward();
      Vec3 var4 = perpendicular(var3);
      Vec3 var5 = var3.cross(var4);
      double var6 = 8.0;
      ring(var0, var1, var2.position(), var4.scale(var6), var5.scale(var6), Math.PI * 2, 48, 945279231);

      for (int var8 = 0; var8 < 3; var8++) {
         double var9 = var8 * Math.PI / 3.0;
         Vec3 var11 = var4.scale(Math.cos(var9)).add(var5.scale(Math.sin(var9)));
         ring(var0, var1, var2.position(), var11.scale(var6), var3.scale(var6), Math.PI, 24, 945279231);
      }
   }

   private static void drawTube(VertexConsumer var0, Pose var1, List<AnchorFields.Point> var2) {
      Vec3 var3 = null;
      Vec3[] var4 = new Vec3[4];

      for (byte var5 = 0; var5 < var2.size(); var5 += 4) {
         Vec3 var6 = ((AnchorFields.Point)var2.get(var5)).position();
         Vec3 var7 = ((AnchorFields.Point)var2.get(Math.min(var2.size() - 1, var5 + 1)))
            .position()
            .subtract(((AnchorFields.Point)var2.get(Math.max(0, var5 - 1))).position())
            .normalize();
         if (var7.lengthSqr() != 0.0) {
            Vec3 var8 = var3 == null ? perpendicular(var7) : var3.subtract(var7.scale(var3.dot(var7))).normalize();
            if (var8.lengthSqr() == 0.0) {
               var8 = perpendicular(var7);
            }

            var3 = var8;
            Vec3 var9 = var7.cross(var8);
            double var10 = 3.5;
            if (var5 % 8 == 0) {
               ring(var0, var1, var6, var8.scale(var10), var9.scale(var10), Math.PI * 2, 32, 945279231);
            }

            Vec3[] var12 = new Vec3[]{
               var6.add(var8.scale(var10)), var6.add(var9.scale(var10)), var6.subtract(var8.scale(var10)), var6.subtract(var9.scale(var10))
            };

            for (int var13 = 0; var13 < var12.length; var13++) {
               if (var4[var13] != null) {
                  line(var0, var1, var4[var13], var12[var13], 945279231);
               }
            }

            var4 = var12;
         }
      }
   }

   private static void drawLinks(VertexConsumer var0, Pose var1, List<AnchorFields.Point> var2) {
      double var3 = 0.15;
      Vec3 var5 = null;
      int var6 = 0;

      for (int var7 = 1; var7 < var2.size(); var7++) {
         Vec3 var8 = ((AnchorFields.Point)var2.get(var7 - 1)).position();
         Vec3 var9 = ((AnchorFields.Point)var2.get(var7)).position().subtract(var8);
         double var10 = var9.length();
         if (!(var10 < 1.0E-6)) {
            Vec3 var12 = var9.scale(1.0 / var10);
            Vec3 var13 = var5 == null ? perpendicular(var12) : var5.subtract(var12.scale(var5.dot(var12))).normalize();
            if (var13.lengthSqr() == 0.0) {
               var13 = perpendicular(var12);
            }

            for (var5 = var13; var3 <= var10; var3 += 0.32) {
               Vec3 var14 = var8.add(var12.scale(var3));
               Vec3 var15 = (var6 % 2 == 0 ? var13 : var12.cross(var13)).scale(0.09);
               ring(var0, var1, var14, var12.scale(0.215), var15, Math.PI * 2, 10, -12008468);
               ring(var0, var1, var14, var12.scale(0.175), var15.scale(0.72), Math.PI * 2, 8, -2557441);
               var6++;
            }

            var3 -= var10;
         }
      }
   }

   private static Vec3 perpendicular(Vec3 var0) {
      return var0.cross(Math.abs(var0.y) > 0.85 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 1.0, 0.0)).normalize();
   }

   private static void ring(VertexConsumer var0, Pose var1, Vec3 var2, Vec3 var3, Vec3 var4, double var5, int var7, int var8) {
      Vec3 var9 = var2.add(var3);

      for (int var10 = 1; var10 <= var7; var10++) {
         double var11 = var10 * var5 / var7;
         Vec3 var13 = var2.add(var3.scale(Math.cos(var11))).add(var4.scale(Math.sin(var11)));
         line(var0, var1, var9, var13, var8);
         var9 = var13;
      }
   }

   private static void line(VertexConsumer var0, Pose var1, Vec3 var2, Vec3 var3, int var4) {
      Vec3 var5 = var3.subtract(var2).normalize();
      var0.addVertex(var1, (float)var2.x, (float)var2.y, (float)var2.z).setColor(var4).setNormal(var1, (float)var5.x, (float)var5.y, (float)var5.z);
      var0.addVertex(var1, (float)var3.x, (float)var3.y, (float)var3.z).setColor(var4).setNormal(var1, (float)var5.x, (float)var5.y, (float)var5.z);
   }

   private static final class BoltRenderer extends EntityRenderer<AnchorBolt> {
      BoltRenderer(Context var1) {
         super(var1);
      }

      public void render(AnchorBolt var1, float var2, float var3, PoseStack var4, MultiBufferSource var5, int var6) {
         var4.pushPose();
         if (var1.latched()) {
            var4.mulPose(var1.face().getRotation());
            var4.translate(0.0, 0.105, 0.0);
         } else {
            var4.mulPose(Axis.YP.rotationDegrees(-var1.getYRot()));
            var4.mulPose(Axis.XP.rotationDegrees(var1.getXRot() - 90.0F));
         }

         var4.scale(0.58F, 0.58F, 0.58F);
         Minecraft.getInstance()
            .getItemRenderer()
            .renderStatic(
               new ItemStack((ItemLike)GravityAnchor.BOLT_MODEL.get()),
               ItemDisplayContext.FIXED,
               15728880,
               OverlayTexture.NO_OVERLAY,
               var4,
               var5,
               var1.level(),
               var1.getId()
            );
         var4.popPose();
         super.render(var1, var2, var3, var4, var5, var6);
      }

      public ResourceLocation getTextureLocation(AnchorBolt var1) {
         return ResourceLocation.withDefaultNamespace("textures/atlas/blocks.png");
      }
   }
}
