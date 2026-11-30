package pl.aridlin.evidence;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack.Pose;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.MultiBufferSource.BufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider.Context;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent.Post;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent.Stage;
import net.neoforged.neoforge.client.event.ViewportEvent.ComputeCameraAngles;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Vector3f;

public final class CameraClient {
   private static final int INK = -15132651;
   private static final int PAPER = -725542;
   private static final int ORANGE = -1153732;
   private static final int RUST = -7063517;
   private static final int[] PHASES = new int[]{0, 4, 2, 6, 1, 5, 3, 7};
   private static final long SECOND = 1000000000L;
   private static final long TAKE = 15000000000L;
   private static final long DECISION = 12000000000L;
   private static final Map<UUID, Long> RELEASES = new HashMap<>();
   private static final ArrayList<CameraClient.Wave> WAVES = new ArrayList<>();
   private static final Map<UUID, CameraClient.Dome> DOMES = new HashMap<>();
   private static final Map<UUID, CameraClient.Mount> MOUNTS = new HashMap<>();
   private static final double TURN = Math.PI * 2;
   private static long shockStart;
   private static float shockStrength;
   private static boolean frozen;
   private static boolean openingKick;
   private static long replayStarted;
   private static boolean reverseReplay;
   private static boolean exitHeld;
   private static ClientLevel effectsLevel;
   private static CameraType previousCamera;
   private static final float MOUNT_SCALE = 0.75F;
   private static CameraPackets.VotePrompt vote;
   private static long voteUntil;
   private static int voteNo;
   private static ClientPacketListener voteConnection;

   static void mount(CameraPackets.MountImpact var0) {
      Minecraft var1 = Minecraft.getInstance();
      if (var1.level != null && var1.player != null) {
         resetDimensionEffects(var1);
         Direction var2 = var0.face();
         double var3 = var2.getAxis().isVertical() ? 0.25 : 0.1875;
         Vec3 var5 = var0.contact().relative(var2, var3 * 0.75 + 0.002);
         MOUNTS.put(var0.owner(), new CameraClient.Mount(var5, var2, var0.yaw(), System.nanoTime() + 15000000000L, false));
         if (!var0.enchanted()) {
            sound("impact", var0.contact(), 0.7F, 1.08F);
         }
      }
   }

   static void poseMount(PoseStack var0, CameraClient.Mount var1) {
      var0.translate(var1.point.x, var1.point.y, var1.point.z);
      var0.mulPose(Axis.YP.rotationDegrees(180.0F - var1.yaw));
      if (var1.face == Direction.DOWN) {
         var0.mulPose(Axis.ZP.rotationDegrees(180.0F));
      }

      var0.scale(0.75F, 0.75F, 0.75F);
   }

   static void votePrompt(CameraPackets.VotePrompt var0) {
      if (var0.ticks() <= 0) {
         if (vote != null && vote.ballot().equals(var0.ballot())) {
            vote = null;
         }
      } else {
         vote = var0;
         voteNo = 0;
         voteConnection = Minecraft.getInstance().getConnection();
         voteUntil = System.nanoTime() + var0.ticks() * 50000000L;
      }
   }

   static void voteTally(CameraPackets.VoteTally var0) {
      if (vote != null && vote.ballot().equals(var0.ballot())) {
         voteNo = var0.no();
      }
   }

   private static boolean voting(Minecraft var0) {
      return vote != null && var0.level != null && voteConnection == var0.getConnection() && System.nanoTime() < voteUntil;
   }

   public static boolean voteKey(int var0) {
      if (!voting(Minecraft.getInstance())) {
         return false;
      } else {
         byte var1 = switch (var0) {
            case 290 -> 0;
            case 291 -> 1;
            default -> -1;
         };
         if (var1 < 0) {
            return false;
         } else {
            PacketDistributor.sendToServer(new CameraPackets.Vote(vote.ballot(), var1), new CustomPacketPayload[0]);
            vote = null;
            return true;
         }
      }
   }

   private static void drawVote(Minecraft var0, GuiGraphics var1) {
      byte var2 = 11;
      int var3 = Math.max(6, var1.guiHeight() / 2 - 63);
      int var4 = Math.min(191, var1.guiWidth() - 24);
      int var5 = var2 + var4;
      int var6 = var3 + 124;
      int var7 = -7229776;
      int var8 = -215930835;
      int var9 = -11377048;
      var1.fill(var2 + 3, var3 + 4, var5 + 3, var6 + 3, -2147022580);
      var1.fill(var2 + 4, var3, var5 - 4, var6, var7);
      var1.fill(var2, var3 + 4, var5, var6 - 4, var7);
      var1.fill(var2 + 5, var3 + 1, var5 - 5, var6 - 1, var8);
      var1.fill(var2 + 1, var3 + 5, var5 - 1, var6 - 5, var8);
      var1.fill(var2 + 2, var3 + 4, var5 - 2, var6 - 4, var8);
      var1.fill(var2 + 10, var3 + 9, var2 + 13, var3 + 12, -4858674);
      var1.drawString(var0.font, "Chronicle called a vote", var2 + 18, var3 + 7, -5323580, false);
      var1.drawString(var0.font, var0.font.plainSubstrByWidth("Give " + vote.operator() + " AIDS?", var4 - 22), var2 + 11, var3 + 24, -463656, false);
      var1.fill(var2 + 11, var3 + 38, var5 - 11, var3 + 39, var9);
      drawVoteOption(var0, var1, var2 + 11, var3 + 44, var4 - 22, "F1", !vote.swapped());
      drawVoteOption(var0, var1, var2 + 11, var3 + 64, var4 - 22, "F2", vote.swapped());
      var1.fill(var2 + 11, var3 + 85, var5 - 11, var3 + 86, var9);
      var1.drawString(var0.font, "Vote count", var2 + 11, var3 + 91, -5323580, false);
      drawVoteCount(var0, var1, var2 + 11, var3 + 103, true, 0);
      drawVoteCount(var0, var1, var2 + 52, var3 + 103, false, voteNo);
      int var10 = var4 - 22;
      int var11 = (int)(var10 * Math.max(0L, voteUntil - System.nanoTime()) / (vote.ticks() * 50000000L));
      var1.fill(var2 + 11, var6 - 3, var5 - 11, var6 - 2, var9);
      var1.fill(var2 + 11, var6 - 3, var2 + 11 + var11, var6 - 2, -4858674);
   }

   private static void drawVoteOption(Minecraft var0, GuiGraphics var1, int var2, int var3, int var4, String var5, boolean var6) {
      if (var6) {
         var1.fill(var2, var3, var2 + var4, var3 + 17, -12953761);
         var1.fill(var2, var3, var2 + 2, var3 + 17, -6896198);
      }

      String var7 = "Press " + var5 + " to vote " + (var6 ? "YES" : "NO");
      var1.drawString(var0.font, var7, var2 + 5, var3 + 5, var6 ? -528417 : -4602684, false);
   }

   private static void drawVoteCount(Minecraft var0, GuiGraphics var1, int var2, int var3, boolean var4, int var5) {
      int var6 = var4 ? -5910643 : -1270636;
      var1.fill(var2, var3, var2 + 14, var3 + 14, -15723239);

      for (int var7 = 0; var7 < 7; var7++) {
         int var8 = var2 + 4 + var7;
         if (var4) {
            int var9 = var3 + (var7 <= 2 ? 6 + var7 : 10 - var7);
            var1.fill(var8, var9, var8 + 1, var9 + 2, var6);
         } else {
            var1.fill(var8, var3 + 4 + var7, var8 + 1, var3 + 5 + var7, var6);
            var1.fill(var8, var3 + 10 - var7, var8 + 1, var3 + 11 - var7, var6);
         }
      }

      var1.drawString(var0.font, Integer.toString(var5), var2 + 19, var3 + 3, -463656, false);
   }

   private static Vec3 constrainLocalMovement(Entity var0, Vec3 var1) {
      Minecraft var2 = Minecraft.getInstance();
      if (var0 == var2.player || var2.player != null && var0 == var2.player.getVehicle()) {
         if (effectsLevel == var0.level() && !DOMES.isEmpty()) {
            Vec3 var3 = var0.position();
            Vec3 var4 = var3.add(var1);
            long var5 = System.nanoTime();

            for (CameraClient.Dome var8 : DOMES.values()) {
               if (var5 - var8.start <= 28000000000L) {
                  if (var0 == var2.player && var8.localInside == null) {
                     var8.localInside = CaptureSessions.playerProbe(var0, var3).distanceToSqr(var8.center) <= var8.radius * var8.radius;
                  }

                  var4 = CaptureSessions.limitActorToShell(
                     var0, var8.center, var8.radius, var8.frozenAt != 0L, var0 == var2.player ? var8.localInside : null, var3, var4
                  );
               }
            }

            return var4.subtract(var3);
         } else {
            return var1;
         }
      } else {
         return var1;
      }
   }

   static void install(IEventBus var0) {
      CaptureSessions.clientMovement = CameraClient::constrainLocalMovement;
      var0.addListener(ChronicleShell::register);
      var0.addListener((net.neoforged.neoforge.client.event.EntityRenderersEvent.RegisterRenderers var0x) -> var0x.registerEntityRenderer(EvidenceCamera.THROWN.get(), CameraClient.CameraProjectileRenderer::new));
      NeoForge.EVENT_BUS.addListener(CameraClient::drawWorld);
      NeoForge.EVENT_BUS.addListener(CameraClient::drawHud);
      NeoForge.EVENT_BUS.addListener(CameraClient::shake);
      NeoForge.EVENT_BUS.addListener(CameraClient::keys);
   }

   static void effect(CameraPackets.Effect var0) {
      Minecraft var1 = Minecraft.getInstance();
      if (var1.level != null && var1.player != null) {
         Vec3 var2 = var0.position();
         resetDimensionEffects(var1);
         long var3 = System.nanoTime();
         boolean var5 = var0.owner().equals(var1.player.getUUID());
         switch (var0.kind()) {
            case 0:
               RELEASES.put(var0.owner(), var3);
               sound("throw", var2, 0.9F, 1.0F);
               break;
            case 1:
            case 2:
               boolean var6 = var0.kind() == 2;
               WAVES.add(new CameraClient.Wave(var2, var0.radius(), var6, var3));
               if (!var6) DOMES.remove(var0.owner());
               CameraClient.Dome var7 = DOMES.computeIfAbsent(var0.owner(), var4 -> new CameraClient.Dome(var2, var0.radius(), var3));
               if (!var6) {
                  var7.ground = new GroundSigil(var1.level, var2, var0.radius());
                  var7.localInside = CaptureSessions.playerProbe(var1.player, var1.player.position()).distanceToSqr(var2) <= var0.radius() * var0.radius();
               }

               if (var6) {
                  var7.frozenAt = var3;
                  CameraClient.Mount var8 = MOUNTS.get(var0.owner());
                  if (var8 != null) {
                     MOUNTS.put(var0.owner(), var8.freeze(var3));
                  }
               }

               if (var6) {
                  for (int var17 = 0; var17 < 46; var17++) {
                     double var9 = var17 * 2.3999632297 % (Math.PI * 2);
                     double var11 = (var17 + 0.5) / 23.0 - 1.0;
                     double var13 = Math.sqrt(1.0 - var11 * var11);
                     Vec3 var15 = new Vec3(Math.cos(var9) * var13, var11, Math.sin(var9) * var13);
                     Vec3 var16 = var2.add(var15.scale(var0.radius() * 0.99));
                     var1.level.addParticle(ParticleTypes.SNOWFLAKE, var16.x, var16.y, var16.z, var15.x * 0.07, var15.y * 0.07, var15.z * 0.07);
                  }
               }

               shockStrength = (float)Math.max(0.0, 1.0 - var2.distanceTo(var1.gameRenderer.getMainCamera().getPosition()) / 16.0);
               if (!var6) {
                  shockStrength = (float)Math.max(0.0, 1.0 - var2.distanceTo(var1.gameRenderer.getMainCamera().getPosition()) / 30.0);
               }

               shockStart = var3;
               openingKick = !var6;
               frozen = var6;
               sound(var6 ? "freeze" : "opening", var2, var6 ? 1.35F : 1.28F, var6 ? 1.02F : 1.0F);
               RandomSource var18 = var1.level.random;
               if (!var6) {
                  for (int var19 = 0; var19 < 76; var19++) {
                     double var10 = var19 * 2.3999632297;
                     double var12 = 0.07 + 0.3 * var18.nextDouble();
                     double var14 = (0.2 + 0.29 * var18.nextDouble()) * (0.75 + var0.radius() * 0.045);
                     SimpleParticleType var27 = var19 % 3 == 0 ? ParticleTypes.ELECTRIC_SPARK : ParticleTypes.END_ROD;
                     var1.level.addParticle(var27, var2.x, var2.y, var2.z, Math.cos(var10) * var14, var12, Math.sin(var10) * var14);
                  }

                  for (int var20 = 0; var20 < 19; var20++) {
                     double var22 = var20 * (Math.PI * 2) / 19.0;
                     var1.level
                        .addParticle(
                           ParticleTypes.CAMPFIRE_COSY_SMOKE,
                           var2.x + Math.cos(var22) * 0.52,
                           var2.y - 0.38,
                           var2.z + Math.sin(var22) * 0.52,
                           Math.cos(var22) * 0.12,
                           0.04,
                           Math.sin(var22) * 0.12
                        );
                  }
               }

               for (int var21 = 0; var21 < 124; var21++) {
                  Vec3 var23 = new Vec3(var18.nextGaussian(), var18.nextGaussian() * 0.68, var18.nextGaussian()).normalize();
                  double var24 = 0.15 + var0.radius() * var18.nextFloat() * 0.83;
                  Vec3 var25 = var2.add(var23.scale(var24));
                  int var26 = (var21 & 3) == 0 ? -15132651 : (var6 ? -725542 : -1153732);
                  var1.level
                     .addParticle(
                        new DustParticleOptions(new Vector3f((var26 >> 16 & 0xFF) / 255.0F, (var26 >> 8 & 0xFF) / 255.0F, (var26 & 0xFF) / 255.0F), 0.86F),
                        var25.x,
                        var25.y,
                        var25.z,
                        0.0,
                        0.0,
                        0.0
                     );
               }
               break;
            case 3:
            case 9:
            case 10:
               if (var5) {
                  var1.setScreen(new CameraClient.DecisionScreen(var0.kind() == 9, var0.kind() == 10));
               }
            case 4:
            default:
               break;
            case 5:
               MOUNTS.remove(var0.owner());
               DOMES.remove(var0.owner());
               if (var5 && var1.screen instanceof CameraClient.DecisionScreen) {
                  var1.setScreen(null);
               }
               break;
            case 6:
            case 8:
               if (var5) {
                  previousCamera = var1.options.getCameraType();
                  var1.options.setCameraType(CameraType.FIRST_PERSON);
                  replayStarted = var3;
                  reverseReplay = var0.kind() == 8;
               }
               break;
            case 7:
               if (var5) {
                  leaveReplay(var1);
               }
         }
      }
   }

   private static void sound(String var0, Vec3 var1, float var2, float var3) {
      ResourceLocation var4 = EvidenceCamera.id(var0);
      Minecraft.getInstance().level.playLocalSound(var1.x, var1.y, var1.z, SoundEvent.createVariableRangeEvent(var4), SoundSource.PLAYERS, var2, var3, false);
   }

   public static float overhead(Player var0, float var1) {
      if (var0.isUsingItem() && var0.getUseItem().is((Item)EvidenceCamera.CAMERA.get())) {
         float var5 = Mth.clamp((var0.getTicksUsingItem() + var1) / 11.0F, 0.0F, 1.0F);
         return -(var5 * var5 * (3.0F - 2.0F * var5));
      } else {
         Long var2 = RELEASES.get(var0.getUUID());
         if (var2 == null) {
            return 0.0F;
         } else {
            float var3 = (float)(System.nanoTime() - var2) / 3.5E8F;
            if (var3 >= 1.0F) {
               RELEASES.remove(var0.getUUID());
               return 0.0F;
            } else if (var3 < 0.26F) {
               float var4 = var3 / 0.26F;
               return Mth.lerp(var4 * var4, -1.0F, 0.78F);
            } else {
               return 0.78F * Mth.square((1.0F - var3) / 0.74F);
            }
         }
      }
   }

   private static void drawWorld(RenderLevelStageEvent var0) {
      if (var0.getStage() == Stage.AFTER_PARTICLES) {
         Minecraft var1 = Minecraft.getInstance();
         if (var1.level != null) {
            resetDimensionEffects(var1);
            long var2 = System.nanoTime();
            MOUNTS.values().removeIf(var2x -> var2 >= var2x.until);
            DOMES.values().removeIf(var2x -> var2 - var2x.start > 28000000000L);
            WAVES.removeIf(var2x -> var2 - var2x.start >= 980000000L);
            PoseStack var4 = var0.getPoseStack();
            BufferSource var5 = var1.renderBuffers().bufferSource();
            Vec3 var6 = var0.getCamera().getPosition();
            var4.pushPose();

            try {
               for (CameraClient.Mount var8 : MOUNTS.values()) {
                  var4.pushPose();
                  // Subtract the viewer in double precision before building the model transform.
                  poseMount(var4, new Mount(var8.point.subtract(var6), var8.face, var8.yaw, var8.until, var8.frozen));
                  int var9 = LevelRenderer.getLightColor(var1.level, BlockPos.containing(var8.point));
                  var1.getItemRenderer()
                     .renderStatic(EvidenceCamera.CAMERA.toStack(), ItemDisplayContext.NONE, var9, OverlayTexture.NO_OVERLAY, var4, var5, var1.level, 0);
                  var4.popPose();
               }

               if (!MOUNTS.isEmpty()) {
                  var5.endBatch();
               }

               PoseStack origin = new PoseStack();
               origin.mulPose(var4.last().pose());
               var4.translate(-var6.x, -var6.y, -var6.z);

               if (!DOMES.isEmpty()) {
                  VertexConsumer var29 = var5.getBuffer(GroundSigil.LAYER);

                  for (CameraClient.Dome var35 : DOMES.values()) {
                     if (var35.ground != null && var35.frozenAt == 0L) {
                        double var10 = (var2 - var35.start) / 1.0E9;
                        if (var10 < 1.55) {
                           var35.ground.draw(var29, var4.last(), var10);
                        }

                        if (var10 >= 0.32 && !var35.dustReleased) {
                           var35.dustReleased = true;
                           var35.ground.dust(var1.level, var35.center);
                        }
                     }
                  }

                  var5.endBatch(GroundSigil.LAYER);
               }

               if (!DOMES.isEmpty()) {
                  boolean refraction = ChronicleShell.copyScene(var1);
                  var shellLayer = refraction ? ChronicleShell.LAYER : ChronicleShell.FALLBACK;
                  VertexConsumer var30 = var5.getBuffer(shellLayer);

                  for (CameraClient.Dome var36 : DOMES.values()) {
                     double var39 = (var2 - var36.start) / 1.0E9;
                     double var12 = Mth.clamp(var39 / 0.78, 0.0, 1.0);
                     double var14 = Mth.clamp((var39 - 0.083) / 0.697, 0.0, 1.0);
                     double var16 = (1.0 - Math.pow(1.0 - var14, 3.65)) * (var36.radius - 0.27) + 0.27;
                     if (var12 >= 1.0 && !var36.settled) {
                        var36.settled = true;
                        if (var36.frozenAt == 0L) {
                           sound("settle", var36.center, 0.96F, 1.0F);
                           shockStrength = (float)Math.max(0.0, 1.0 - var36.center.distanceTo(var6) / 13.0) * 0.36F;
                           openingKick = false;
                           shockStart = var2;
                        }
                     }

                     float var18 = var36.frozenAt == 0L ? 0.0F : Mth.clamp((float)(var2 - var36.frozenAt) / 6.5E7F, 0.0F, 1.0F);
                     float var19 = var39 < 0.083 ? (float)(0.16 + 0.45 * (var39 / 0.083)) : (float)(Math.exp(-4.5 * var14) * (1.0 - var12));
                     double var20 = var36.frozenAt == 0L ? 0.0 : Math.max(0.0, 1.0 - (var2 - var36.frozenAt) / 2.1E8) * 0.12;
                     ChronicleShell.draw(var30, origin.last(), Vec3.ZERO, var36.center.subtract(var6),
                        var16 - var20, var19, var18, var39, refraction);
                  }

                  var5.endBatch(shellLayer);
               }

               RenderType var31 = RenderType.debugQuads();
               VertexConsumer var34 = var5.getBuffer(var31);

               for (CameraClient.Wave var40 : WAVES) {
                  double var11 = (var2 - var40.start) / 9.8E8;
                  double var13 = 0.15 + (var40.radius + 0.65) * (1.0 - Math.pow(1.0 - var11, 2.4));
                  int var15 = (int)(232.0 * (1.0 - var11));
                  Pose var46 = var4.last();
                  ChronicleEffects.draw(var34, var46, var6, var40.center, var40.radius, var11, var40.freeze);

                  for (int var17 = 0; var17 < 96; var17++) {
                     int var48 = (int)Math.ceil((1.0 - var11) * 8.0);
                     if (PHASES[var17 & 7] < var48) {
                        double var49 = (Math.PI * 2) * var17 / 96.0;
                        double var21 = var49 + 0.05235987755982988;
                        int var23 = var15 << 24 | ((var17 & 3) == 0 ? 16051674 : (var40.freeze ? 9952767 : 15623484));
                        double var24 = var40.freeze ? 0.15 : 0.06;
                        ringSegment(var34, var46, var40.center.add(0.0, var24, 0.0), var49, var21, var13, 0.17, var23, false);
                        ringSegment(var34, var46, var40.center, var49, var21, var13 * 0.82, 0.08, var23, true);
                     }
                  }
               }

               var5.endBatch(var31);
               List<CameraClient.Dome> var38 = DOMES.values().stream().filter(var2x -> {
                  double var3 = (var2 - var2x.start) / 1.0E9;
                  return var2x.frozenAt == 0L && var3 >= 0.235 && var3 < 1.36;
               }).toList();
               if (!var38.isEmpty() && ChronicleShell.copyScene(var1)) {
                  VertexConsumer var41 = var5.getBuffer(ChronicleShell.AIR);

                  for (CameraClient.Dome var43 : var38) {
                     double var44 = ((var2 - var43.start) / 1.0E9 - 0.235) / 1.125;
                     float var45 = (float)(Math.min(1.0, 8.0 * var44) * Math.pow(1.0 - var44, 0.72) * 0.83);
                     double var47 = var43.radius * (0.63 + (1.0 - Math.pow(1.0 - var44, 2.0)) * 0.94);
                     ChronicleShell.drawAir(var41, var4.last(), var0.getCamera(), var43.center, var47, var45);
                  }

                  var5.endBatch(ChronicleShell.AIR);
               }
            } finally {
               var4.popPose();
            }
         }
      }
   }

   private static void ringSegment(VertexConsumer var0, Pose var1, Vec3 var2, double var3, double var5, double var7, double var9, int var11, boolean var12) {
      vertex(var0, var1, var2, var3, var7, var11, var12);
      vertex(var0, var1, var2, var5, var7, var11, var12);
      vertex(var0, var1, var2, var5, Math.max(0.0, var7 - var9), var11, var12);
      vertex(var0, var1, var2, var3, Math.max(0.0, var7 - var9), var11, var12);
   }

   private static void vertex(VertexConsumer var0, Pose var1, Vec3 var2, double var3, double var5, int var7, boolean var8) {
      float var9 = (float)(Math.cos(var3) * var5);
      float var10 = (float)(Math.sin(var3) * var5);
      var0.addVertex(var1, (float)var2.x + var9, (float)var2.y + (var8 ? var10 : 0.0F), (float)var2.z + (var8 ? 0.0F : var10)).setColor(var7);
   }

   private static void shake(ComputeCameraAngles var0) {
      double var1 = (System.nanoTime() - shockStart) / 5.8E8;
      if (!(var1 >= 1.0) && !(var1 < 0.0)) {
         double var3 = shockStrength * (1.0 - var1) * (1.0 - var1);
         if (openingKick) {
            double var5 = Math.sin(Math.min(var1 * 10.0, Math.PI)) * Math.exp(-5.0 * var1);
            var0.setPitch(var0.getPitch() - (float)(3.15 * var5 * shockStrength));
            var3 *= 1.52;
         }

         var0.setRoll(var0.getRoll() + (float)(2.35 * Math.sin(var1 * 31.0) * var3));
         var0.setPitch(var0.getPitch() + (float)(1.45 * Math.sin(var1 * 22.0) * var3));
         var0.setYaw(var0.getYaw() + (float)(0.62 * Math.sin(var1 * 26.0) * var3));
      }
   }

   private static void resetDimensionEffects(Minecraft var0) {
      if (effectsLevel != var0.level) {
         effectsLevel = var0.level;
         MOUNTS.clear();
         WAVES.clear();
         DOMES.clear();
         RELEASES.clear();
      }
   }

   private static void leaveReplay(Minecraft var0) {
      ReplayPlayers.clear();
      replayStarted = 0L;
      if (previousCamera != null) {
         var0.options.setCameraType(previousCamera);
         previousCamera = null;
      }
   }

   private static void drawHud(Post var0) {
      Minecraft var1 = Minecraft.getInstance();
      if (var1.level == null) {
         leaveReplay(var1);
         MOUNTS.clear();
         WAVES.clear();
         DOMES.clear();
         RELEASES.clear();
      } else {
         GuiGraphics var2 = var0.getGuiGraphics();
         int var3 = var2.guiWidth();
         int var4 = var2.guiHeight();
         long var5 = System.nanoTime();
         float var7 = (float)(var5 - shockStart) / 9.2E8F;
         if (frozen && var7 >= 0.0F && var7 < 0.4F && shockStrength > 0.09F) {
            int var8 = frozen ? -725542 : -1153732;
            int var9 = (int)(190.0F * (1.0F - var7) * shockStrength);
            int var10 = (int)(Math.hypot(var3, var4) * var7 * 0.76);

            for (byte var11 = 0; var11 < var4; var11 += 5) {
               for (byte var12 = 0; var12 < var3; var12 += 5) {
                  if (PHASES[(var12 + var11) / 5 & 7] < 5) {
                     int var13 = (int)Math.hypot(var12 - var3 * 0.5, var11 - var4 * 0.5);
                     if (Math.abs(var13 - var10) <= 19) {
                        if ((var12 / 5 + 2 * var11 / 5) % 9 == 0) {
                           var2.drawString(var1.font, (var12 + var11 & 1) == 0 ? "1" : "0", var12, var11, var9 << 24 | var8 & 16777215, false);
                        } else {
                           var2.fill(var12, var11, var12 + 2, var11 + 2, var9 << 24 | var8 & 16777215);
                        }
                     }
                  }
               }
            }
         }

         Vec3 var14 = var1.gameRenderer.getMainCamera().getPosition();
         boolean var15 = MOUNTS.values().stream().anyMatch(var3x -> var3x.frozen && var5 < var3x.until && var3x.point.distanceToSqr(var14) <= 100.0);
         if (var15) {
            for (byte var16 = 0; var16 < var4; var16 += 4) {
               for (byte var18 = 0; var18 < var3; var18 += 4) {
                  int var20 = Math.min(Math.min(var18, var3 - var18), Math.min(var16, var4 - var16));
                  if (var20 < 25 && PHASES[(var18 + var16) / 4 & 7] < 6 - var20 / 5) {
                     int var21 = 77 - var20 * 2;
                     var2.fill(var18, var16, var18 + 2, var16 + 2, var21 << 24 | 12772853);
                  }
               }
            }
         }

         if (var1.player != null && var1.level.dimension().equals(EvidenceCamera.PLAYBACK) && replayStarted != 0L) {
            int var17 = (int)Math.min(15L, (var5 - replayStarted) / 1000000000L);
            int var19 = var3 / 2 - 69;
            var2.fill(var19, 11, var19 + 138, 31, -15132651);
            var2.fill(var19, 11, var19 + 3, 31, -1153732);
            var2.drawString(var1.font, reverseReplay ? "REWIND  " + (15 - var17) + "/15" : "REPLAY  " + var17 + "/15", var19 + 8, 17, -725542, false);
         }

         if (voting(var1)) {
            drawVote(var1, var2);
         }
      }
   }

   private static void keys(net.neoforged.neoforge.client.event.ClientTickEvent.Post var0) {
      Minecraft var1 = Minecraft.getInstance();
      boolean var2 = var1.options.keyShift.isDown();
      if (var2 && !exitHeld && var1.level != null && var1.level.dimension().equals(EvidenceCamera.PLAYBACK) && replayStarted != 0L) {
         PacketDistributor.sendToServer(new CameraPackets.Decision(2), new CustomPacketPayload[0]);
      }

      exitHeld = var2;
   }

   private static final class CameraProjectileRenderer extends EntityRenderer<EvidenceCamera.ThrownCamera> {
      CameraProjectileRenderer(Context var1) {
         super(var1);
      }

      public ResourceLocation getTextureLocation(EvidenceCamera.ThrownCamera var1) {
         return TextureAtlas.LOCATION_BLOCKS;
      }

      public void render(EvidenceCamera.ThrownCamera var1, float var2, float var3, PoseStack var4, MultiBufferSource var5, int var6) {
         Vec3 var7 = var1.getDeltaMovement();
         var4.pushPose();
         if (var7.lengthSqr() > 1e-6) {
            var direction = var7.normalize();
            var4.mulPose(new org.joml.Quaternionf().rotationTo(0, 0, -1, (float)direction.x, (float)direction.y, (float)direction.z));
         }
         var4.mulPose(Axis.ZP.rotationDegrees((var1.tickCount + var3) * 18.0F));
         var4.scale(0.75F, 0.75F, 0.75F);
         Minecraft.getInstance()
            .getItemRenderer()
            .renderStatic(var1.getItem(), ItemDisplayContext.NONE, var6, OverlayTexture.NO_OVERLAY, var4, var5, var1.level(), var1.getId());
         var4.popPose();
         super.render(var1, var2, var3, var4, var5, var6);
      }
   }

   private static final class DecisionScreen extends Screen {
      private final boolean canRewind;
      private final boolean waiting;

      DecisionScreen(boolean var1, boolean var2) {
         super(Component.literal("Capture complete"));
         this.canRewind = var1;
         this.waiting = var2;
      }

      protected void init() {
         int var1 = this.width / 2;
         int var2 = this.height / 2 + 12;
         Button var3 = Button.builder(
               Component.literal(this.waiting ? "Awaiting consent" : (this.canRewind ? "Rewind area" : "Rewind preview")), var1x -> this.choose(0)
            )
            .bounds(var1 - 109, var2, 104, 20)
            .build();
         var3.active = !this.waiting;
         this.addRenderableWidget(var3);
         this.addRenderableWidget(Button.builder(Component.literal("Approve clip"), var1x -> this.choose(1)).bounds(var1 + 5, var2, 104, 20).build());
      }

      private void choose(int var1) {
         PacketDistributor.sendToServer(new CameraPackets.Decision(var1), new CustomPacketPayload[0]);
         this.onClose();
      }

      public boolean isPauseScreen() {
         return false;
      }

      public void renderBackground(GuiGraphics var1, int var2, int var3, float var4) {
      }

      public void render(GuiGraphics var1, int var2, int var3, float var4) {
         int var5 = this.width / 2;
         int var6 = this.height / 2;
         var1.fill(var5 - 119, var6 - 38, var5 + 119, var6 + 45, -15132651);
         var1.fill(var5 - 119, var6 - 38, var5 + 119, var6 - 35, -1153732);

         for (byte var7 = -111; var7 < 113; var7 += 3) {
            if (CameraClient.PHASES[var7 + 112 & 7] <= 3) {
               var1.fill(var5 + var7, var6 - 29, var5 + var7 + 1, var6 - 26, -7063517);
            }
         }

         var1.drawCenteredString(this.font, this.title, var5, var6 - 11, -725542);
         super.render(var1, var2, var3, var4);
      }
   }

   private static final class Dome {
      final Vec3 center;
      final int radius;
      final long start;
      long frozenAt;
      Boolean localInside;
      boolean settled;
      boolean dustReleased;
      GroundSigil ground;

      Dome(Vec3 var1, int var2, long var3) {
         this.center = var1;
         this.radius = var2;
         this.start = var3;
      }
   }

   record Mount(Vec3 point, Direction face, float yaw, long until, boolean frozen) {
      CameraClient.Mount freeze(long var1) {
         return new CameraClient.Mount(this.point, this.face, this.yaw, var1 + 12000000000L, true);
      }
   }

   record Wave(Vec3 center, int radius, boolean freeze, long start) {
   }
}
