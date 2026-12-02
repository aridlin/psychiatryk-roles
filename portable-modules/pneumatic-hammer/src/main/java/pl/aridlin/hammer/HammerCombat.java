package pl.aridlin.hammer;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StainedGlassBlock;
import net.minecraft.world.level.block.StainedGlassPaneBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult.Type;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.living.LivingEvent.LivingJumpEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent.Pre;
import net.neoforged.neoforge.event.tick.ServerTickEvent.Post;

final class HammerCombat {
   static final int WINDUP = 14;
   static final int RECOVERY = 15;
   static final int HIT_STOP = 2;
   private static final int LIGHT_HIT_COOLDOWN = 8;
   private static final double LIGHT_HIT_KNOCKBACK = 0.25;
   private static final double BLAST_JUMP_SPEED = 1.35;
   private static final int BLAST_JUMP_WINDOW = WINDUP + 3;
   private static final float DEAD_STOP_DAMAGE = 18.0F;
   private static final ResourceKey<Enchantment> DEAD_STOP = ResourceKey.create(Registries.ENCHANTMENT, HammerMod.id("dead_stop"));
   static final double WAVE_RADIUS = 12.0;
   static final double WAVE_STEP = 1.0;
   private static final double REACH = 5.0;
   private static final int MAX_GLASS = 256;
   private static final int MAX_GLASS_PARTICLE_BLOCKS = 40;
   private static final TagKey<Block> GLASS = TagKey.create(Registries.BLOCK, ResourceLocation.parse("c:glass_blocks"));
   private static final TagKey<Block> PANES = TagKey.create(Registries.BLOCK, ResourceLocation.parse("c:glass_panes"));
   private static final Map<UUID, HammerCombat.Swing> SWINGS = new HashMap<>();
   private static final Map<UUID, HammerCombat.HeldHit> HIT_STOPS = new HashMap<>();
   private static final Map<ServerPlayer, Jump> JUMPS = new WeakHashMap<>();
   private static final ArrayList<HammerCombat.Wave> WAVES = new ArrayList<>();

   static boolean swinging(ServerPlayer var0) {
      return SWINGS.containsKey(var0.getUUID());
   }

   static void jump(LivingJumpEvent event) {
      if (event.getEntity() instanceof ServerPlayer player && HammerMod.isHammer(player.getMainHandItem())) {
         JUMPS.put(player, new Jump(player.serverLevel(), player.server.getTickCount()));
      }
   }

   static boolean hasDeadStop(ItemStack hammer) {
      return EnchantmentHelper.getEnchantmentsForCrafting(hammer).entrySet().stream()
         .anyMatch(entry -> entry.getIntValue() > 0 && entry.getKey().is(DEAD_STOP));
   }

   static void attack(ServerPlayer var0) {
      ItemStack var1 = var0.getMainHandItem();
      if (var0.isAlive()
         && !var0.isSpectator()
         && !var0.isUsingItem()
         && HammerMod.isHammer(var1)
         && HammerMod.pressure(var1) >= HammerMod.FULL
         && !swinging(var0)
         && !var0.getCooldowns().isOnCooldown(var1.getItem())) {
         SWINGS.put(var0.getUUID(), new HammerCombat.Swing(var0, var1, var0.serverLevel(), var0.server.getTickCount() + WINDUP));
         var0.getCooldowns().addCooldown(var1.getItem(), WINDUP + HIT_STOP + RECOVERY);
         Vec3 eyes = var0.getEyePosition();
         HammerMod.sound(var0.level(), eyes, SoundEvents.BREEZE_WHIRL, 1.2F, 0.61F);
         HammerNet.around(var0, HammerNet.SWING, eyes, -1);
      }
   }

   static void melee(AttackEntityEvent event) {
      ItemStack hammer = event.getEntity().getMainHandItem();
      if (!HammerMod.isHammer(hammer)) return;

      event.setCanceled(true);
      if (!(event.getEntity() instanceof ServerPlayer player)) return;

      if (HammerMod.pressure(hammer) >= HammerMod.FULL) {
         attack(player);
         return;
      }
      if (!player.isAlive() || player.isSpectator() || player.isUsingItem() || swinging(player)
         || player.getCooldowns().isOnCooldown(hammer.getItem())
         || !(event.getTarget() instanceof LivingEntity target) || !target.isAlive() || target.isSpectator()
         || !target.isAttackable() || target == player.getVehicle()
         || (target instanceof ServerPlayer opponent && !player.canHarmPlayer(opponent))
         || !player.canInteractWithEntity(target, 0) || !player.hasLineOfSight(target)) return;

      Vec3 forward = Vec3.directionFromRotation(0, player.getYRot());
      Vec3 previousVelocity = target.getDeltaMovement();
      target.knockback(LIGHT_HIT_KNOCKBACK, -forward.x, -forward.z);
      if (!previousVelocity.equals(target.getDeltaMovement()) && target instanceof ServerPlayer) {
         target.hurtMarked = true;
      }
      player.getCooldowns().addCooldown(hammer.getItem(), LIGHT_HIT_COOLDOWN);
      hammer.hurtAndBreak(1,player,net.minecraft.world.entity.EquipmentSlot.MAINHAND);
      HammerMod.sound(player.level(), target.position(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, 0.55F, 1.15F);
   }

   static void tick(Post var0) {
      int var1 = var0.getServer().getTickCount();
      Iterator var2 = SWINGS.values().iterator();

      while (var2.hasNext()) {
         HammerCombat.Swing var3 = (HammerCombat.Swing)var2.next();
         ServerPlayer var4 = var3.player();
         if (!var4.isAlive() || var4.isRemoved() || var4.level() != var3.level() || var4.getMainHandItem() != var3.weapon()) {
            var2.remove();
         } else if (var1 >= var3.impact()) {
            var2.remove();
            HammerMod.pressure(var3.weapon(), 0);
            impact(var4, var3.weapon(), var1);
            var3.weapon().hurtAndBreak(1,var4,net.minecraft.world.entity.EquipmentSlot.MAINHAND);
         }
      }

      Iterator var7 = HIT_STOPS.values().iterator();

      while (var7.hasNext()) {
         HammerCombat.HeldHit var8 = (HammerCombat.HeldHit)var7.next();
         if (var1 >= var8.launch()) {
            var7.remove();
            LivingEntity var5 = var8.target();
            if (var5.isAlive() && var5.level() == var8.player().level()) {
               finishHit(var8);
            }
         }
      }

      WAVES.removeIf(var1x -> {
         if (var1 < var1x.start()) {
            return false;
         } else {
            double var2x = (var1 - var1x.start() + 1) * 1.0;
            pushWave(var1x, Math.min(12.0, var2x));
            return var2x >= 12.0;
         }
      });
   }

   private static void finishHit(HeldHit hit) {
      LivingEntity target = hit.target();
      var damageSource = hit.player().damageSources().playerAttack(hit.player());
      if (hit.deadStop()) {
         if (target.hurt(damageSource, DEAD_STOP_DAMAGE)) launch(target, Vec3.ZERO);
         return;
      }

      float damage = hit.sharpness() > 0 ? 6.0F + 2.4F * hit.sharpness() : Math.min(6.0F, target.getHealth() - 1.0F);
      if (damage > 0.0F) target.hurt(damageSource, damage);
      launch(target, hit.velocity());
   }

   private static void impact(ServerPlayer var0, ItemStack hammer, int var1) {
      ServerLevel var2 = var0.serverLevel();
      Vec3 var3 = var0.getEyePosition();
      Vec3 var4 = var0.getLookAngle();
      HitResult var5 = var0.pick(5.0, 1.0F, false);
      double var6 = var5.getType() == Type.BLOCK ? var3.distanceTo(var5.getLocation()) : 5.0;
      EntityHitResult var9 = CombatTrace.find(var0, var3, var3.add(var4.scale(var6)), .48, REACH,
         target -> CombatTrace.targetable(var0, target));
      Vec3 launch = horizontal(var4).scale(2.8).add(0.0, 1.05, 0.0);
      EntityHitResult cover = PocketBarricade.panelAlong(var0, var3, var3.add(var4.scale(var6)));
      if (cover != null && (var9 == null || var3.distanceToSqr(cover.getLocation()) < var3.distanceToSqr(var9.getLocation()))
         && cover.getEntity() instanceof PocketBarricade.Panel panel) {
         Vec3 contact = cover.getLocation();
         if (panel.detach(var0, contact, launch)) {
            gong(var2, contact);
            HammerNet.around(var0, HammerNet.GLASS, contact, -1);
         } else {
            HammerNet.around(var0, HammerNet.MISS, contact, -1);
         }
         return;
      }
      if (var9 != null && var9.getEntity() instanceof LivingEntity var14) {
         Vec3 var16 = var9.getLocation();
         boolean deadStop = hasDeadStop(hammer);
         Vec3 velocity = deadStop ? Vec3.ZERO : launch;
         int sharpness = var0.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolder(Enchantments.SHARPNESS)
            .map(enchantment -> Math.min(5, EnchantmentHelper.getItemEnchantmentLevel(enchantment, hammer))).orElse(0);
         HIT_STOPS.putIfAbsent(var14.getUUID(), new HammerCombat.HeldHit(var0, var14, var1 + HIT_STOP, velocity, deadStop, sharpness));
         gong(var2, var16);
         var2.sendParticles(ParticleTypes.CRIT, var16.x, var16.y, var16.z, 26, 0.24, 0.25, 0.24, 0.48);
         HammerNet.around(var0, 1, var16, var14.getId());
      } else if (var5 instanceof BlockHitResult var10 && var5.getType() == Type.BLOCK) {
         BlockPos var15 = var10.getBlockPos();
         Vec3 var12 = var10.getLocation();
         BlockState var13 = var2.getBlockState(var15);
         if (isGlass(var13)) {
            if (shatter(var0, var15) > 0) {
               var2.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, var13),
                  var12.x, var12.y, var12.z, 28, .28, .21, .28, .32);
               HammerMod.sound(var2, var12, SoundEvents.AMETHYST_CLUSTER_BREAK, 1.8F, 0.54F);
               HammerMod.sound(var2, var12, HammerMod.STRIKE_REVERB.get(), 0.42F, 1.2F);
               HammerNet.around(var0, 3, var12, -1);
            } else {
               HammerNet.around(var0, 4, var12, -1);
            }
         } else {
            gong(var2, var12);
            HammerMod.sound(var2, var12, (SoundEvent)SoundEvents.GENERIC_EXPLODE.value(), 0.79F, 0.52F);
            var2.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, var13), var12.x, var12.y, var12.z, 35, 0.35, 0.17, 0.35, 0.38);
            var2.sendParticles(ParticleTypes.POOF, var12.x, var12.y + 0.15, var12.z, 25, 0.45, 0.12, 0.45, 0.2);
            WAVES.add(new HammerCombat.Wave(var0, var2, var12, var1 + HIT_STOP, new HashSet<>()));
            HammerNet.around(var0, 2, var12, -1);
            blastJump(var0, var10, var1);
         }
      } else {
         HammerMod.sound(var2, var3, SoundEvents.FIRE_EXTINGUISH, 0.85F, 0.69F);
         HammerNet.around(var0, 4, var3.add(var4.scale(2.0)), -1);
      }
   }

   private static void blastJump(ServerPlayer player, BlockHitResult hit, int tick) {
      Jump jump = JUMPS.get(player);
      if (jump == null || jump.level() != player.level() || tick - jump.tick() > BLAST_JUMP_WINDOW
         || player.isPassenger() || player.isFallFlying() || player.getAbilities().flying
         || hit.getDirection() != Direction.UP) return;

      Vec3 below = player.position().subtract(hit.getLocation());
      if (below.y < -0.05 || below.y > 2.75 || below.horizontalDistanceSqr() > 0.9 * 0.9) return;

      JUMPS.remove(player);
      // Use vanilla's wind-charge impulse protection, measured from the launch height.
      player.onExplosionHit(null);
      player.setIgnoreFallDamageFromCurrentImpulse(true);
      player.resetFallDistance();
      Vec3 velocity = player.getDeltaMovement();
      launch(player, new Vec3(velocity.x, Math.max(velocity.y, BLAST_JUMP_SPEED), velocity.z));
   }

   private static void gong(ServerLevel var0, Vec3 var1) {
      HammerMod.sound(var0, var1, HammerMod.STRIKE.get(), 2.25F, 1.0F);
      HammerMod.sound(var0, var1, HammerMod.STRIKE_REVERB.get(), 0.69F, 0.96F);
   }

   private static boolean isGlass(BlockState var0) {
      return var0.is(GLASS)
         || var0.is(PANES)
         || var0.is(Blocks.GLASS)
         || var0.is(Blocks.GLASS_PANE)
         || var0.is(Blocks.TINTED_GLASS)
         || var0.getBlock() instanceof StainedGlassBlock
         || var0.getBlock() instanceof StainedGlassPaneBlock;
   }

   private static int shatter(ServerPlayer var0, BlockPos var1) {
      ServerLevel var2 = var0.serverLevel();
      ArrayDeque var3 = new ArrayDeque();
      HashSet var4 = new HashSet();
      var3.add(var1);
      var4.add(var1);
      int var5 = 0;

      while (!var3.isEmpty() && var5 < MAX_GLASS) {
         BlockPos var6 = (BlockPos)var3.removeFirst();
         if (!var2.hasChunkAt(var6)) continue;
         BlockState glass = var2.getBlockState(var6);
         if (isGlass(glass) && var0.mayInteract(var2, var6) && var0.gameMode.destroyBlock(var6)) {
            var5++;
            if (var5 <= MAX_GLASS_PARTICLE_BLOCKS) {
               var2.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, glass),
                  var6.getX() + .5, var6.getY() + .5, var6.getZ() + .5, 5, .31, .31, .31, .18);
            }

            for (Direction var10 : Direction.values()) {
               BlockPos var11 = var6.relative(var10);
               if (var4.add(var11)) {
                  var3.addLast(var11);
               }
            }
         }
      }

      return var5;
   }

   private static void pushWave(HammerCombat.Wave var0, double var1) {
      Vec3 var3 = var0.center();
      AABB var4 = new AABB(var3.x - var1, var3.y - 1.75, var3.z - var1, var3.x + var1, var3.y + 3.25, var3.z + var1);

      for (Entity var6 : var0.world().getEntities(var0.player(), var4, var0x -> var0x instanceof LivingEntity || var0x instanceof ItemEntity)) {
         if (!var6.isSpectator() && var0.player().getVehicle() != var6 && !(var6 instanceof ServerPlayer var7 && !var0.player().canHarmPlayer(var7))) {
            Vec3 var13 = var6.position().subtract(var3);
            double var8 = var13.horizontalDistance();
            if (!(var8 > var1) && var0.pushed().add(var6.getUUID())) {
               double var10 = 1.22 + 1.1 * (1.0 - var8 / 12.0);
               Vec3 var12 = var8 > 0.025 ? horizontal(var13) : horizontal(var0.player().getLookAngle()).reverse();
               launch(var6, var12.scale(var10).add(0.0, 0.52 + 0.2 * (1.0 - var8 / 12.0), 0.0));
            }
         }
      }
   }

   private static Vec3 horizontal(Vec3 var0) {
      return new Vec3(var0.x, 0.0, var0.z).normalize();
   }

   private static void launch(Entity var0, Vec3 var1) {
      var0.setDeltaMovement(var1);
      var0.hurtMarked = true;
      if (var0 instanceof ServerPlayer var2) {
         var2.connection.send(new ClientboundSetEntityMotionPacket(var2));
      }
   }

   static void holdTarget(Pre var0) {
      Entity var1 = var0.getEntity();
      if (!var1.level().isClientSide && !(var1 instanceof ServerPlayer) && !HIT_STOPS.isEmpty()) {
         if (HIT_STOPS.containsKey(var1.getUUID())) {
            var0.setCanceled(true);
         }
      }
   }

   static void stop(ServerStoppedEvent var0) {
      SWINGS.clear();
      HIT_STOPS.clear();
      JUMPS.clear();
      WAVES.clear();
   }

   private record HeldHit(ServerPlayer player, LivingEntity target, int launch, Vec3 velocity, boolean deadStop, int sharpness) {
   }

   private record Swing(ServerPlayer player, ItemStack weapon, ServerLevel level, int impact) {
   }

   private record Jump(ServerLevel level, int tick) {
   }

   private record Wave(ServerPlayer player, ServerLevel world, Vec3 center, int start, Set<UUID> pushed) {
   }
}
