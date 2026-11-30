package pl.aridlin.evidence;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.Map.Entry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.protocol.game.ClientboundSetExperiencePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

final class WorldCheckpoint {
   private static final int MAX_ENTITIES = 64;
   private final Map<BlockPos, CompoundTag> blockEntities = new HashMap<>();
   private final Map<UUID, CompoundTag> actors = new HashMap<>();
   private final Map<UUID, WorldCheckpoint.PlayerState> players = new HashMap<>();
   private CheckpointTicks ticks;

   static WorldCheckpoint capture(ServerLevel var0, Recording var1) {
      WorldCheckpoint var2 = new WorldCheckpoint();

      for (ServerPlayer var4 : var0.players()) {
         if (var1.contains(var4.position())) {
            WorldCheckpoint.PlayerState var5 = WorldCheckpoint.PlayerState.capture(var4);
            if (!var5.valid(var0)) {
               return null;
            }

            var2.players.put(var4.getUUID(), var5);
         }
      }

      List<Entity> var7 = entities(var0, var1);
      if (var7.size() <= 64 && !var7.stream().anyMatch(WorldCheckpoint::unsupported)) {
         var2.ticks = CheckpointTicks.capture(var0, var1);
         if (var2.ticks != null && var2.scanBlocks(var0, var1, true)) {
            for (Entity var9 : var7) {
               CompoundTag var6 = new CompoundTag();
               if (!var9.save(var6)) {
                  return null;
               }

               var2.actors.put(var9.getUUID(), var6);
            }

            return var2;
         } else {
            return null;
         }
      } else {
         return null;
      }
   }

   boolean hasPlayer(UUID var1) {
      return this.players.containsKey(var1);
   }

   boolean sameParticipants(ServerLevel var1, Recording var2) {
      for (WorldCheckpoint.PlayerState var4 : this.players.values()) {
         if (!var4.valid(var1) || !var2.contains(var4.player().position())) {
            return false;
         }
      }

      return var1.players().stream().noneMatch(var2x -> var2.contains(var2x.position()) && !this.players.containsKey(var2x.getUUID()));
   }

   private boolean scanBlocks(ServerLevel var1, Recording var2, boolean var3) {
      for (int var4 = 0; var4 < var2.previous.length; var4++) {
         BlockPos var5 = var2.center.offset(var2.relative(var4));
         if (var2.contains(Vec3.atCenterOf(var5)) && !var1.isOutsideBuildHeight(var5)) {
            BlockEntity var6 = var1.getBlockEntity(var5);
            if (var6 != null) {
               if (!BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(var6.getType()).getNamespace().equals("minecraft")
                  || CaptureSessions.nearShell(var2, Vec3.atCenterOf(var5))) {
                  return false;
               }

               if (var3) {
                  this.blockEntities.put(var5, var6.saveWithFullMetadata(var1.registryAccess()));
               }
            }
         }
      }

      return true;
   }

   boolean restore(ServerLevel var1, Recording var2) {
      if (var2.loaded(var1) && this.sameParticipants(var1, var2) && this.scanBlocks(var1, var2, false)) {
         List<Entity> var3 = entities(var1, var2);
         if (var3.size() <= 64 && !var3.stream().anyMatch(WorldCheckpoint::unsupported)) {
            ArrayList<Entity> var4 = new ArrayList<>();

            for (Entry var6 : this.actors.entrySet()) {
               for (ServerLevel var8 : var1.getServer().getAllLevels()) {
                  Entity var9 = var8.getEntity((UUID)var6.getKey());
                  if (var9 != null && (var8 != var1 || !var2.contains(var9.position()))) {
                     return false;
                  }
               }

               Entity var14 = EntityType.loadEntityRecursive(((CompoundTag)var6.getValue()).copy(), var1, var0 -> var0);
               if (var14 == null) {
                  return false;
               }

               var4.add(var14);
            }

            this.players.values().forEach(var0 -> var0.player().closeContainer());

            for (Entity var12 : entities(var1, var2)) {
               var12.discard();
            }

            int[] var11 = var2.frames.getFirst().getIntArray("blocks");

            for (byte var13 = 0; var13 + 1 < var11.length; var13 += 2) {
               BlockPos var15 = var2.center.offset(var2.relative(var11[var13]));
               if (!var1.isOutsideBuildHeight(var15) && var2.contains(Vec3.atCenterOf(var15))) {
                  BlockState var16 = var2.palette.get(var11[var13 + 1]);
                  BlockState var17 = var1.getBlockState(var15);
                  if (var17.getBlock() != var16.getBlock() && var17.hasBlockEntity()) {
                     var1.removeBlockEntity(var15);
                  }

                  if (var17 != var16) {
                     var1.setBlock(var15, var16, 50);
                  }
               }
            }

            this.blockEntities.forEach((var1x, var2x) -> {
               BlockEntity var3x = var1.getBlockEntity(var1x);
               if (var3x != null) {
                  var3x.loadWithComponents(var2x.copy(), var1.registryAccess());
                  var3x.setChanged();
                  BlockState var4x = var1.getBlockState(var1x);
                  var1.sendBlockUpdated(var1x, var4x, var4x, 2);
               }
            });
            this.ticks.restore(var1, var2);
            var4.forEach(var1::addFreshEntity);
            this.players.values().forEach(var1x -> var1x.restore(var1));
            return true;
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   private static List<Entity> entities(ServerLevel var0, Recording var1) {
      return var0.getEntitiesOfClass(
         Entity.class,
         var1.bounds,
         var1x -> var1.contains(var1x.position()) && !(var1x instanceof ServerPlayer) && !(var1x instanceof EvidenceCamera.ThrownCamera) && !var1x.isRemoved()
      );
   }

   static boolean unsupported(Entity var0) {
      return !BuiltInRegistries.ENTITY_TYPE.getKey(var0.getType()).getNamespace().equals("minecraft") || var0.isPassenger() || var0.isVehicle();
   }

   private record PlayerState(
      ServerPlayer player,
      GameType mode,
      Vec3 position,
      Vec3 velocity,
      float yaw,
      float pitch,
      ListTag inventory,
      ListTag enderChest,
      List<ItemStack> crafting,
      ItemStack carried,
      int selected,
      int xp,
      int level,
      float progress,
      float health,
      float absorption,
      float fallDistance,
      CompoundTag food
   ) {
      static WorldCheckpoint.PlayerState capture(ServerPlayer var0) {
         CompoundTag var1 = new CompoundTag();
         var0.getFoodData().addAdditionalSaveData(var1);
         return new WorldCheckpoint.PlayerState(
            var0,
            var0.gameMode.getGameModeForPlayer(),
            var0.position(),
            var0.getDeltaMovement(),
            var0.getYRot(),
            var0.getXRot(),
            var0.getInventory().save(new ListTag()),
            var0.getEnderChestInventory().createTag(var0.registryAccess()),
            var0.inventoryMenu.getCraftSlots().getItems().stream().<ItemStack>map(ItemStack::copy).toList(),
            var0.inventoryMenu.getCarried().copy(),
            var0.getInventory().selected,
            var0.totalExperience,
            var0.experienceLevel,
            var0.experienceProgress,
            var0.getHealth(),
            var0.getAbsorptionAmount(),
            var0.fallDistance,
            var1
         );
      }

      boolean valid(ServerLevel var1) {
         return this.player.server.getPlayerList().getPlayer(this.player.getUUID()) == this.player
            && this.player.level() == var1
            && this.player.isAlive()
            && !this.player.isSpectator()
            && !this.player.isPassenger()
            && this.player.gameMode.getGameModeForPlayer() == this.mode;
      }

      void restore(ServerLevel var1) {
         this.player.getInventory().load(this.inventory.copy());
         this.player.getInventory().selected = this.selected;
         this.player.getEnderChestInventory().fromTag(this.enderChest.copy(), this.player.registryAccess());
         this.player.totalExperience = this.xp;
         this.player.experienceLevel = this.level;
         this.player.experienceProgress = this.progress;
         this.player.connection.send(new ClientboundSetExperiencePacket(this.progress, this.xp, this.level));
         this.player.setHealth(this.health);
         this.player.setAbsorptionAmount(this.absorption);
         this.player.getFoodData().readAdditionalSaveData(this.food);
         this.player.teleportTo(var1, this.position.x, this.position.y, this.position.z, Set.of(), this.yaw, this.pitch);
         this.player.setDeltaMovement(this.velocity);
         this.player.hurtMarked = true;
         this.player.fallDistance = this.fallDistance;
         CraftingContainer var2 = this.player.inventoryMenu.getCraftSlots();

         for (int var3 = 0; var3 < this.crafting.size(); var3++) {
            var2.setItem(var3, this.crafting.get(var3).copy());
         }

         this.player.inventoryMenu.setCarried(this.carried.copy());
         this.player.inventoryMenu.broadcastFullState();
      }
   }
}
