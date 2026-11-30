package pl.aridlin.evidence;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.Map.Entry;
import java.util.function.BiFunction;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.vehicle.VehicleEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.piston.PistonStructureResolver;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.CommandEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent.Pre;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent.Open;
import net.neoforged.neoforge.event.entity.player.PlayerEvent.Clone;
import net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickItem;
import net.neoforged.neoforge.event.level.BlockEvent.BreakEvent;
import net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent.Detonate;
import net.neoforged.neoforge.event.level.PistonEvent.PistonMoveType;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent.Post;
import net.neoforged.neoforge.network.PacketDistributor;
import pl.aridlin.psychiatryk.confetti.ConfettiWandMod;

public final class CaptureSessions {
   private static final int MAX_CAPTURES = 2;
   private static final int DECISION_TICKS = 200;
   private static final int VOTE_TICKS = 60;
   private static final int VOTER_PROTECTION_TICKS = 1200;
   private static final BlockPos STAGE = new BlockPos(8, 80, 8);
   private static final int STAGE_FLAGS = 50;
   private static final String ESCROW = "evidence_camera_escrow";
   private static final String RETURN = "evidence_camera_return";
   private static final Map<UUID, CaptureSessions.Flight> FLIGHTS = new HashMap<>();
   private static final Map<UUID, CaptureSessions.Take> TAKES = new HashMap<>();
   private static final Map<UUID, Integer> VOTER_PROTECTION = new HashMap<>();
   private static CaptureSessions.Playback playback;
   public static BiFunction<Entity, Vec3, Vec3> clientMovement = (var0, var1) -> var1;

   static boolean canThrow(ServerPlayer var0) {
      return !FLIGHTS.containsKey(var0.getUUID()) && !TAKES.containsKey(var0.getUUID());
   }

   static void inFlight(ServerPlayer var0, UUID var1, ItemStack var2) {
      var0.getPersistentData().put("evidence_camera_escrow", var2.saveOptional(var0.registryAccess()));
      FLIGHTS.put(var0.getUUID(), new CaptureSessions.Flight(var1, var0.server.getTickCount() + 100));
   }

   static void land(EvidenceCamera.ThrownCamera var0, ServerLevel var1, BlockPos var2, Vec3 var3, Direction var4) {
      if (var0.getOwner() instanceof ServerPlayer var5) {
         CaptureSessions.Flight var21 = FLIGHTS.get(var5.getUUID());
         ItemStack var7 = var0.getItem().copy();
         if (var21 != null && var21.entity().equals(var0.getUUID())) {
            FLIGHTS.remove(var5.getUUID());
            int var8 = var5.registryAccess()
               .registryOrThrow(Registries.ENCHANTMENT)
               .getHolder(EvidenceCamera.CHRONICLE)
               .map(var1x -> EnchantmentHelper.getItemEnchantmentLevel(var1x, var7))
               .orElse(0);
            int var9 = var8 == 0 ? 3 : 6 + Math.min(3, var8) * 2;
            Vec3 var10 = Vec3.atLowerCornerOf(var4.getNormal());
            Vec3 var11 = var3.add(var10.scale(0.27)).add(0.0, 0.12, 0.0);
            Vec3 var12 = var5.getEyePosition().subtract(var11);
            float var13 = (float)Math.toDegrees(Math.atan2(-var12.x, var12.z));
            float var14 = (float)Math.toDegrees(Math.atan2(-var12.y, var12.horizontalDistance()));
            Recording var15 = new Recording(var2, var9, var11, var13, var14, var8 > 0);
            boolean var16 = TAKES.values()
               .stream()
               .anyMatch(var2x -> var2x.level == var1 && var2x.enchanted && var2x.clip.bounds.inflate(0.4).intersects(var15.bounds));
            if (TAKES.size() < 2 && var15.loaded(var1) && (var8 <= 0 || !var16)) {
               boolean var17 = var8 > 0
                  && var1.players()
                     .stream()
                     .anyMatch(var2x -> var2x != var5 && var15.contains(var2x.position()) && VOTER_PROTECTION.containsKey(var2x.getUUID()));
               CaptureSessions.Take var18 = new CaptureSessions.Take(var1, var8 > 0 && !var17, var15);
               if (var17) {
                  var5.displayClientMessage(Component.literal("A recent voter is inside. Recording without a sealed dome."), false);
               }

               if (var18.enchanted) {
                  for (ServerPlayer var20 : var1.players()) {
                     var18.playerSides.put(var20.getUUID(), playerProbe(var20, var20.position()).distanceToSqr(var15.fieldCenter()) <= var9 * var9);
                     if (var20.containerMenu != var20.inventoryMenu && var20.position().distanceToSqr(var15.fieldCenter()) <= (var9 + 7) * (var9 + 7)) {
                        var20.closeContainer();
                     }
                  }
               }

               var15.sample(var1);
               if (var18.enchanted) {
                  var18.checkpoint = WorldCheckpoint.capture(var1, var15);
               }

               TAKES.put(var5.getUUID(), var18);
               Vec3 var22 = var4.getAxis().isHorizontal() ? var10 : var5.position().subtract(var3);
               float var23 = var22.horizontalDistanceSqr() < 1.0E-8 ? var5.getYRot() : (float)Math.toDegrees(Math.atan2(-var22.x, var22.z));
               PacketDistributor.sendToPlayersNear(
                  var1,
                  null,
                  var3.x,
                  var3.y,
                  var3.z,
                  42.0,
                  new CameraPackets.MountImpact(var3, var4, var23, var8 > 0, var5.getUUID()),
                  new CustomPacketPayload[0]
               );
               if (var18.enchanted) {
                  CameraPackets.effect(var1, var15.fieldCenter(), 1, var9, var5.getUUID());
               }

               var5.displayClientMessage(Component.literal("Recording 15 seconds"), true);
            } else {
               releaseCamera(var5);
               var5.displayClientMessage(Component.literal("Camera capture needs a loaded area and a free recording slot."), true);
            }
         }
      }
   }

   static void tick(Post var0) {
      MinecraftServer var1 = var0.getServer();
      int var2 = var1.getTickCount();
      VOTER_PROTECTION.values().removeIf(var1x -> var2 >= var1x);
      FLIGHTS.entrySet().removeIf(var2x -> {
         if (var2 < var2x.getValue().expiration()) {
            return false;
         } else {
            ServerPlayer var3x = var1.getPlayerList().getPlayer(var2x.getKey());
            if (var3x != null) {
               releaseCamera(var3x);
            }

            return true;
         }
      });
      Iterator var3 = TAKES.entrySet().iterator();

      while (var3.hasNext()) {
         Entry var4 = (Entry)var3.next();
         CaptureSessions.Take var5 = (CaptureSessions.Take)var4.getValue();
         ServerPlayer var6 = var1.getPlayerList().getPlayer((UUID)var4.getKey());
         if (var6 != null && var6.level() == var5.level && var5.clip.loaded(var5.level)) {
            if (var5.checkpoint != null && !var5.checkpoint.sameParticipants(var5.level, var5.clip)) {
               var5.checkpoint = null;
            }

            if (var5.freezeAt >= 0) {
               if (!var5.votingClosed && var2 >= var5.freezeAt + 60) {
                  var5.votingClosed = true;
                  if (!var5.consents.containsAll(var5.voters.keySet())) {
                     var5.consents.addAll(var5.voters.keySet());
                     CameraPackets.showDecision(var6, canRestore(var5), false);
                  }
               }

               if (var2 >= var5.freezeAt + 200) {
                  var3.remove();
                  endVote(var5, var6.getUUID());
                  approve(var6, var5, var5.voters.isEmpty());
               }
            } else {
               int var7 = var2 - var5.start;
               if (var7 > 0 && var7 % 2 == 0) {
                  var5.clip.sample(var5.level);
               }

               if (var7 >= 300) {
                  if (!var5.enchanted) {
                     var3.remove();
                     approve(var6, var5, true);
                  } else {
                     var5.freezeAt = var2;
                     CameraPackets.effect(var5.level, var5.clip.fieldCenter(), 2, var5.clip.radius, var6.getUUID());

                     for (ServerPlayer var9 : var5.level.players()) {
                        if (var9 != var6 && var5.clip.contains(var9.position())) {
                           var9.closeContainer();
                           boolean var10 = var5.level.random.nextInt(4) == 0;
                           var5.voters.put(var9.getUUID(), var10);
                           CameraPackets.prompt(var9, var5.ballot, var6.getGameProfile().getName(), var10, 60);
                        }
                     }

                     if (!var5.voters.isEmpty() && var5.checkpoint != null) {
                        var6.displayClientMessage(Component.literal("Players inside have three seconds to vote."), false);
                     }

                     if (var5.clip.contains(var6.position())) {
                        var6.closeContainer();
                     }

                     CameraPackets.showDecision(var6, canRestore(var5), var5.checkpoint != null && !var5.voters.isEmpty());
                  }
               }
            }
         } else {
            var3.remove();
            if (var6 != null) {
               releaseCamera(var6);
            }

            endVote(var5, (UUID)var4.getKey());
         }
      }

      if (playback != null) {
         playback.tick();
      }
   }

   static boolean nearShell(Recording var0, Vec3 var1) {
      return Math.abs(var0.fieldCenter().distanceTo(var1) - var0.radius) <= 1.75;
   }

   public static boolean pausedMachine(ServerLevel var0, BlockPos var1) {
      if (pausedBlock(var0, var1)) {
         return true;
      } else if (TAKES.isEmpty()) {
         return false;
      } else {
         Vec3 var2 = Vec3.atCenterOf(var1);

         for (CaptureSessions.Take var4 : TAKES.values()) {
            if (var4.enchanted && var4.level == var0 && nearShell(var4.clip, var2)) {
               return true;
            }
         }

         return false;
      }
   }

   public static boolean pausedBlock(ServerLevel var0, BlockPos var1) {
      if (var0.dimension().equals(EvidenceCamera.PLAYBACK)) {
         return true;
      } else {
         for (CaptureSessions.Take var3 : TAKES.values()) {
            if (var3.freezeAt >= 0 && var3.level == var0 && var3.clip.contains(Vec3.atCenterOf(var1))) {
               return true;
            }
         }

         return false;
      }
   }

   public static boolean isStage(ServerLevel var0) {
      return var0.dimension().equals(EvidenceCamera.PLAYBACK);
   }

   public static boolean boundaryBetween(Level var0, Vec3 var1, Vec3 var2) {
      for (CaptureSessions.Take var4 : TAKES.values()) {
         if (var4.enchanted && var4.level == var0 && var4.clip.contains(var1) != var4.clip.contains(var2)) {
            return true;
         }
      }

      return false;
   }

   public static Vec3 limitMovement(Entity var0, Vec3 var1, Vec3 var2) {
      if (!TAKES.isEmpty() && !var0.isRemoved() && var0.isAddedToLevel()) {
         for (CaptureSessions.Take var4 : TAKES.values()) {
            if (var4.enchanted && var4.level == var0.level()) {
               Boolean var5 = var0 instanceof ServerPlayer
                  ? var4.playerSides
                     .computeIfAbsent(
                        var0.getUUID(), var3 -> playerProbe(var0, var1).distanceToSqr(var4.clip.fieldCenter()) <= var4.clip.radius * var4.clip.radius
                     )
                  : null;
               var2 = limitActorToShell(var0, var4.clip.fieldCenter(), var4.clip.radius, var4.freezeAt >= 0, var5, var1, var2);
            }
         }

         return var2;
      } else {
         return var2;
      }
   }

   static Vec3 playerProbe(Entity var0, Vec3 var1) {
      return var1.add(0.0, var0.getBbHeight() * 0.5, 0.0);
   }

   static Vec3 limitActorToShell(Entity var0, Vec3 var1, double var2, boolean var4, Boolean var5, Vec3 var6, Vec3 var7) {
      boolean var8 = var0 instanceof Player;
      Vec3 var9 = var8 ? playerProbe(var0, var6) : var6;
      Vec3 var10 = var8 ? playerProbe(var0, var7) : var7;
      boolean var11 = var5 == null ? var9.distanceToSqr(var1) <= var2 * var2 : var5;
      if (var4 && var8 && var11) {
         return var6;
      } else {
         double var12 = var8 ? Math.min(0.84, var0.getBbHeight() * 0.43) : 0.018;
         double var14 = var2 + (var11 ? -var12 : var12);
         Vec3 var16 = limitToShell(var1, var14, var11, var9, var10);
         return var16 == var10 ? var7 : var7.add(var16.subtract(var10));
      }
   }

   static Vec3 limitToShell(Vec3 var0, double var1, boolean var3, Vec3 var4, Vec3 var5) {
      Vec3 var6 = var4.subtract(var0);
      Vec3 var7 = var5.subtract(var0);
      double var8 = var6.length();
      double var10 = var7.length();
      if (var3) {
         double var25 = Math.max(var8, var1);
         if (var10 <= var25) {
            return var5;
         } else if (Math.abs(var7.y - var6.y) < 1.0E-6 && var7.horizontalDistanceSqr() > 1.0E-8) {
            double var14 = Math.sqrt(Math.max(0.0, var25 * var25 - var7.y * var7.y));
            double var16 = var14 / var7.horizontalDistance();
            return var0.add(var7.x * var16, var7.y, var7.z * var16);
         } else {
            return var0.add(var7.scale(var25 / var10));
         }
      } else {
         if (var8 < var1) {
            if (var10 >= var8 && var6.dot(var7) >= var8 * var8) {
               return var5;
            }

            if (var8 < 1.0E-7) {
               return var5;
            }

            var1 = var8;
         }

         Vec3 var12 = var7.subtract(var6);
         double var13 = var12.lengthSqr();
         if (var13 < 1.0E-10) {
            return var5;
         } else {
            double var15 = var6.dot(var12);
            if (var15 >= 0.0) {
               return var5;
            } else {
               double var17 = var15 * var15 - var13 * (var6.lengthSqr() - var1 * var1);
               if (var17 < 0.0) {
                  return var5;
               } else {
                  double var19 = Math.max(0.0, (-var15 - Math.sqrt(var17)) / var13);
                  if (var19 >= 1.0) {
                     return var5;
                  } else {
                     Vec3 var21 = var6.add(var12.scale(var19));
                     Vec3 var22 = var21.normalize();
                     Vec3 var23 = var12.scale(1.0 - var19);
                     Vec3 var24 = var23.subtract(var22.scale(Math.min(0.0, var23.dot(var22))));
                     return var0.add(var21.add(var24));
                  }
               }
            }
         }
      }
   }

   static void protectExplosion(Detonate var0) {
      if (var0.getLevel() instanceof ServerLevel var1 && !TAKES.isEmpty()) {
         Vec3 var3 = var0.getExplosion().center();
         var0.getAffectedBlocks().removeIf(var2 -> pausedBlock(var1, var2) || boundaryBetween(var1, var3, Vec3.atCenterOf(var2)));
         var0.getAffectedEntities().removeIf(var2 -> boundaryBetween(var1, var3, var2.position()));
      }
   }

   static void protectPlace(EntityPlaceEvent var0) {
      if (var0.getLevel() instanceof ServerLevel var1 && var0.getEntity() != null) {
         if (pausedBlock(var1, var0.getPos()) || boundaryBetween(var1, var0.getEntity().position(), Vec3.atCenterOf(var0.getPos()))) {
            var0.setCanceled(true);
         }
      }
   }

   public static void checkBlockChange(ServerLevel var0, BlockPos var1, BlockState var2) {
      if (var2.hasBlockEntity() && !TAKES.isEmpty()) {
         Vec3 var3 = Vec3.atCenterOf(var1);

         for (CaptureSessions.Take var5 : TAKES.values()) {
            if (var5.checkpoint != null
               && var5.level == var0
               && var5.clip.contains(var3)
               && (nearShell(var5.clip, var3) || !BuiltInRegistries.BLOCK.getKey(var2.getBlock()).getNamespace().equals("minecraft"))) {
               var5.checkpoint = null;
            }
         }
      }
   }

   static void checkActor(EntityJoinLevelEvent var0) {
      Entity var1 = var0.getEntity();
      if (!TAKES.isEmpty() && !(var1 instanceof ServerPlayer) && !(var1 instanceof EvidenceCamera.ThrownCamera) && WorldCheckpoint.unsupported(var1)) {
         for (CaptureSessions.Take var3 : TAKES.values()) {
            if (var3.checkpoint != null && var3.level == var0.getLevel() && var3.clip.contains(var1.position())) {
               var3.checkpoint = null;
            }
         }
      }
   }

   static void checkMenu(Open var0) {
      if (var0.getEntity() instanceof ServerPlayer var1 && !var0.getContainer().getClass().getName().startsWith("net.minecraft.world.inventory.")) {
         invalidateForPlayer(var1.getUUID());
      }
   }

   static void checkItemUse(RightClickItem var0) {
      if (var0.getEntity() instanceof ServerPlayer var1) {
         if (pausedBlock(var1.serverLevel(), var1.blockPosition())) {
            var0.setCanceled(true);
         } else if (!BuiltInRegistries.ITEM.getKey(var0.getItemStack().getItem()).getNamespace().equals("minecraft")) {
            invalidateForPlayer(var1.getUUID());
         }
      }
   }

   static void protectBlock(RightClickBlock var0) {
      if (var0.getLevel() instanceof ServerLevel var1
         && (pausedBlock(var1, var0.getPos()) || boundaryBetween(var1, var0.getEntity().position(), Vec3.atCenterOf(var0.getPos())))) {
         var0.setCanceled(true);
      }
   }

   static void protectBreak(BreakEvent var0) {
      if (var0.getLevel() instanceof ServerLevel var1
         && (pausedBlock(var1, var0.getPos()) || boundaryBetween(var1, var0.getPlayer().position(), Vec3.atCenterOf(var0.getPos())))) {
         var0.setCanceled(true);
      }
   }

   static void protectEntity(EntityInteract var0) {
      if (!var0.getLevel().isClientSide() && boundaryBetween(var0.getLevel(), var0.getEntity().position(), var0.getTarget().position())) {
         var0.setCanceled(true);
      }
   }

   static void protectDamage(LivingIncomingDamageEvent var0) {
      LivingEntity var1 = var0.getEntity();
      Entity var2 = var0.getSource().getEntity();
      if (var1.level() instanceof ServerLevel var3
         && (pausedBlock(var3, var1.blockPosition()) || var2 != null && boundaryBetween(var3, var2.position(), var1.position()))) {
         var0.setCanceled(true);
      }
   }

   static void protectPickup(Pre var0) {
      Player var1 = var0.getPlayer();
      if (var1.level() instanceof ServerLevel var2
         && (pausedBlock(var2, var1.blockPosition()) || boundaryBetween(var2, var1.position(), var0.getItemEntity().position()))) {
         var0.setCanPickup(TriState.FALSE);
      }
   }

   static void protectTravel(EntityTravelToDimensionEvent var0) {
      Entity var1 = var0.getEntity();
      if (playback == null || playback.viewer != var1) {
         for (CaptureSessions.Take var3 : TAKES.values()) {
            if (var3.enchanted && var3.level == var1.level() && var3.clip.contains(var1.position())) {
               var0.setCanceled(true);
               return;
            }
         }
      }
   }

   static void protectPiston(net.neoforged.neoforge.event.level.PistonEvent.Pre var0) {
      if (!TAKES.isEmpty()) {
         PistonStructureResolver var1 = var0.getStructureHelper();
         if (var1 != null && var1.resolve()) {
            Direction var2 = var0.getPistonMoveType() == PistonMoveType.EXTEND ? var0.getDirection() : var0.getDirection().getOpposite();
            if (var0.getLevel() instanceof ServerLevel var4) {
               if (pausedBlock(var4, var0.getPos())
                  || var1.getToPush().stream().anyMatch(var2x -> boundaryBetween(var4, Vec3.atCenterOf(var2x), Vec3.atCenterOf(var2x.relative(var2))))) {
                  var0.setCanceled(true);
               }
            }
         }
      }
   }

   static void pauseActor(net.neoforged.neoforge.event.tick.EntityTickEvent.Pre var0) {
      Entity var1 = var0.getEntity();
      if (var1.level() instanceof ServerLevel var2 && !(var1 instanceof ServerPlayer)) {
         if (var2.dimension().equals(EvidenceCamera.PLAYBACK)) {
            if (playback != null && playback.ghosts.containsValue(var1)) {
               var0.setCanceled(true);
            }
         } else {
            if (var1 instanceof Projectile && !TAKES.isEmpty()) {
               Vec3 var6 = var1.position();
               Vec3 var4 = var6.add(var1.getDeltaMovement());
               Vec3 var5 = limitMovement(var1, var6, var4);
               if (var5 != var4) {
                  var1.setDeltaMovement(var5.subtract(var6));
               }
            }

            for (CaptureSessions.Take var8 : TAKES.values()) {
               if (var8.freezeAt >= 0 && var8.level == var2 && var8.clip.contains(var1.position())) {
                  var0.setCanceled(true);
                  return;
               }
            }
         }
      }
   }

   private static boolean canRestore(CaptureSessions.Take var0) {
      return var0.checkpoint != null && var0.consents.containsAll(var0.voters.keySet());
   }

   private static void endVote(CaptureSessions.Take var0, UUID var1) {
      MinecraftServer var2 = var0.level.getServer();

      for (UUID var4 : var0.voters.keySet()) {
         VOTER_PROTECTION.put(var4, var2.getTickCount() + 1200);
         ServerPlayer var5 = var2.getPlayerList().getPlayer(var4);
         if (var5 != null) {
            CameraPackets.prompt(var5, var0.ballot, "", false, 0);
         }
      }

      CameraPackets.effect(var0.level, var0.clip.fieldCenter(), 5, 0, var1);
      ServerPlayer var6 = var2.getPlayerList().getPlayer(var1);
      if (var6 != null && (var6.level() != var0.level || var6.position().distanceToSqr(var0.clip.fieldCenter()) > 1764.0)) {
         CameraPackets.direct(var6, 5);
      }
   }

   static void vote(ServerPlayer var0, UUID var1, int var2) {
      if (var2 >= 0 && var2 <= 1) {
         for (Entry var4 : TAKES.entrySet()) {
            CaptureSessions.Take var5 = (CaptureSessions.Take)var4.getValue();
            if (var5.ballot.equals(var1)
               && var5.freezeAt >= 0
               && !var5.votingClosed
               && var5.level == var0.level()
               && var5.clip.contains(var0.position())
               && var5.voters.containsKey(var0.getUUID())
               && !var5.consents.contains(var0.getUUID())) {
               UUID var6 = (UUID)var4.getKey();
               ServerPlayer var7 = var5.level.getServer().getPlayerList().getPlayer(var6);
               boolean var8 = var2 == 0 != var5.voters.get(var0.getUUID());
               if (!var8 && var5.checkpoint != null) {
                  var5.consents.add(var0.getUUID());
                  CameraPackets.prompt(var0, var1, "", false, 0);

                  for (UUID var10 : var5.voters.keySet()) {
                     if (!var5.consents.contains(var10)) {
                        ServerPlayer var11 = var5.level.getServer().getPlayerList().getPlayer(var10);
                        if (var11 != null) {
                           CameraPackets.tally(var11, var1, var5.consents.size());
                        }
                     }
                  }

                  if (var7 != null && canRestore(var5)) {
                     CameraPackets.showDecision(var7, true, false);
                  }

                  return;
               }

               TAKES.remove(var6);
               endVote(var5, var6);
               if (var7 != null) {
                  approve(var7, var5, false);
                  if (var8) {
                     ConfettiWandMod.applyChronicleVote(var7);
                  }
               }

               return;
            }
         }
      }
   }

   static void decide(ServerPlayer var0, int var1) {
      if (var1 == 2) {
         if (playback != null && playback.viewer == var0) {
            playback.finish();
         }
      } else {
         CaptureSessions.Take var2 = TAKES.get(var0.getUUID());
         if (var2 != null && var2.level == var0.level() && var2.freezeAt >= 0) {
            if (var1 == 0) {
               if (var2.checkpoint != null && !canRestore(var2)) {
                  return;
               }

               TAKES.remove(var0.getUUID());
               endVote(var2, var0.getUUID());
               boolean var3 = canRestore(var2) && var2.checkpoint.restore(var2.level, var2.clip);
               if (var3) {
                  var0.displayClientMessage(Component.literal("Area rewound."), true);
                  releaseCamera(var0);
               } else if (!startPlayback(var0, var2.clip, true, true)) {
                  approve(var0, var2, false);
               }
            } else if (var1 == 1) {
               TAKES.remove(var0.getUUID());
               endVote(var2, var0.getUUID());
               approve(var0, var2, true);
            }
         }
      }
   }

   private static void approve(ServerPlayer var0, CaptureSessions.Take var1, boolean var2) {
      UUID var3 = UUID.randomUUID();

      try {
         var1.clip.save(var1.level, var3);
         deliver(var0, EvidenceCamera.clip(var3));
         if (!var2 || !startPlayback(var0, var1.clip, false, true)) {
            releaseCamera(var0);
         }

         var0.displayClientMessage(Component.literal("Evidence Clip saved. Use it or hang it in an item frame."), true);
      } catch (IOException var5) {
         LogUtils.getLogger().error("Could not save Evidence Camera clip", var5);
         var0.displayClientMessage(Component.literal("Could not save the recording."), true);
         releaseCamera(var0);
      }
   }

   static void play(ServerPlayer var0, UUID var1) {
      if (playback == null && !TAKES.containsKey(var0.getUUID())) {
         try {
            startPlayback(var0, Recording.load(var0.serverLevel(), var1), false, false);
         } catch (RuntimeException | IOException var3) {
            LogUtils.getLogger().warn("Could not open Evidence Camera clip {}", var1, var3);
            var0.displayClientMessage(Component.literal("This recording is unavailable."), true);
         }
      } else {
         var0.displayClientMessage(Component.literal("The replay stage is busy."), true);
      }
   }

   private static boolean startPlayback(ServerPlayer var0, Recording var1, boolean var2, boolean var3) {
      ServerLevel var4 = var0.server.getLevel(EvidenceCamera.PLAYBACK);
      if (var4 != null && playback == null && var0.level() != var4) {
         playback = new CaptureSessions.Playback(var0, var4, var1, var2, var3);
         playback.start();
         return true;
      } else {
         var0.displayClientMessage(Component.literal("The replay stage is unavailable or busy."), true);
         return false;
      }
   }

   private static void releaseCamera(ServerPlayer var0) {
      CompoundTag var1 = var0.getPersistentData();
      if (var1.contains("evidence_camera_escrow", 10)) {
         ItemStack var2 = ItemStack.parseOptional(var0.registryAccess(), var1.getCompound("evidence_camera_escrow"));
         var1.remove("evidence_camera_escrow");
         if (!var2.isEmpty()) {
            deliver(var0, var2);
         }
      }
   }

   private static void deliver(ServerPlayer var0, ItemStack var1) {
      if (!var0.addItem(var1)) {
         var0.drop(var1, false);
      }
   }

   static void leave(PlayerLoggedOutEvent var0) {
      if (var0.getEntity() instanceof ServerPlayer var1) {
         invalidateForPlayer(var1.getUUID());
         CaptureSessions.Take var3 = TAKES.remove(var1.getUUID());
         if (var3 != null) {
            endVote(var3, var1.getUUID());
            releaseCamera(var1);
            var1.server.getPlayerList().saveAll();
         }

         if (playback != null && playback.viewer == var1) {
            playback.finish();
         }

         FLIGHTS.remove(var1.getUUID());
         releaseCamera(var1);
      }
   }

   static void clonePlayer(Clone var0) {
      invalidateForPlayer(var0.getOriginal().getUUID());
      CompoundTag var1 = var0.getOriginal().getPersistentData();
      CompoundTag var2 = var0.getEntity().getPersistentData();
      if (var1.contains("evidence_camera_escrow", 10)) {
         var2.put("evidence_camera_escrow", var1.getCompound("evidence_camera_escrow").copy());
      }
   }

   static boolean tracksInventory(UUID player) {
      return TAKES.values().stream().anyMatch(take -> take.checkpoint != null && take.checkpoint.hasPlayer(player));
   }

   private static void invalidateForPlayer(UUID var0) {
      for (CaptureSessions.Take var2 : TAKES.values()) {
         if (var2.checkpoint != null && var2.checkpoint.hasPlayer(var0)) {
            var2.checkpoint = null;
         }
      }
   }

   static void externalCommand(CommandEvent var0) {
      if (!TAKES.isEmpty()) {
         CommandSourceStack var1 = (CommandSourceStack)var0.getParseResults().getContext().getSource();

         for (CaptureSessions.Take var3 : TAKES.values()) {
            if (var1.getServer() == var3.level.getServer()) {
               var3.checkpoint = null;
            }
         }
      }
   }

   static void login(PlayerLoggedInEvent var0) {
      if (var0.getEntity() instanceof ServerPlayer var1) {
         if (var1.getPersistentData().contains("evidence_camera_return", 10)) {
            restore(var1);
         }

         releaseCamera(var1);
      }
   }

   static void stop(ServerStoppingEvent var0) {
      if (playback != null) {
         playback.finish();
      }

      TAKES.forEach((var1, var2x) -> {
         ServerPlayer var3x = var0.getServer().getPlayerList().getPlayer(var1);
         if (var3x != null) {
            releaseCamera(var3x);
         }
      });
      TAKES.clear();

      for (UUID var2 : FLIGHTS.keySet()) {
         ServerPlayer var3 = var0.getServer().getPlayerList().getPlayer(var2);
         if (var3 != null) {
            releaseCamera(var3);
         }
      }

      FLIGHTS.clear();
      VOTER_PROTECTION.clear();
   }

   private static void restore(ServerPlayer var0) {
      CompoundTag var1 = var0.getPersistentData().getCompound("evidence_camera_return");
      ResourceKey var2 = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(var1.getString("level")));
      ServerLevel var3 = var0.server.getLevel(var2);
      if (var3 == null) {
         var3 = var0.server.overworld();
      }

      var0.teleportTo(var3, var1.getDouble("x"), var1.getDouble("y"), var1.getDouble("z"), Set.of(), var1.getFloat("yaw"), var1.getFloat("pitch"));
      var0.setGameMode(GameType.byId(var1.getInt("mode")));
      var0.getPersistentData().remove("evidence_camera_return");
   }

   private record Flight(UUID entity, int expiration) {
   }

   private static final class Playback {
      final ServerPlayer viewer;
      final ServerLevel stage;
      final Recording recording;
      final boolean reverse;
      final boolean returnCamera;
      final int[][] undo;
      final Map<UUID, Entity> ghosts = new HashMap<>();
      int age;
      int next;

      Playback(ServerPlayer var1, ServerLevel var2, Recording var3, boolean var4, boolean var5) {
         this.viewer = var1;
         this.stage = var2;
         this.recording = var3;
         this.reverse = var4;
         this.returnCamera = var5;
         this.undo = var4 ? makeUndoTrack(var3) : null;
      }

      void start() {
         CompoundTag var1 = new CompoundTag();
         var1.putString("level", this.viewer.level().dimension().location().toString());
         var1.putDouble("x", this.viewer.getX());
         var1.putDouble("y", this.viewer.getY());
         var1.putDouble("z", this.viewer.getZ());
         var1.putFloat("yaw", this.viewer.getYRot());
         var1.putFloat("pitch", this.viewer.getXRot());
         var1.putInt("mode", this.viewer.gameMode.getGameModeForPlayer().getId());
         this.viewer.getPersistentData().put("evidence_camera_return", var1);
         this.viewer.stopRiding();
         this.viewer.setGameMode(GameType.SPECTATOR);
         Vec3 var2 = this.recording.camera.subtract(Vec3.atLowerCornerOf(this.recording.center)).add(Vec3.atLowerCornerOf(CaptureSessions.STAGE));
         this.viewer.teleportTo(this.stage, var2.x, var2.y - this.viewer.getEyeHeight(), var2.z, Set.of(), this.recording.yaw, this.recording.pitch);
         if (this.reverse) {
            int[] var3 = new int[this.recording.previous.length * 2];

            for (byte var4 = 0; var4 < var3.length; var4 += 2) {
               var3[var4] = var4 / 2;
            }

            for (CompoundTag var5 : this.recording.frames) {
               int[] var6 = var5.getIntArray("blocks");

               for (byte var7 = 0; var7 + 1 < var6.length; var7 += 2) {
                  var3[2 * var6[var7] + 1] = var6[var7 + 1];
               }
            }

            this.applyBlocks(var3);
            this.renderActors(this.recording.frames.getLast());
            this.next = this.recording.frames.size() - 1;
         } else {
            this.renderFrame(this.recording.frames.getFirst());
            this.next = 1;
         }

         CameraPackets.direct(this.viewer, this.reverse ? 8 : 6);
      }

      void tick() {
         if (this.viewer.level() != this.stage || ++this.age >= 340) {
            this.finish();
         } else if (this.age % this.recording.sampleInterval == 0) {
            if (this.reverse && this.next > 0) {
               this.applyBlocks(this.undo[this.next]);
               this.renderActors(this.recording.frames.get(--this.next));
            } else if (!this.reverse && this.next < this.recording.frames.size()) {
               this.renderFrame(this.recording.frames.get(this.next++));
            }
         }
      }

      static int[][] makeUndoTrack(Recording var0) {
         int[][] var1 = new int[var0.frames.size()][];
         int[] var2 = new int[var0.previous.length];

         for (int var3 = 0; var3 < var1.length; var3++) {
            int[] var4 = var0.frames.get(var3).getIntArray("blocks");
            int[] var5 = new int[var4.length];

            for (byte var6 = 0; var6 + 1 < var4.length; var6 += 2) {
               int var7 = var4[var6];
               var5[var6] = var7;
               var5[var6 + 1] = var2[var7];
               var2[var7] = var4[var6 + 1];
            }

            var1[var3] = var5;
         }

         return var1;
      }

      void renderFrame(CompoundTag var1) {
         this.applyBlocks(var1.getIntArray("blocks"));
         this.renderActors(var1);
      }

      void applyBlocks(int[] var1) {
         for (byte var2 = 0; var2 + 1 < var1.length; var2 += 2) {
            this.stage.setBlock(CaptureSessions.STAGE.offset(this.recording.relative(var1[var2])), this.recording.palette.get(var1[var2 + 1]), 50);
         }
      }

      void renderActors(CompoundTag var1) {
         HashSet var2 = new HashSet();
         ListTag var3 = var1.getList("actors", 10);
         ListTag var4 = new ListTag();

         for (int var5 = 0; var5 < var3.size(); var5++) {
            CompoundTag var6 = var3.getCompound(var5);
            UUID var7 = var6.getUUID("id");
            if (var6.contains("profile")) {
               var4.add(var6.copy());
            } else {
               var2.add(var7);
               Entity var8 = this.ghosts.computeIfAbsent(var7, var2x -> this.create(var6));
               if (var8 != null) {
                  var8.moveTo(
                     CaptureSessions.STAGE.getX() + var6.getDouble("x"),
                     CaptureSessions.STAGE.getY() + var6.getDouble("y"),
                     CaptureSessions.STAGE.getZ() + var6.getDouble("z"),
                     var6.getFloat("yaw"),
                     var6.getFloat("pitch")
                  );
                  List var9 = ReplayEntityData.decode(var8, var6.getByteArray("synced"));
                  if (!var9.isEmpty()) {
                     var8.getEntityData().assignValues(var9);
                     this.viewer.connection.send(new ClientboundSetEntityDataPacket(var8.getId(), var9));
                  }

                  var8.setDeltaMovement(var6.getFloat("vx"), var6.getFloat("vy"), var6.getFloat("vz"));
                  if (var8 instanceof LivingEntity var10) {
                     var10.yHeadRot = var6.getFloat("head");
                     var10.yBodyRot = var6.getFloat("body");
                     var10.setPose(var6.getBoolean("crouching") ? Pose.CROUCHING : Pose.STANDING);
                     if (var6.getBoolean("swinging") && !var10.swinging) {
                        var10.swing(InteractionHand.MAIN_HAND);
                     }

                     for (EquipmentSlot var14 : EquipmentSlot.values()) {
                        String var15 = var14 == EquipmentSlot.HEAD && var6.contains("profile") ? "profile" : var14.getName();
                        ItemStack var16 = ItemStack.parseOptional(this.stage.registryAccess(), var6.getCompound(var15));
                        if (!ItemStack.matches(var16, var10.getItemBySlot(var14))) {
                           var10.setItemSlot(var14, var16);
                        }
                     }
                  }
               }
            }
         }

         for (int var17 = 0; var17 < var4.size(); var17++) {
            CompoundTag var19 = var4.getCompound(var17);
            var19.putDouble("x", var19.getDouble("x") + CaptureSessions.STAGE.getX());
            var19.putDouble("y", var19.getDouble("y") + CaptureSessions.STAGE.getY());
            var19.putDouble("z", var19.getDouble("z") + CaptureSessions.STAGE.getZ());
            if (var19.hasUUID("vehicle")) {
               Entity var20 = this.ghosts.get(var19.getUUID("vehicle"));
               if (var20 != null) {
                  var19.putInt("stageVehicle", var20.getId());
               }
            }
         }

         CompoundTag var18 = new CompoundTag();
         var18.put("players", var4);
         PacketDistributor.sendToPlayer(this.viewer, new CameraPackets.PlayerTrack(var18), new CustomPacketPayload[0]);
         this.ghosts.entrySet().removeIf(var1x -> {
            if (var2.contains(var1x.getKey())) {
               return false;
            } else {
               var1x.getValue().discard();
               return true;
            }
         });
      }

      Entity create(CompoundTag var1) {
         ResourceLocation var2 = ResourceLocation.parse(var1.getString("type"));
         Optional var3 = BuiltInRegistries.ENTITY_TYPE.getOptional(var2);
         if (!var3.isEmpty() && (var2.getNamespace().equals("minecraft") || var2.getNamespace().equals("goplanska_kukirin"))) {
            Entity var4 = ((EntityType)var3.get()).create(this.stage);
            if (!(var4 instanceof LivingEntity)
               && !(var4 instanceof Projectile)
               && !(var4 instanceof ItemEntity)
               && !(var4 instanceof VehicleEntity)
               && !var2.getNamespace().equals("goplanska_kukirin")) {
               return null;
            } else {
               var4.setNoGravity(true);
               var4.setInvulnerable(true);
               var4.setSilent(true);
               var4.setPos(
                  CaptureSessions.STAGE.getX() + var1.getDouble("x"),
                  CaptureSessions.STAGE.getY() + var1.getDouble("y"),
                  CaptureSessions.STAGE.getZ() + var1.getDouble("z")
               );
               return !this.stage.addFreshEntity(var4) ? null : var4;
            }
         } else {
            return null;
         }
      }

      void finish() {
         this.ghosts.values().forEach(Entity::discard);
         int var1 = this.recording.radius;

         for (BlockPos var3 : BlockPos.betweenClosed(CaptureSessions.STAGE.offset(-var1, -var1, -var1), CaptureSessions.STAGE.offset(var1, var1, var1))) {
            if (!this.stage.isEmptyBlock(var3)) {
               this.stage.setBlock(var3, Blocks.AIR.defaultBlockState(), 50);
            }
         }

         CaptureSessions.playback = null;
         CaptureSessions.restore(this.viewer);
         if (this.returnCamera) {
            CaptureSessions.releaseCamera(this.viewer);
         }

         CameraPackets.direct(this.viewer, 7);
      }
   }

   private static final class Take {
      final ServerLevel level;
      final boolean enchanted;
      final Recording clip;
      final int start;
      final UUID ballot = UUID.randomUUID();
      final Map<UUID, Boolean> playerSides = new HashMap<>();
      final Map<UUID, Boolean> voters = new HashMap<>();
      final Set<UUID> consents = new HashSet<>();
      int freezeAt = -1;
      boolean votingClosed;
      WorldCheckpoint checkpoint;

      Take(ServerLevel var1, boolean var2, Recording var3) {
         this.level = var1;
         this.enchanted = var2;
         this.clip = var3;
         this.start = var1.getServer().getTickCount();
      }
   }
}
