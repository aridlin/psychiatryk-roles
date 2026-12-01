package pl.aridlin.hammer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent.Post;
import net.neoforged.neoforge.client.event.InputEvent.InteractionKeyMappingTriggered;
import net.neoforged.neoforge.client.event.ViewportEvent.ComputeCameraAngles;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class HammerClient {
   public static final ModelResourceLocation CRANK = ModelResourceLocation.standalone(HammerMod.id("item/hammer_crank"));
   private static final long MILLIS = 1000000L;
   private static final Map<UUID, HammerClient.Motion> MOTIONS = new HashMap<>();
   private static ClientLevel level;
   private static long shakeAt;
   private static float shake;
   public static Player modelActor;
   private static Matrix4f firstCamera;
   public static boolean drawingGrip;

   public static void install(IEventBus var0) {
      var0.addListener((net.neoforged.neoforge.client.event.ModelEvent.RegisterAdditional event) -> event.register(CRANK));
      var0.addListener(HammerShaders::register);
      NeoForge.EVENT_BUS.addListener(HammerClient::attack);
      NeoForge.EVENT_BUS.addListener(HammerClient::tick);
      NeoForge.EVENT_BUS.addListener(HammerClient::hud);
      NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.RenderGuiEvent.Pre var0x) -> {
         if (HammerShaders.inkDrawn) {
            var0x.setCanceled(true);
         }
      });
      NeoForge.EVENT_BUS.addListener(HammerClient::camera);
      NeoForge.EVENT_BUS.addListener(HammerShaders::render);
      NeoForge.EVENT_BUS.addListener(RivetArt::render);
      NeoForge.EVENT_BUS.addListener(RivetArt::tick);
   }

   static void receive(HammerNet.Action var0) {
      Minecraft var1 = Minecraft.getInstance();
      if (var1.level != null && var1.player != null) {
         reset(var1);
         long var2 = System.nanoTime();
         if (var0.kind() == HammerNet.HORN_BLAST) {
            HammerShaders.forkImpact(var0.point(), false);
            shakeAt = var2;
            shake = (float)Mth.clamp(1.0 - var1.player.position().distanceTo(var0.point()) / 20.0, 0.0, 1.0);
            return;
         }
         if (var0.kind() >= HammerNet.PIPE_START && var0.kind() <= HammerNet.PIPE_CRIT) {
            PipeHud.action(var0, var2);
            return;
         }
         if (var0.kind() == HammerNet.CHAIR_SWING) {
            ChairArt.swing(var0.player(), var0.entity(), var2);
            return;
         }
         if (var0.kind() == HammerNet.CHAIR_HIT) {
            if (var0.player().equals(var1.player.getUUID()) || var0.entity() == var1.player.getId()) {
               HammerShaders.scooter(var0.point(), var2);
            }
            return;
         }
         if (var0.kind() == HammerNet.WINCH_LATCH) {
            WinchHitStop.clientLatch(var1.level.getPlayerByUUID(var0.player()));
            WinchHitStop.clientLatch(var1.level.getEntity(var0.entity()));
            if (var0.player().equals(var1.player.getUUID()) || var0.entity() == var1.player.getId()) {
               HammerShaders.winchLatch(var0.point(), var2);
            }
            return;
         }
         if (var0.kind() == HammerNet.WINCH_RELEASE) {
            WinchHitStop.clientRelease(var1.level.getEntity(var0.entity()));
            return;
         }
         if (var0.kind() >= HammerNet.RIVET_HIT && var0.kind() <= HammerNet.RIVET_FINISH) {
            RivetArt.action(var0, var2);
            return;
         }
         if (var0.kind() == HammerNet.SCOOTER_IMPACT) {
            if (var0.player().equals(var1.player.getUUID()) || var0.entity() == var1.player.getId()) {
               HammerShaders.scooter(var0.point(), var2);
            }
            return;
         }
         if (var0.kind() == HammerNet.MACE) {
            float damage = var0.entity() / 10f;
            boolean owner = var0.player().equals(var1.player.getUUID());
            HammerShaders.mace(var0.point(), var2, damage, owner);
            if (owner) { shakeAt = var2; shake = (float)Math.clamp(.4 + damage / 60, .4, 1); }
            return;
         }
         if (var0.kind() == 5) {
            Player var6 = var1.level.getPlayerByUUID(var0.player());
            if (var6 != null) {
               steam(var6, 9);
            }
         } else {
            HammerClient.Motion var4 = MOTIONS.computeIfAbsent(var0.player(), var0x -> new HammerClient.Motion());
            if (var0.kind() == 0) {
               var4.swingAt = var2;
               var4.struckAt = 0L;
            } else {
               var4.struckAt = var2;
               var4.hit = var0.kind() != 4;
               if (var4.hit) {
                  float var5 = (float)Mth.clamp(1.0 - var1.player.position().distanceTo(var0.point()) / 18.0, 0.0, 1.0);
                  shakeAt = var2;
                  shake = var0.player().equals(var1.player.getUUID()) ? 1.0F : var5 * 0.45F;
                  if (var0.player().equals(var1.player.getUUID()) || var0.entity() == var1.player.getId()) {
                     HammerShaders.hit(var0.point(), var2);
                  }
                  HammerShaders.wave(var0.point(), var2, var0.kind() == 1);
               }
            }
         }
      }
   }

   private static void reset(Minecraft var0) {
      if (level != var0.level) {
         level = var0.level;
         MOTIONS.clear();
         ChairArt.clear();
         PipeHud.clear();
         HammerShaders.clear();
         shakeAt = 0L;
      }
   }

   private static void attack(InteractionKeyMappingTriggered event) {
      Minecraft client = Minecraft.getInstance();
      LocalPlayer player = client.player;
      if (!event.isAttack() || player == null) return;
      if (Riveter.isHeld(player.getMainHandItem())) {
         event.setCanceled(true);
         event.setSwingHand(false);
         if (!player.isSpectator() && !player.isUsingItem()) RivetArt.startTrigger(client);
         return;
      }
      if (!HammerMod.isHammer(player.getMainHandItem())) return;

      ItemStack hammer = player.getMainHandItem();
      if (HammerMod.pressure(hammer) < HammerMod.FULL
         && client.hitResult instanceof net.minecraft.world.phys.EntityHitResult
         && !player.isUsingItem() && !player.getCooldowns().isOnCooldown(hammer.getItem())) return;

      event.setCanceled(true);
      event.setSwingHand(false);
      if (HammerMod.pressure(hammer) >= HammerMod.FULL
         && !player.isUsingItem() && !player.getCooldowns().isOnCooldown(hammer.getItem())) {
         PacketDistributor.sendToServer(new HammerNet.Attack(), new CustomPacketPayload[0]);
      }
   }

   private static void tick(Post var0) {
      Minecraft var1 = Minecraft.getInstance();
      reset(var1);
      if (var1.level != null) {
         long var2 = System.nanoTime();
         if (!MOTIONS.isEmpty()) {
            MOTIONS.values().removeIf(var2x -> var2 - Math.max(var2x.swingAt, var2x.struckAt) > 1900000000L);
         }

         for (AbstractClientPlayer var5 : var1.level.players()) {
            if (var5.tickCount % 6 == 0 && HammerMod.isHammer(var5.getMainHandItem()) && HammerMod.pressure(var5.getMainHandItem()) >= 200) {
               steam(var5, 2);
            }
         }
      }
   }

   private static void steam(Player var0, int var1) {
      Vec3 var2 = var0.getLookAngle();
      double var3 = var0.getMainArm() == HumanoidArm.RIGHT ? 1.0 : -1.0;
      Vec3 var5 = var0.getEyePosition().add(var2.scale(0.44)).add(-var2.z * 0.38 * var3, -0.18, var2.x * 0.38 * var3);

      for (int var6 = 0; var6 < var1; var6++) {
         RandomSource var7 = var0.getRandom();
         var0.level()
            .addParticle(
               ParticleTypes.CLOUD,
               var5.x + var7.nextGaussian() * 0.1,
               var5.y + var7.nextGaussian() * 0.08,
               var5.z,
               -var2.z * 0.13 * var3 + var7.nextGaussian() * 0.028,
               0.02 + var7.nextDouble() * 0.11,
               var2.x * 0.13 * var3 + var7.nextGaussian() * 0.028
            );
      }
   }

   private static boolean charging(Player var0) {
      return var0 != null && var0.isUsingItem() && HammerMod.isHammer(var0.getUseItem());
   }

   public static float crank(Player var0, float var1) {
      return charging(var0) ? (var0.getTicksUsingItem() + var1) * (HammerMod.electric(var0.getUseItem()) ? 120 : 36) : 0.0F;
   }

   private static float effort(Player var0, float var1) {
      return charging(var0) ? (float)Math.sin(Math.toRadians(crank(var0, var1))) : 0.0F;
   }

   public static float strike(Player var0) {
      HammerClient.Motion var1 = MOTIONS.get(var0.getUUID());
      if (var1 == null) {
         return 0.0F;
      } else {
         long var2 = System.nanoTime();
         if (var1.struckAt == 0L) {
            float var6 = Mth.clamp((float)(var2 - var1.swingAt) / 7.0E8F, 0.0F, 1.0F);
            if (var6 < 0.64F) {
               return -smooth(var6 / 0.64F);
            } else if (var6 < 0.72F) {
               return -1.0F;
            } else {
               float var5 = (var6 - 0.72F) / 0.28F;
               return Mth.lerp(var5 * var5 * (1.7F - 0.7F * var5), -1.0F, 1.0F);
            }
         } else {
            long var4 = var1.hit ? HammerShaders.HIT_STOP_NS : 0L;
            return 1.0F - smooth(Mth.clamp((float)(var2 - var1.struckAt - var4) / 7.5E8F, 0.0F, 1.0F));
         }
      }
   }

   private static float smooth(float var0) {
      return var0 * var0 * (3.0F - 2.0F * var0);
   }

   private static float vibration(Player var0, float var1) {
      return HammerMod.pressure(var0.getMainHandItem()) >= 200 ? (float)Math.sin((var0.tickCount + var1) * 2.83) : 0.0F;
   }

   public static boolean hideHands() {
      return HammerShaders.inkDrawn;
   }

   public static void firstPerson(AbstractClientPlayer var0, float var1, PoseStack var2) {
      firstCamera = new Matrix4f(var2.last().pose());
      int var3 = var0.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
      float var4 = strike(var0);
      float var5 = effort(var0, var1);
      float var6 = vibration(var0, var1);
      float var7 = Math.max(-var4, 0.0F);
      float var8 = Math.max(var4, 0.0F);
      float var9 = var3 * 0.37F;
      float var10 = -0.44F;
      float var11 = -0.88F;
      var2.translate(var9 + var3 * (0.14F * var7 - 0.33F * var8), var10 + 0.31F * var7 - 0.26F * var8, var11 - 0.08F * var7 - 0.16F * var8);
      var2.mulPose(Axis.XP.rotationDegrees(58.0F * var7 - 113.0F * var8 + var6 * 1.3F));
      var2.mulPose(Axis.YP.rotationDegrees(var3 * (19.0F * var7 - 18.0F * var8)));
      var2.mulPose(Axis.ZP.rotationDegrees(var3 * (-24.0F * var7 + 19.0F * var8 + var5 * 2.5F)));
      var2.translate(-var9, -var10, -var11);
      var2.translate(-var3 * 0.13F, -0.065F + var6 * 0.011F, -0.23F);
   }

   private static Vector3f crankGrip(float var0) {
      float var1 = var0 * (float) (Math.PI / 180.0);
      float var2 = 0.165625F;
      return new Vector3f(0.94375F, 0.78125F + var2 * Mth.cos(var1), 0.5F + var2 * Mth.sin(var1));
   }

   public static void firstGrips(Matrix4f var0, float var1, boolean var2, MultiBufferSource var3, int var4) {
      Minecraft var5 = Minecraft.getInstance();
      if (firstCamera != null
         && modelActor == var5.player
         && var5.player != null
         && var5.getEntityRenderDispatcher().getRenderer(var5.player) instanceof PlayerRenderer var6) {
         Matrix4f var13 = new Matrix4f(firstCamera).invert().mul(var0);
         Vector3f var8 = var13.transformPosition(new Vector3f(0.5F, -0.1F, 0.5F));
         Vector3f var9 = var13.transformPosition(charging(var5.player) ? crankGrip(var1) : new Vector3f(0.5F, 0.34375F, 0.5F));
         drawingGrip = true;

         try {
            firstArm(var6, var5.player, var8, var2, var3, var4, firstCamera);
            if (var5.player.getOffhandItem().isEmpty()) {
               firstArm(var6, var5.player, var9, !var2, var3, var4, firstCamera);
            }
         } finally {
            drawingGrip = false;
         }
      }
   }

   static void firstArm(PlayerRenderer var0, AbstractClientPlayer var1, Vector3f var2, boolean var3, MultiBufferSource var4, int var5, Matrix4f camera) {
      float var6 = var3 ? -1.0F : 1.0F;
      Vector3f var7 = new Vector3f(var6 * 0.44F, -0.79F, -0.34F);
      Vector3f var8 = new Vector3f(var2).sub(var7);
      float var9 = Mth.clamp(var8.length() / 0.5F, 0.72F, 1.44F);
      Vector3f var10 = var8.normalize();
      PoseStack var11 = new PoseStack();
      var11.mulPose(new Matrix4f(camera));
      var11.translate(var2.x, var2.y, var2.z);
      var11.mulPose(new Quaternionf().rotationTo(0.0F, 1.0F, 0.0F, var10.x, var10.y, var10.z));
      var11.scale(0.81F, var9, 0.81F);
      var11.translate(var6 * 5.0F / 16.0F, -0.625F, 0.0F);
      if (var3) {
         var0.renderLeftHand(var11, var4, var5, var1);
      } else {
         var0.renderRightHand(var11, var4, var5, var1);
      }
   }

   public static void thirdPerson(Player var0, PlayerModel<?> var1, float var2) {
      float var3 = strike(var0);
      float var4 = vibration(var0, var2);
      boolean var5 = var0.getMainArm() == HumanoidArm.LEFT;
      ModelPart var6 = var5 ? var1.leftArm : var1.rightArm;
      ModelPart var7 = var5 ? var1.rightArm : var1.leftArm;
      float var8 = var5 ? 1.0F : -1.0F;
      float var9 = charging(var0) ? 1.0F : 0.0F;
      var6.xRot = -1.73F + 0.7F * var9 + 1.48F * var3 + var4 * 0.036F;
      var6.yRot = var8 * (0.27F + 0.26F * var9 - 0.29F * var3);
      var6.zRot = -var8 * (0.6F - 0.21F * var9 - 0.1F * var3);
      if (var0.getOffhandItem().isEmpty()) {
         PoseStack var10 = new PoseStack();
         HumanoidArm var11 = var5 ? HumanoidArm.LEFT : HumanoidArm.RIGHT;
         var1.translateToHand(var11, var10);
         var10.mulPose(Axis.XP.rotationDegrees(-90.0F));
         var10.mulPose(Axis.YP.rotationDegrees(180.0F));
         var10.translate(var5 ? -0.0625 : 0.0625, 0.125, -0.625);
         Minecraft var12 = Minecraft.getInstance();
         BakedModel var13 = var12.getItemRenderer().getModel(var0.getMainHandItem(), var0.level(), var0, var0.getId());
         var13.applyTransform(var5 ? ItemDisplayContext.THIRD_PERSON_LEFT_HAND : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, var10, var5);
         var10.translate(-0.5, -0.5, -0.5);
         Vector3f var14 = var10.last().pose().transformPosition(charging(var0) ? crankGrip(crank(var0, var2)) : new Vector3f(0.5F, 0.34375F, 0.5F));
         Vector3f var15 = new Vector3f(var7.x / 16.0F, var7.y / 16.0F, var7.z / 16.0F);
         Vector3f var16 = var14.sub(var15).normalize();
         Vector3f var17 = new Quaternionf().rotationTo(0.0F, 1.0F, 0.0F, var16.x, var16.y, var16.z).getEulerAnglesZYX(new Vector3f());
         var7.xRot = var17.x;
         var7.yRot = var17.y;
         var7.zRot = var17.z;
      }

      var1.body.yRot = var8 * var3 * 0.36F;
      var1.body.xRot = var1.body.xRot + Math.max(0.0F, var3) * 0.13F;
      var1.leftSleeve.copyFrom(var1.leftArm);
      var1.rightSleeve.copyFrom(var1.rightArm);
      var1.jacket.copyFrom(var1.body);
   }

   private static void hud(net.neoforged.neoforge.client.event.RenderGuiEvent.Post var0) {
      Minecraft var1 = Minecraft.getInstance();
      if (var1.player != null && HammerMod.isHammer(var1.player.getMainHandItem())) {
         ItemStack var2 = var1.player.getMainHandItem();
         int var3 = HammerMod.pressure(var2) + (charging(var1.player) ? HammerMod.pressureGain(var2, var1.player.getTicksUsingItem()) : 0);
         if (var3 > 0) {
            GuiGraphics var4 = var0.getGuiGraphics();
            int var5 = var4.guiWidth() / 2 - 43;
            int var6 = var4.guiHeight() - 64;
            boolean var7 = var3 >= 200;
            String var8 = var7 ? "FULL PRESSURE" : Math.min(100, var3 / 2) + "%";
            var4.fill(var5, var6, var5 + 86, var6 + 17, -568318935);
            var4.drawCenteredString(var1.font, var8, var5 + 43, var6 + 3, var7 ? -15266 : -793393);
            var4.fill(var5 + 3, var6 + 14, var5 + 3 + Math.min(80, var3 * 80 / 200), var6 + 16, -2255802);
         }
      }
   }

   private static void camera(ComputeCameraAngles var0) {
      float var1 = (float)(System.nanoTime() - shakeAt) / 1.0E9F;
      if (!(var1 >= 0.38F)) {
         float var2 = shake * (1.0F - var1 / 0.38F);
         var0.setPitch(var0.getPitch() + var2 * (float)Math.sin(var1 * 69.0F) * 3.5F);
         var0.setRoll(var0.getRoll() + var2 * (float)Math.cos(var1 * 53.0F) * 2.4F);
      }
   }

   private static class Motion {
      long swingAt;
      long struckAt;
      boolean hit;
   }
}
