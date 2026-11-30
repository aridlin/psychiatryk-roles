package pl.aridlin.train;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack.Pose;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.MultiBufferSource.BufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider.Context;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent.Post;
import net.neoforged.neoforge.client.event.InputEvent.InteractionKeyMappingTriggered;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent.Stage;
import net.neoforged.neoforge.client.event.ViewportEvent.ComputeCameraAngles;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

public final class TrainClient {
   private static final double TICK_SECONDS = 0.05;
   private static final long SECOND = 1000000000L;
   private static final Map<UUID, TrainClient.ActiveRoute> ROUTES = new HashMap<>();
   private static final Map<UUID, TrainClient.PassSound> ENGINES = new HashMap<>();
   private static final ArrayList<TrainClient.Portal> PORTALS = new ArrayList<>();
   private static final ArrayList<TrainClient.Bullet> BULLETS = new ArrayList<>();
   private static final ArrayList<TrainClient.Wave> WAVES = new ArrayList<>();
   private static final GroundMark GROUND_MARK = new GroundMark();
   private static ClientLevel level;
   private static int target = -1;
   private static long markUntil;
   private static long hitUntil;
   private static long inkAt;
   private static long shakeAt;
   private static Vec3 hitPoint;
   private static boolean jumpHeld;
   private static boolean skipHud;
   private static float shake;

   static void install(IEventBus var0) {
      var0.addListener(TrainFX::register);
      var0.addListener((net.neoforged.neoforge.client.event.EntityRenderersEvent.RegisterRenderers var0x) -> var0x.registerEntityRenderer(TrainMod.CAR.get(), TrainClient.CarRenderer::new));
      NeoForge.EVENT_BUS.addListener(TrainClient::attack);
      NeoForge.EVENT_BUS.addListener(TrainClient::tick);
      NeoForge.EVENT_BUS.addListener(TrainClient::render);
      NeoForge.EVENT_BUS.addListener(TrainClient::camera);
      NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.RenderGuiEvent.Pre var0x) -> {
         if (skipHud) {
            var0x.setCanceled(true);
         }
      });
   }

   public static boolean impactFrame() {
      return skipHud;
   }

   private static void reset(Minecraft var0) {
      if (level != var0.level) {
         level = var0.level;
         ROUTES.clear();
         ENGINES.clear();
         PORTALS.clear();
         BULLETS.clear();
         WAVES.clear();
         target = -1;
         GROUND_MARK.clear();
         hitUntil = 0L;
         shakeAt = 0L;
         skipHud = false;
         jumpHeld = false;
      }
   }

   static void mark(int var0) {
      GROUND_MARK.clear();
      reset(Minecraft.getInstance());
      target = var0;
      markUntil = System.nanoTime() + 45000000000L;
   }

   static void route(TrainNet.Route var0) {
      reset(Minecraft.getInstance());
      if (var0.points().isEmpty()) {
         ROUTES.remove(var0.engine());
      } else {
         TrainClient.ActiveRoute var1 = ROUTES.get(var0.engine());
         TrainPath var2 = var1 != null && var1.path().points.equals(var0.points()) ? var1.path() : new TrainPath(var0.points());
         ROUTES.put(var0.engine(), new TrainClient.ActiveRoute(var2, System.nanoTime() + 6000000000L));
      }
   }

   static void effect(TrainNet.Effect var0) {
      Minecraft var1 = Minecraft.getInstance();
      reset(var1);
      if (var1.player != null && var1.level != null) {
         long var2 = System.nanoTime();
         if (var0.kind() == 0) {
            if (PORTALS.size() >= 12) {
               PORTALS.removeFirst();
            }

            PORTALS.add(new TrainClient.Portal(var0.center(), var0.axis(), var0.scale(), var2, var2 + var0.ticks() * 50000000L));
            addWave(var0.center(), var2, WaveStyle.PORTAL);
            var1.level
               .playLocalSound(
                  var0.center().x,
                  var0.center().y,
                  var0.center().z,
                  (SoundEvent)SoundEvents.BREEZE_WIND_CHARGE_BURST.value(),
                  SoundSource.PLAYERS,
                  0.72F,
                  0.64F,
                  false
               );
         } else if (var0.kind() == 1) {
            if (BULLETS.size() >= 8) {
               BULLETS.removeFirst();
            }

            long var8 = var2 + var0.delay() * 50000000L;
            TrainClient.Bullet var10 = new TrainClient.Bullet(var0.center(), var0.axis(), var8, var8 + (var0.ticks() + 2) * 50000000L, var0.recorded());
            BULLETS.add(var10);
            if (var10.recorded) {
               var1.getSoundManager().play(new TrainClient.PassSound(null, var10, TrainClient.SoundLayer.RECORDING));
            }
         } else if (var0.kind() == 2) {
            for (Bullet bullet : BULLETS) {
               if (bullet.stopAt == 0L && bullet.center.distanceToSqr(var0.center()) < 1e-6) {
                  bullet.stopAt = var2;
                  break;
               }
            }
            addWave(var0.center(), var2 + HornStrike.HIT_STOP_NS, WaveStyle.STRIKE);
            float var9 = (float)Mth.clamp(1.0 - var1.player.distanceToSqr(var0.center()) / 625.0, 0.0, 1.0);
            if (var9 > 0.18) {
               hitPoint = var0.center();
               hitUntil = var2 + 250000000L;
               inkAt = 0L;
               shakeAt = var2;
               shake = var9;
            }
         }
      }
   }

   private static void addWave(Vec3 center, long start, WaveStyle style) {
      if (WAVES.size() >= 14) WAVES.removeFirst();
      WAVES.add(new Wave(center, start, style));
   }

   private static void attack(InteractionKeyMappingTriggered var0) {
      Minecraft var1 = Minecraft.getInstance();
      if (var0.isAttack() && var1.player != null && TrainMod.isHorn(var1.player.getMainHandItem())) {
         var0.setCanceled(true);
         var0.setSwingHand(false);
         if (!var1.player.getCooldowns().isOnCooldown(var1.player.getMainHandItem().getItem())) {
            PacketDistributor.sendToServer(new TrainNet.Action(0), new CustomPacketPayload[0]);
         }
      }
   }

   private static void tick(Post var0) {
      Minecraft var1 = Minecraft.getInstance();
      reset(var1);
      if (var1.player != null && var1.level != null) {
         if (var1.options.keyJump.isDown() && !jumpHeld && var1.player.getVehicle() instanceof TrainCar) {
            PacketDistributor.sendToServer(new TrainNet.Action(1), new CustomPacketPayload[0]);
         }

         jumpHeld = var1.options.keyJump.isDown();
         long var2 = System.nanoTime();
         ROUTES.values().removeIf(var2x -> var2x.until() < var2);
         ENGINES.values().removeIf(AbstractTickableSoundInstance::isStopped);
         if (var1.player.tickCount % 3 == 0) {
            for (TrainCar var5 : var1.level.getEntitiesOfClass(TrainCar.class, var1.player.getBoundingBox().inflate(78.0), var0x -> var0x.index() == 0)) {
               if (var5.rollingSpeed() > 0.025 && !ENGINES.containsKey(var5.getUUID())) {
                  TrainClient.PassSound var6 = new TrainClient.PassSound(var5, null, TrainClient.SoundLayer.ENGINE);
                  ENGINES.put(var5.getUUID(), var6);
                  var1.getSoundManager().play(var6);
               }

               if (var5.rollingSpeed() > 0.035) {
                  Vec3 var10 = Vec3.directionFromRotation(var5.getXRot(), var5.getYRot());
                  Vec3 var7 = var5.position().add(var10.scale(1.2)).add(0.0, 2.9, 0.0);
                  var1.level.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, var7.x, var7.y, var7.z, -var10.x * 0.09, 0.1, -var10.z * 0.09);
               }
            }
         }

         for (TrainClient.Bullet var9 : BULLETS) {
            if (!var9.startedSound && var2 >= var9.start - 120000000L && var2 < var9.end) {
               var9.startedSound = true;
               var1.getSoundManager().play(new TrainClient.PassSound(null, var9, TrainClient.SoundLayer.ROLLING));
               if (!var9.recorded) {
                  var1.getSoundManager().play(new TrainClient.PassSound(null, var9, TrainClient.SoundLayer.LIVE_HORN));
               }
            }
         }
      }
   }

   private static void render(RenderLevelStageEvent var0) {
      if (var0.getStage() == Stage.AFTER_PARTICLES) {
         Minecraft var1 = Minecraft.getInstance();
         reset(var1);
         skipHud = false;
         if (var1.player != null && var1.level != null) {
            long var2 = System.nanoTime();
            PORTALS.removeIf(var2x -> var2x.end < var2);
            BULLETS.removeIf(var2x -> var2x.end < var2);
            WAVES.removeIf(wave -> var2 - wave.start() >= wave.style().duration);
            PoseStack var4 = var0.getPoseStack();
            Vec3 var5 = var0.getCamera().getPosition();
            BufferSource var6 = var1.renderBuffers().bufferSource();
            var4.pushPose();
            var4.translate(-var5.x, -var5.y, -var5.z);

            for (TrainCar var8 : var1.level.getEntitiesOfClass(TrainCar.class, var1.player.getBoundingBox().inflate(86.0), var0x -> var0x.index() == 0)) {
               TrainClient.ActiveRoute var9 = ROUTES.get(var8.getUUID());
               if (var9 != null) {
                  rails(var6.getBuffer(TrainFX.SOLID), var4.last(), var9.path(), var8.distance());
               }
            }

            for (TrainClient.Bullet var26 : BULLETS) {
               double var32 = var26.ticks(var2);
               if (!(var32 < 0.0)) {
                  double var11 = var26.nose(var2).subtract(var26.center).dot(var26.axis);

                  for (int var13 = 0; var13 < 18; var13++) {
                     double var14 = var11 - 3.26 - var13 * 9.02;
                     double var16 = -24.0 - var14;
                     double var18 = 24.0 - var14;
                     if (!(var16 >= 3.27) && !(var18 <= -5.9)) {
                        Vec3 var20 = var26.center.add(var26.axis.scale(var14));
                        var4.pushPose();
                        var4.translate(var20.x, var20.y, var20.z);
                        var4.mulPose(Axis.YP.rotationDegrees(-TrainPath.yaw(var26.axis)));
                        TrainMesh.bullet(var6.getBuffer(TrainFX.SOLID), var4.last(), var13 == 0, var16, var18);
                        var4.popPose();
                     }
                  }
               }
            }

            var6.endBatch(TrainFX.SOLID);

            for (TrainClient.ActiveRoute var27 : ROUTES.values()) {
               guide(var6.getBuffer(TrainFX.LIGHT), var4.last(), var27.path(), var5, var2);
            }

            for (TrainClient.Portal var28 : PORTALS) {
               float var33 = (float)(var2 - var28.start) / 1.0E9F;
               float var10 = var28.size * Mth.clamp(Math.min(var33 * 5.2F, (float)(var28.end - var2) / 1.8E8F), 0.01F, 1.0F);
               TrainFX.portal(var6.getBuffer(TrainFX.LIGHT), var4.last(), var28.center, var28.axis, var10, var33);
            }

            if (target >= 0 && var2 < markUntil && TrainMod.isHorn(var1.player.getMainHandItem())) {
               Entity var24 = var1.level.getEntity(target);
               if (var24 != null && var24.isAlive()) {
                  float var29 = var0.getPartialTick().getGameTimeDeltaPartialTick(false);
                  Vec3 var34 = var24.getPosition(var29);
                  GROUND_MARK.update(var1.level, var34, var24.tickCount);
                  double var36 = Math.min(2.48, Math.max(0.83, var24.getBbWidth() * 0.89 + 0.38));
                  TrainFX.sigil(var6.getBuffer(TrainFX.LIGHT), var4.last(), GROUND_MARK, var34, var36, var2 % 10000000000L / 1.0E9 * 1.3);
               }
            }

            var6.endBatch(TrainFX.LIGHT);
            boolean impactFrame = inkAt == 0L ? hitUntil > var2 : var2 - inkAt < HornStrike.HIT_STOP_NS;
            if (impactFrame) {
               boolean firstFrame = inkAt == 0L;
               if (TrainFX.snapshot(var1, firstFrame)) {
                  if (firstFrame) inkAt = var2;
                  long age = var2 - inkAt;
                  int phase = age < 18_000_000L ? 0 : age < 126_000_000L ? 1 : 2;
                  skipHud = true;
                  TrainFX.hit(var6.getBuffer(TrainFX.INK), var0, hitPoint, phase, firstFrame);
                  var6.endBatch(TrainFX.INK);
               }
            } else if (WAVES.stream().anyMatch(wave -> var2 >= wave.start()) && TrainFX.snapshot(var1, true)) {
               for (Wave wave : WAVES) {
                  if (var2 < wave.start()) continue;
                  double age = (var2 - wave.start()) / (double) wave.style().duration;
                  double expansion = 1 - Math.pow(1 - age, wave.style().ease);
                  float strength = (float) (wave.style().strength * Math.pow(1 - age, .85));
                  TrainFX.sphere(var6.getBuffer(TrainFX.WAVE), var4.last(), var0.getCamera(),
                     wave.center(), .25 + wave.style().reach * expansion, strength);
               }
               var6.endBatch(TrainFX.WAVE);
            }

            var4.popPose();
         }
      }
   }

   private static void rails(VertexConsumer var0, Pose var1, TrainPath var2, double var3) {
      double var5 = Math.max(0.0, var3 - 14.700000000000001 + 0.6);
      double var7 = Math.min(var2.length() + 3.0, var3 + 4.0);

      for (double var9 = Math.ceil(var5 / 0.48) * 0.48; var9 < var7; var9 += 0.48) {
         Vec3 var11 = var2.at(var9).add(0.0, 0.093, 0.0);
         Vec3 var12 = var2.at(Math.min(var9 + 0.48, var7)).add(0.0, 0.093, 0.0);
         Vec3 var13 = var2.direction(var9);
         Vec3 var14 = new Vec3(var13.z, 0.0, -var13.x).normalize();

         for (int var18 : new int[]{-1, 1}) {
            Vec3 var19 = var14.scale(0.83 * var18);
            TrainFX.beam(var0, var1, var11.add(var19), var12.add(var19), var14.scale(0.052), 10464955, 255);
         }

         long var20 = Math.round(var9 / 0.48);
         if (var20 % 2L == 0L) {
            Vec3 var21 = var11.add(0.0, -0.022, 0.0);
            TrainFX.beam(var0, var1, var21.add(var14.scale(-1.12)), var21.add(var14.scale(1.12)), var13.scale(0.1), 6640192, 255);
         }
      }
   }

   private static void guide(VertexConsumer var0, Pose var1, TrainPath var2, Vec3 var3, long var4) {
      double var6 = var4 % 3000000000L / 1.0E9 * 2.1;

      for (double var8 = 0.0; var8 < var2.length(); var8++) {
         Vec3 var10 = var2.at(var8).add(0.0, 0.125, 0.0);
         if (!(var10.distanceToSqr(var3) > 9216.0)) {
            Vec3 var11 = var2.at(Math.min(var8 + 0.64, var2.length())).add(0.0, 0.125, 0.0);
            Vec3 var12 = var2.direction(var8);
            Vec3 var13 = new Vec3(var12.z, 0.0, -var12.x).normalize();
            int var14 = 112 + (int)(74.0 * (0.5 + 0.5 * Math.sin(var8 * 0.64 - var6 * 2.0)));

            for (int var18 : new int[]{-1, 1}) {
               Vec3 var19 = var13.scale(var18 * 1.11);
               TrainFX.beam(var0, var1, var10.add(var19), var11.add(var19), var13.scale(0.049), 16760419, var14);
            }

            if ((int)Math.round(var8 / 1.1) % 4 == 0) {
               Vec3 var26 = var10.add(var12.scale(0.42));

               for (int var34 : new int[]{-1, 1}) {
                  Vec3 var20 = var10.add(var13.scale(var34 * 0.37));
                  TrainFX.beam(var0, var1, var20, var26, var13.scale(0.035), 16769441, 177);
               }
            }
         }
      }

      for (double var23 : new double[]{0.0, var2.length()}) {
         Vec3 var24 = var2.at(var23).add(0.0, 0.14, 0.0);
         if (!(var24.distanceToSqr(var3) > 9216.0)) {
            Vec3 var25 = var2.direction(var23);
            Vec3 var27 = new Vec3(var25.z, 0.0, -var25.x);

            for (int var35 : new int[]{-1, 1}) {
               Vec3 var36 = var24.add(var27.scale(var35 * 1.85));
               TrainFX.beam(var0, var1, var36, var36.add(0.0, 0.88, 0.0), var25.scale(0.055), var23 == 0.0 ? 9754879 : 16751828, 179);
            }
         }
      }
   }

   private static void camera(ComputeCameraAngles var0) {
      double var1 = (System.nanoTime() - shakeAt) / 4.8E8;
      if (!(var1 < 0.0) && !(var1 >= 1.0)) {
         double var3 = (1.0 - var1) * (1.0 - var1) * shake;
         var0.setPitch(var0.getPitch() + (float)(Math.sin(var1 * 31.0) * var3 * 4.0));
         var0.setRoll(var0.getRoll() + (float)(Math.cos(var1 * 26.0) * var3 * 2.1));
      }
   }

   private static Vec3 trainAcoustic(TrainClient.Bullet var0, long var1, Vec3 var3, TrainClient.SoundLayer var4) {
      double var5 = var0.nose(var1).subtract(var0.center).dot(var0.axis);
      double var7 = Mth.clamp(var5, -24.0, 24.0);
      double var9 = Mth.clamp(var5 - 162.35999999999999, -24.0, 24.0);
      double var11 = var3.subtract(var0.center).dot(var0.axis);
      if (var4 == TrainClient.SoundLayer.LIVE_HORN) {
         var11 = var7;
      }

      if (var4 == TrainClient.SoundLayer.RECORDING) {
         var11 = Mth.lerp(0.6, var11, var7);
      }

      return var0.center.add(var0.axis.scale(Mth.clamp(var11, var9, var7)));
   }

   private record ActiveRoute(TrainPath path, long until) {
   }

   private static final class Bullet {
      final Vec3 center;
      final Vec3 axis;
      final long start;
      final long end;
      final boolean recorded;
      boolean startedSound;
      long stopAt;

      Bullet(Vec3 var1, Vec3 var2, long var3, long var5, boolean var7) {
         this.center = var1;
         this.axis = var2;
         this.start = var3;
         this.end = var5;
         this.recorded = var7;
      }

      double ticks(long now) {
         if (stopAt == 0L || now < stopAt) return (now - start) / 50_000_000.0;
         long afterHold = Math.max(0L, now - stopAt - HornStrike.HIT_STOP_NS);
         return HornStrike.HIT_TICK + afterHold / 50_000_000.0;
      }

      boolean held(long now) { return stopAt != 0L && now >= stopAt && now - stopAt < HornStrike.HIT_STOP_NS; }

      Vec3 nose(long var1) {
         double var3 = Math.max(-1.0, (this.ticks(var1) - 7.0) / 7.0);
         return this.center.add(this.axis.scale(24.0 * var3));
      }
   }

   private static final class CarRenderer extends EntityRenderer<TrainCar> {
      CarRenderer(Context var1) {
         super(var1);
         this.shadowRadius = 0.75F;
      }

      public ResourceLocation getTextureLocation(TrainCar var1) {
         return TrainMod.id("textures/unused.png");
      }

      public void render(TrainCar var1, float var2, float var3, PoseStack var4, MultiBufferSource var5, int var6) {
         float var7 = var1.distance();
         if (!(var7 < -2.0F)) {
            var4.pushPose();
            var4.mulPose(Axis.YP.rotationDegrees(-var2));
            var4.mulPose(Axis.XP.rotationDegrees(var1.getViewXRot(var3)));
            float var8 = Mth.clamp((var7 + 2.0F) / 4.0F, 0.02F, 1.0F);
            var4.scale(var8, var8, var8);
            VertexConsumer var9 = var5.getBuffer(TrainFX.SOLID);
            double var10 = var1.index() == 0 ? var7 / 0.43 : (var7 + var1.index() * 4.9) / 0.43;
            if (var1.index() == 0) {
               TrainMesh.locomotive(var9, var4.last(), var10);
            } else {
               TrainMesh.coach(var9, var4.last(), var1.index(), var10);
            }

            var4.popPose();
            super.render(var1, var2, var3, var4, var5, var6);
         }
      }
   }

   private static final class PassSound extends AbstractTickableSoundInstance {
      final TrainCar engine;
      final TrainClient.Bullet bullet;
      final ClientLevel soundLevel;
      final TrainClient.SoundLayer layer;

      PassSound(TrainCar var1, TrainClient.Bullet var2, TrainClient.SoundLayer var3) {
         super(switch (var3) {
            case ENGINE -> (SoundEvent)TrainMod.ENGINE_SOUND.get();
            case ROLLING -> (SoundEvent)TrainMod.BULLET_SOUND.get();
            case LIVE_HORN -> (SoundEvent)TrainMod.LIVE_HORN.get();
            case RECORDING -> (SoundEvent)TrainMod.ZOOM_SOUND.get();
         }, SoundSource.PLAYERS, RandomSource.create());
         this.engine = var1;
         this.bullet = var2;
         this.layer = var3;
         this.soundLevel = Minecraft.getInstance().level;
         this.looping = var3 == TrainClient.SoundLayer.ENGINE || var3 == TrainClient.SoundLayer.ROLLING;
         this.delay = 0;
         this.volume = 0.05F;
         Vec3 var4 = var1 != null
            ? var1.position()
            : TrainClient.trainAcoustic(var2, System.nanoTime(), Minecraft.getInstance().gameRenderer.getMainCamera().getPosition(), var3);
         this.x = var4.x;
         this.y = var4.y;
         this.z = var4.z;
      }

      public boolean canStartSilent() {
         return true;
      }

      public void tick() {
         Minecraft var1 = Minecraft.getInstance();
         long var2 = System.nanoTime();
         if (var1.player != null
            && var1.level == this.soundLevel
            && (this.engine == null || !this.engine.isRemoved() && !(this.engine.rollingSpeed() < 0.013))
            && (this.bullet == null || var2 < this.bullet.end + (this.layer == TrainClient.SoundLayer.RECORDING ? 7000000000L : 0L))) {
            Vec3 var4 = var1.gameRenderer.getMainCamera().getPosition();
            Vec3 var5 = this.engine != null ? this.engine.position() : TrainClient.trainAcoustic(this.bullet, var2, var4, this.layer);
            Vec3 var6 = this.engine != null
               ? Vec3.directionFromRotation(0.0F, this.engine.getYRot()).scale(this.engine.rollingSpeed() * 20.0F)
               : this.bullet.held(var2) ? Vec3.ZERO : this.bullet.axis.scale(68.57142857142857);
            double var7 = var6.dot(var4.subtract(var5).normalize());
            double var9 = this.bullet != null ? 95.0 : 48.0;
            float var11 = (float)Mth.clamp(var9 / (var9 - var7), 0.62, 1.66);
            if (this.layer == TrainClient.SoundLayer.RECORDING) {
               this.pitch = 1.0F;
               double var12 = Math.max(0.0, (var2 - this.bullet.end) / 1.0E9);
               this.volume = (float)(1.8 / (1.0 + var12 * 0.18));
            } else {
               this.pitch = Mth.lerp(0.72F, this.pitch, var11 * (this.engine != null ? 0.93F : 0.94F));

               this.volume = switch (this.layer) {
                  case ENGINE -> Mth.clamp(this.engine.rollingSpeed() * 1.75F, 0.1F, 0.7F);
                  case ROLLING -> {
                     double var20 = this.bullet.nose(var2).subtract(this.bullet.center).dot(this.bullet.axis);
                     double var14 = var5.subtract(this.bullet.center).dot(this.bullet.axis);
                     double var16 = 0.82 + 0.18 * Math.cos((var20 - var14) * Math.PI * 4.0 / 9.02);
                     double var18 = Mth.clamp((this.bullet.end - var2) / 2.0E8, 0.0, 1.0);
                     yield (float)((this.bullet.recorded ? 0.62 : 1.47) * var16 * var18);
                  }
                  case LIVE_HORN -> 2.25F;
                  case RECORDING -> 0.0F;
               };
            }

            this.x = var5.x;
            this.y = var5.y;
            this.z = var5.z;
         } else {
            this.stop();
         }
      }
   }

   private record Portal(Vec3 center, Vec3 axis, float size, long start, long end) {
   }

   private static enum SoundLayer {
      ENGINE,
      ROLLING,
      LIVE_HORN,
      RECORDING;
   }

   private enum WaveStyle {
      PORTAL(960_000_000L, 9, .42, 1.65),
      STRIKE(650_000_000L, 13, 1.45, 1.3);

      final long duration;
      final double reach;
      final double strength;
      final double ease;

      WaveStyle(long duration, double reach, double strength, double ease) {
         this.duration = duration;
         this.reach = reach;
         this.strength = strength;
         this.ease = ease;
      }
   }

   private record Wave(Vec3 center, long start, WaveStyle style) {}

}
