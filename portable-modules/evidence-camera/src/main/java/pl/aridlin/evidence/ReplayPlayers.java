package pl.aridlin.evidence;

import com.mojang.authlib.GameProfile;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.Entity.RemovalReason;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.phys.Vec3;

final class ReplayPlayers {
   private static final Map<UUID, ReplayPlayers.Actor> ACTORS = new HashMap<>();
   private static ClientLevel currentStage;
   private static int nextId = -42000;

   static void apply(CompoundTag var0) {
      Minecraft var1 = Minecraft.getInstance();
      ClientLevel var2 = var1.level;
      if (var2 != null && var2.dimension().equals(EvidenceCamera.PLAYBACK)) {
         if (var2 != currentStage) {
            clear();
         }

         currentStage = var2;
         HashSet var3 = new HashSet();
         ListTag var4 = var0.getList("players", 10);

         for (int var5 = 0; var5 < var4.size(); var5++) {
            CompoundTag var6 = var4.getCompound(var5);
            UUID var7 = var6.getUUID("id");
            var3.add(var7);
            ReplayPlayers.Actor var8 = ACTORS.get(var7);
            Vec3 var9 = new Vec3(var6.getDouble("x"), var6.getDouble("y"), var6.getDouble("z"));
            if (var8 == null) {
               ItemStack var10 = ItemStack.parseOptional(var2.registryAccess(), var6.getCompound("profile"));
               ResolvableProfile var11 = (ResolvableProfile)var10.get(DataComponents.PROFILE);
               if (var11 == null) {
                  continue;
               }

               var8 = new ReplayPlayers.Actor(var2, var11.gameProfile());
               var8.moveTo(var9, var6.getFloat("yaw"), var6.getFloat("pitch"));
               var8.setOldPosAndRot();
               var8.setUUID(UUID.nameUUIDFromBytes(("evidence_replay_" + var7).getBytes(StandardCharsets.UTF_8)));
               var8.setId(nextId--);
               var2.addEntity(var8);
               ACTORS.put(var7, var8);
            }

            var8.vehicleId = var6.getInt("stageVehicle");
            var8.lerpTo(var9.x, var9.y, var9.z, var6.getFloat("yaw"), var6.getFloat("pitch"), 2);
            var8.yBodyRot = var6.getFloat("body");
            var8.yHeadRot = var6.getFloat("head");
            List var17 = ReplayEntityData.decode(var8, var6.getByteArray("synced"));
            if (!var17.isEmpty()) {
               var8.getEntityData().assignValues(var17);
            }

            if (var6.contains("pose")) {
               try {
                  var8.setPose(Pose.valueOf(var6.getString("pose")));
               } catch (IllegalArgumentException var16) {
               }
            }

            var8.swinging = var6.getBoolean("swinging");
            var8.swingTime = var6.getInt("swingTime");

            for (EquipmentSlot var14 : EquipmentSlot.values()) {
               if (var14 != EquipmentSlot.BODY) {
                  ItemStack var15 = ItemStack.parseOptional(var2.registryAccess(), var6.getCompound(var14.getName()));
                  if (!ItemStack.matches(var15, var8.getItemBySlot(var14))) {
                     var8.setItemSlot(var14, var15);
                  }
               }
            }
         }

         ACTORS.entrySet().removeIf(var2x -> {
            if (var3.contains(var2x.getKey())) {
               return false;
            } else {
               var2.removeEntity(var2x.getValue().getId(), RemovalReason.DISCARDED);
               return true;
            }
         });
      }
   }

   static void clear() {
      if (currentStage != null) {
         ACTORS.values().forEach(var0 -> currentStage.removeEntity(var0.getId(), RemovalReason.DISCARDED));
      }

      ACTORS.clear();
      currentStage = null;
   }

   private static final class Actor extends RemotePlayer {
      int vehicleId;
      private final Supplier<PlayerSkin> skin;

      Actor(ClientLevel var1, GameProfile var2) {
         super(var1, var2);
         this.skin = Minecraft.getInstance().getSkinManager().lookupInsecure(var2);
         this.setNoGravity(true);
      }

      public PlayerSkin getSkin() {
         return this.skin == null ? super.getSkin() : this.skin.get();
      }

      public Entity getVehicle() {
         return this.vehicleId == 0 ? null : ((ClientLevel)this.level()).getEntity(this.vehicleId);
      }

      public boolean isPassenger() {
         return this.getVehicle() != null;
      }
   }
}
