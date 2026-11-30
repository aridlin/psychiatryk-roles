package pl.aridlin.train;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent.Post;

final class TrainService {
   private static final Map<UUID, TrainService.Arrival> ARRIVALS = new HashMap<>();
   private static final String DIMENSION = "TrainDimension";
   private static final String ROUTE = "Route";

   static void flag(ServerPlayer var0, ItemStack var1, BlockPos var2) {
      CompoundTag var3 = ((CustomData)var1.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY)).copyTag();
      String var4 = var0.level().dimension().location().toString();
      ArrayList<Vec3> var5 = new ArrayList<>(var3.getString("TrainDimension").equals(var4) ? loadPath(var3) : List.of());
      Vec3 var6 = Vec3.atBottomCenterOf(var2).add(0.0, 0.04, 0.0);
      int var7 = var5.indexOf(var6);
      if (var0.isShiftKeyDown() && var7 >= 0) {
         var5.remove(var7);
      } else {
         if (var7 >= 0) {
            message(var0, "flag_known");
            return;
         }

         if (var5.size() >= 18 || !var5.isEmpty() && ((Vec3)var5.getLast()).distanceTo(var6) > 48.0) {
            message(var0, "flag_range");
            return;
         }

         var5.add(var6);
      }

      var3.putString("TrainDimension", var4);
      var3.put("Route", savePath(var5));
      var1.set(DataComponents.CUSTOM_DATA, CustomData.of(var3));
      var0.displayClientMessage(Component.translatable("psychiatryk_train.flags", new Object[]{var5.size()}), true);
   }

   static void whistle(ServerPlayer var0, ItemStack var1) {
      if (!var0.getCooldowns().isOnCooldown(var1.getItem())) {
         ServerLevel var2 = var0.serverLevel();
         List var3 = var2.getEntitiesOfClass(
            TrainCar.class, var0.getBoundingBox().inflate(80.0), var1x -> var1x.index() == 0 && var0.getUUID().equals(var1x.owner())
         );
         if (!var3.isEmpty()) {
            if (var0.isShiftKeyDown() && ((TrainCar)var3.getFirst()).stow(var0)) {
               message(var0, "packed");
            } else {
               message(var0, "active");
            }
         } else if (var0.isShiftKeyDown()) {
            CompoundTag var11 = ((CustomData)var1.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY)).copyTag();
            var11.remove("Route");
            var11.remove("TrainDimension");
            var1.set(DataComponents.CUSTOM_DATA, CustomData.of(var11));
            message(var0, "cleared");
         } else {
            CompoundTag var4 = ((CustomData)var1.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY)).copyTag();
            ArrayList<Vec3> var5 = new ArrayList<>(var4.getString("TrainDimension").equals(var2.dimension().location().toString()) ? loadPath(var4) : List.of());
            var5.removeIf(var1x -> !var2.hasChunkAt(BlockPos.containing(var1x)) || !var2.getBlockState(BlockPos.containing(var1x)).is(TrainMod.FLAG.get()));
            Vec3 var6 = TrainPath.horizontal(var0.getLookAngle());
            if (var5.isEmpty()) {
               Vec3 var7 = var0.position().add(1.8 * var6.z, 0.07, -1.8 * var6.x);
               var5.add(var7);
               var5.add(var7.add(var6.scale(18.0)));
            } else {
               int var12 = 0;

               for (int var8 = 1; var8 < var5.size(); var8++) {
                  if (((Vec3)var5.get(var8)).distanceToSqr(var0.position()) < ((Vec3)var5.get(var12)).distanceToSqr(var0.position())) {
                     var12 = var8;
                  }
               }

               if (var12 == var5.size() - 1) {
                  Collections.reverse(var5);
               } else if (var12 > 0) {
                  var5.subList(0, var12).clear();
               }

               if (var5.size() > 1) {
                  var6 = TrainPath.horizontal(((Vec3)var5.get(1)).subtract((Vec3)var5.getFirst()));
               } else {
                  var5.add(((Vec3)var5.getFirst()).add(var6.scale(15.0)));
               }
            }

            Vec3 var13 = TrainPath.horizontal(((Vec3)var5.getLast()).subtract((Vec3)var5.get(var5.size() - 2)));
            var5.addLast(((Vec3)var5.getLast()).add(var13.scale(13.0)));
            var5.addFirst(((Vec3)var5.getFirst()).subtract(var6.scale(14.0)));
            TrainPath var14 = new TrainPath(var5);
            if (!var2.hasChunkAt(BlockPos.containing(var14.at(-11.0)))) {
               message(var0, "unloaded");
            } else {
               int var9 = var0.server.getTickCount();
               UUID var10 = UUID.randomUUID();
               ARRIVALS.put(var0.getUUID(), new TrainService.Arrival(var10, var0.getUUID(), var2, var14, var9 + 16, var9 + 38, var9 + 53));
               TrainNet.route(var2, var0.position(), var10, var14.points);
               var0.getCooldowns().addCooldown(var1.getItem(), 110);
               sound(var2, var0.position(), TrainMod.WHISTLE_SOUND.get(), 0.78F, 1.12F);
               message(var0, "incoming");
               var1.hurtAndBreak(1,var0,var1 == var0.getOffhandItem()
                   ? net.minecraft.world.entity.EquipmentSlot.OFFHAND : net.minecraft.world.entity.EquipmentSlot.MAINHAND);
            }
         }
      }
   }

   static void tick(Post var0) {
      int var1 = var0.getServer().getTickCount();
      Iterator var2 = ARRIVALS.values().iterator();

      while (var2.hasNext()) {
         TrainService.Arrival var3 = (TrainService.Arrival)var2.next();
         ServerPlayer var4 = var0.getServer().getPlayerList().getPlayer(var3.player());
         if (var4 != null && var4.level() == var3.world()) {
            if (var1 == var3.reply()) {
               sound(var3.world(), var3.path().at(-1.0), TrainMod.WHISTLE_REPLY.get(), 1.9F, 0.79F);
            }

            if (var1 == var3.portal()) {
               TrainNet.portal(var3.world(), var3.path().at(0.0).add(0.0, 1.22, 0.0), var3.path().direction(0.0), 1.72F, 160);
            }

            if (var1 >= var3.arrive()) {
               var2.remove();
               ServerLevel var5 = var3.world();
               TrainCar var6 = (TrainCar)TrainMod.CAR.get().create(var5);
               if (var6 != null) {
                  var6.setUUID(var3.train());
                  var6.configure(var3.path(), var3.player(), null, 0, -1.9);
                  if (var5.addFreshEntity(var6)) {
                     ArrayList<TrainCar> var7 = new ArrayList<>();
                     var7.add(var6);

                     for (int var8 = 1; var8 < 3; var8++) {
                        TrainCar var9 = (TrainCar)TrainMod.CAR.get().create(var5);
                        if (var9 == null) {
                           break;
                        }

                        var9.configure(var3.path(), var3.player(), var6.getUUID(), var8, -1.9);
                        if (!var5.addFreshEntity(var9)) {
                           break;
                        }

                        var7.add(var9);
                     }

                     if (var7.size() < 3) {
                        var7.forEach(Entity::discard);
                        message(var4, "unloaded");
                     } else {
                        TrainNet.route(var6);
                     }
                  }
               }
            }
         } else {
            var2.remove();
            TrainNet.route(var3.world(), var3.path().at(0.0), var3.train(), List.of());
         }
      }

      HornStrike.tick(var0.getServer(), var1);
   }

   static void message(ServerPlayer var0, String var1) {
      var0.displayClientMessage(Component.translatable("psychiatryk_train." + var1), true);
   }

   static void sound(ServerLevel var0, Vec3 var1, SoundEvent var2, float var3, float var4) {
      var0.playSound(null, var1.x, var1.y, var1.z, var2, SoundSource.PLAYERS, var3, var4);
   }

   static ListTag savePath(List<Vec3> var0) {
      ListTag var1 = new ListTag();

      for (Vec3 var3 : var0) {
         CompoundTag var4 = new CompoundTag();
         var4.putDouble("X", var3.x);
         var4.putDouble("Y", var3.y);
         var4.putDouble("Z", var3.z);
         var1.add(var4);
      }

      return var1;
   }

   static List<Vec3> loadPath(CompoundTag var0) {
      ListTag var1 = var0.getList("Route", 10);
      ArrayList var2 = new ArrayList();

      for (int var3 = 0; var3 < Math.min(20, var1.size()); var3++) {
         CompoundTag var4 = var1.getCompound(var3);
         Vec3 var5 = new Vec3(var4.getDouble("X"), var4.getDouble("Y"), var4.getDouble("Z"));
         if (!Double.isFinite(var5.lengthSqr()) || !var2.isEmpty() && var5.distanceTo((Vec3)var2.getLast()) > 48.0) {
            break;
         }

         if (var2.isEmpty() || var5.distanceToSqr((Vec3)var2.getLast()) > 0.01) {
            var2.add(var5);
         }
      }

      return var2;
   }

   static void stop(ServerStoppedEvent var0) {
      ARRIVALS.clear();
      HornStrike.clear();
   }

   private record Arrival(UUID train, UUID player, ServerLevel world, TrainPath path, int reply, int portal, int arrive) {
   }
}
