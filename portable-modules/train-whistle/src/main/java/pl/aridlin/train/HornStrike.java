package pl.aridlin.train;

import java.util.HashMap;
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
import net.minecraft.world.entity.LivingEntity;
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
   private static final double TRAIN_HALF_WIDTH = 1.26;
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

   private static boolean canUse(ServerPlayer owner, ItemStack horn) {
      return owner.isAlive() && !owner.isSpectator() && TrainMod.isHorn(horn);
   }

   private static boolean canTarget(ServerPlayer owner, LivingEntity target) {
      return target != owner && target.isAlive() && target.isAttackable() && !target.isInvulnerable()
         && !target.isSpectator() && !target.isPassenger() && !target.isVehicle()
         && (!(target instanceof ServerPlayer player) || (!player.getAbilities().invulnerable && owner.canHarmPlayer(player)));
   }

   static void aim(ServerPlayer owner) {
      if (!canUse(owner, owner.getMainHandItem())) return;
      var level = owner.serverLevel();
      Vec3 eye = owner.getEyePosition();
      double range = 38;
      HitResult block = owner.pick(range, 1, false);
      if (block.getType() == Type.BLOCK) range = eye.distanceTo(block.getLocation());

      Vec3 ray = owner.getLookAngle().scale(range);
      EntityHitResult hit = ProjectileUtil.getEntityHitResult(owner, eye, eye.add(ray),
         owner.getBoundingBox().expandTowards(ray).inflate(1),
         entity -> entity instanceof LivingEntity living && canTarget(owner, living), range * range);
      if (hit == null) {
         MARKS.remove(owner.getUUID());
         TrainNet.mark(owner, -1);
         return;
      }

      Entity target = hit.getEntity();
      MARKS.put(owner.getUUID(), new Mark(target.getUUID(), level.dimension(), owner.server.getTickCount() + MARK_TIME));
      TrainNet.mark(owner, target.getId());
   }

   static void fire(ServerPlayer owner) {
      ItemStack horn = owner.getMainHandItem();
      if (!canUse(owner, horn) || owner.getCooldowns().isOnCooldown(horn.getItem())) return;

      Mark mark = MARKS.remove(owner.getUUID());
      TrainNet.mark(owner, -1);
      ServerLevel level = owner.serverLevel();
      if (mark == null || !mark.level().equals(level.dimension()) || mark.expires() < owner.server.getTickCount()
         || !(level.getEntity(mark.target()) instanceof LivingEntity target) || !canTarget(owner, target)
         || target.distanceToSqr(owner) > 2304 || SHOTS.containsKey(target.getUUID())) {
         TrainService.message(owner, "no_target");
         return;
      }

      Vec3 heading = TrainPath.horizontal(target.position().subtract(owner.position()));
      Vec3 axis = new Vec3(-heading.z, 0, heading.x);
      Vec3 hit = target.position().add(0, target.getBbHeight() * .5, 0);
      Vec3 entrance = hit.subtract(axis.scale(PORTAL_DISTANCE));
      Vec3 exit = hit.add(axis.scale(PORTAL_DISTANCE));
      if (!level.hasChunkAt(BlockPos.containing(entrance)) || !level.hasChunkAt(BlockPos.containing(exit))) {
         TrainService.message(owner, "unloaded");
         return;
      }

      boolean lethal = horn.is(TrainMod.CREATIVE_HORN.get());
      owner.getCooldowns().addCooldown(horn.getItem(), 70);
      Shot shot = new Shot(owner, target, level, hit, axis, owner.server.getTickCount() + PORTAL_LEAD, lethal);
      if (shot.canDodge() && target instanceof ServerPlayer player) {
         TrainService.message(player, "horn_dodge_warning");
      } else {
         target.setDeltaMovement(Vec3.ZERO);
         target.hurtMarked = true;
      }
      SHOTS.put(target.getUUID(), shot);
      TrainNet.portal(level, entrance, axis, 1.72F, PORTAL_LEAD + TAIL_TICKS + 6);
      TrainNet.bullet(level, hit, axis, PORTAL_LEAD, RUN_TICKS, recorded(horn));
      horn.hurtAndBreak(1, owner, net.minecraft.world.entity.EquipmentSlot.MAINHAND);
   }

   static void tick(MinecraftServer server, int tick) {
      MARKS.values().removeIf(mark -> tick >= mark.expires());
      var shots = SHOTS.values().iterator();
      while (shots.hasNext()) {
         Shot shot = shots.next();
         int elapsed = tick - shot.launch();
         if (elapsed == HIT_TICK && shot.target().level() == shot.level()
            && !shot.player().isRemoved() && shot.player().level() == shot.level()
            && canTarget(shot.player(), shot.target())
            && (!shot.canDodge() || isInTrainPath(shot))) {
            impact(shot);
         }
         if (elapsed == HIT_TICK + HIT_STOP_TICKS + 2) {
            TrainNet.portal(shot.level(), shot.hit().add(shot.axis().scale(PORTAL_DISTANCE)), shot.axis(), 1.72F, RUN_TICKS - elapsed + 6);
         }
         if (elapsed >= RUN_TICKS + 1) shots.remove();
      }
   }

   private static boolean isInTrainPath(Shot shot) {
      var bounds = shot.target().getBoundingBox();
      Vec3 relative = bounds.getCenter().subtract(shot.hit());
      Vec3 axis = shot.axis();
      double halfX = bounds.getXsize() * .5;
      double halfZ = bounds.getZsize() * .5;
      double alongExtent = Math.abs(axis.x) * halfX + Math.abs(axis.z) * halfZ;
      double sidewaysExtent = Math.abs(axis.z) * halfX + Math.abs(axis.x) * halfZ;
      double sideways = relative.x * axis.z - relative.z * axis.x;
      return Math.abs(relative.dot(axis)) < PORTAL_DISTANCE + alongExtent
         && Math.abs(sideways) < TRAIN_HALF_WIDTH + sidewaysExtent
         && bounds.maxY > shot.hit().y - .55 && bounds.minY < shot.hit().y + 1.06;
   }

   private static void impact(Shot shot) {
      LivingEntity target = shot.target();
      var level = shot.level();
      var damage = level.damageSources().playerAttack(shot.player());
      boolean silent = target.isSilent();
      if (shot.lethal()) target.setSilent(true);
      dropping = shot;
      boolean hit;
      try {
         hit = target.hurt(damage, shot.lethal() ? 1_000_000f : 20f);
      } finally {
         dropping = null;
         target.setSilent(silent);
      }
      if (!hit) return;
      if (shot.lethal() && target.isDeadOrDying() && !(target instanceof ServerPlayer)) {
         target.discard();
      } else if (target.isAlive()) {
         target.setDeltaMovement(shot.axis().scale(2.4).add(0, .62, 0));
         target.hurtMarked = true;
         target.hasImpulse = true;
      }
      TrainNet.impact(level, shot.hit());
      TrainService.sound(level, shot.hit(), TrainMod.IMPACT_SOUND.get(), 2.2F, .98F);
   }

   static void hold(Pre event) {
      Entity target = event.getEntity();
      if (target.level().isClientSide) return;
      Shot shot = SHOTS.get(target.getUUID());
      if (shot != null && !shot.canDodge() && shot.target() == target && target.level() == shot.level()
         && shot.player().level() == shot.level() && canTarget(shot.player(), shot.target())
         && shot.level().getServer().getTickCount() <= shot.launch() + HIT_TICK) {
         event.setCanceled(true);
      }
   }

   static void drops(LivingDropsEvent var0) {
      if (dropping != null && var0.getEntity() == dropping.target()) {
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

   private record Shot(ServerPlayer player, LivingEntity target, ServerLevel level, Vec3 hit, Vec3 axis, int launch, boolean lethal) {
      boolean canDodge() {
         return !lethal && target instanceof ServerPlayer;
      }
   }
}
