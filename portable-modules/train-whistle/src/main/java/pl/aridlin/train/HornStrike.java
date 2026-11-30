package pl.aridlin.train;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult.Type;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent.Pre;

final class HornStrike {
   private static final String RECORDED_SOUND = "RecordedHorn";
   private static final int MARK_TIME = 900;
   static final int PORTAL_LEAD = 8;
   static final int HIT_TICK = 7;
   static final long HIT_STOP_NS = 180_000_000L;
   private static final int HIT_STOP_TICKS = 4;
   static final double PORTAL_DISTANCE = 24.0;
   static final int BULLET_CARS = 18;
   static final double BULLET_PITCH = 9.02;
   static final double BULLET_LENGTH = 162.35999999999999;
   static final int TAIL_TICKS = (int)Math.ceil(47.355);
   static final int RUN_TICKS = HIT_TICK * 2 + TAIL_TICKS + HIT_STOP_TICKS + 2;
   private static final Map<UUID, HornStrike.Mark> MARKS = new HashMap<>();
   private static final Map<UUID, HornStrike.Shot> SHOTS = new HashMap<>();
   private static HornStrike.Shot dropping;

   static boolean recorded(ItemStack var0) {
      return ((CustomData)var0.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY)).copyTag().getBoolean("RecordedHorn");
   }

   static void toggleSound(ServerPlayer var0) {
      ItemStack var1 = var0.getMainHandItem();
      CompoundTag var2 = ((CustomData)var1.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY)).copyTag();
      boolean var3 = !var2.getBoolean("RecordedHorn");
      if (var3) {
         var2.putBoolean("RecordedHorn", true);
      } else {
         var2.remove("RecordedHorn");
      }

      if (var2.isEmpty()) {
         var1.remove(DataComponents.CUSTOM_DATA);
      } else {
         var1.set(DataComponents.CUSTOM_DATA, CustomData.of(var2));
      }

      TrainService.message(var0, var3 ? "sound_recording" : "sound_simulated");
   }

   static void aim(ServerPlayer var0) {
      ServerLevel var1 = var0.serverLevel();
      Vec3 var2 = var0.getEyePosition();
      double var3 = 38.0;
      HitResult var5 = var0.pick(var3, 1.0F, false);
      if (var5.getType() == Type.BLOCK) {
         var3 = var2.distanceTo(var5.getLocation());
      }

      Vec3 var6 = var0.getLookAngle().scale(var3);
      EntityHitResult var7 = ProjectileUtil.getEntityHitResult(
         var0,
         var2,
         var2.add(var6),
         var0.getBoundingBox().expandTowards(var6).inflate(1.0),
         var0x -> var0x instanceof Mob var1x
            && var1x.isAlive()
            && !var1x.isInvulnerable()
            && !var0x.isSpectator()
            && !var0x.isPassenger()
            && !var0x.isVehicle(),
         var3 * var3
      );
      if (var7 == null) {
         MARKS.remove(var0.getUUID());
         TrainNet.mark(var0, -1);
      } else {
         Entity var8 = var7.getEntity();
         MARKS.put(var0.getUUID(), new HornStrike.Mark(var8.getUUID(), var1.dimension(), var0.server.getTickCount() + 900));
         TrainNet.mark(var0, var8.getId());
      }
   }

   static void fire(ServerPlayer var0) {
      ItemStack var1 = var0.getMainHandItem();
      if (var1.is(TrainMod.HORN.get()) && !var0.getCooldowns().isOnCooldown(var1.getItem())) {
         HornStrike.Mark var2 = MARKS.remove(var0.getUUID());
         TrainNet.mark(var0, -1);
         ServerLevel var3 = var0.serverLevel();
         if (var2 != null
            && var2.level().equals(var3.dimension())
            && var2.expires() >= var0.server.getTickCount()
            && var3.getEntity(var2.target()) instanceof Mob var4
            && var4.isAlive()
            && !var4.isInvulnerable()
            && !var4.isPassenger()
            && !var4.isVehicle()
            && !(var4.distanceToSqr(var0) > 2304.0)
            && !SHOTS.containsKey(var4.getUUID())) {
            Vec3 var11 = TrainPath.horizontal(var4.position().subtract(var0.position()));
            Vec3 var6 = new Vec3(-var11.z, 0.0, var11.x);
            Vec3 var7 = var4.position().add(0.0, var4.getBbHeight() * 0.5, 0.0);
            Vec3 var8 = var7.subtract(var6.scale(24.0));
            Vec3 var9 = var7.add(var6.scale(24.0));
            if (var3.hasChunkAt(BlockPos.containing(var8)) && var3.hasChunkAt(BlockPos.containing(var9))) {
               var0.getCooldowns().addCooldown(var1.getItem(), 70);
               var4.setDeltaMovement(Vec3.ZERO);
               HornStrike.Shot var10 = new HornStrike.Shot(var0, var4, var3, var7, var6, var0.server.getTickCount() + 8);
               SHOTS.put(var4.getUUID(), var10);
               TrainNet.portal(var3, var8, var6, 1.72F, 8 + TAIL_TICKS + 6);
               TrainNet.bullet(var3, var7, var6, 8, RUN_TICKS, recorded(var1));
            } else {
               TrainService.message(var0, "unloaded");
            }
         } else {
            TrainService.message(var0, "no_target");
         }
      }
   }

   static void tick(MinecraftServer var0, int var1) {
      MARKS.values().removeIf(var1x -> var1 >= var1x.expires());
      Iterator var2 = SHOTS.values().iterator();

      while (var2.hasNext()) {
         HornStrike.Shot var3 = (HornStrike.Shot)var2.next();
         int var4 = var1 - var3.launch();
         if (var4 == 7 && var3.mob().isAlive() && var3.mob().level() == var3.level()) {
            impact(var3);
         }

         if (var4 == HIT_TICK + HIT_STOP_TICKS + 2) {
            TrainNet.portal(var3.level(), var3.hit().add(var3.axis().scale(24.0)), var3.axis(), 1.72F, RUN_TICKS - var4 + 6);
         }

         if (var4 >= RUN_TICKS + 1) {
            var2.remove();
         }
      }
   }

   private static void impact(HornStrike.Shot var0) {
      Mob var1 = var0.mob();
      boolean var2 = var1.isSilent();
      var1.setSilent(true);
      dropping = var0;

      try {
         var1.hurt(var0.level().damageSources().playerAttack(var0.player()), Float.MAX_VALUE);
         if (var1.isDeadOrDying()) {
            var1.discard();
            TrainNet.impact(var0.level(), var0.hit());
            TrainService.sound(var0.level(), var0.hit(), TrainMod.IMPACT_SOUND.get(), 2.2F, 0.98F);
         }
      } finally {
         dropping = null;
         if (var1.isAlive()) {
            var1.setSilent(var2);
         }
      }
   }

   static void hold(Pre var0) {
      Entity var1 = var0.getEntity();
      if (!var1.level().isClientSide && !SHOTS.isEmpty()) {
         HornStrike.Shot var2 = SHOTS.get(var1.getUUID());
         if (var2 != null && var2.mob() == var1 && var2.level().getServer().getTickCount() <= var2.launch() + 7) {
            var0.setCanceled(true);
         }
      }
   }

   static void drops(LivingDropsEvent var0) {
      if (dropping != null && var0.getEntity() == dropping.mob()) {
         for (ItemEntity var2 : var0.getDrops()) {
            double var3 = var2.getRandom().nextDouble() * 0.42 - 0.21;
            Vec3 var5 = dropping.axis();
            var2.setDeltaMovement(
               var5.scale(2.2 + var2.getRandom().nextDouble() * 0.65).add(-var5.z * var3, 0.4 + var2.getRandom().nextDouble() * 0.42, var5.x * var3)
            );
         }
      }
   }

   static void clear() {
      MARKS.clear();
      SHOTS.clear();
      dropping = null;
   }

   private record Mark(UUID target, ResourceKey<Level> level, int expires) {
   }

   private record Shot(ServerPlayer player, Mob mob, ServerLevel level, Vec3 hit, Vec3 axis, int launch) {
   }
}
