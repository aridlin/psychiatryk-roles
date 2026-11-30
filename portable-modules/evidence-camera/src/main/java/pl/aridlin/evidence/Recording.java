package pl.aridlin.evidence;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

final class Recording {
   static final int MAX_RADIUS = 12;
   static final int TICKS = 300;
   static final int SAMPLE_INTERVAL = 2;
   final int sampleInterval;
   static final int MAX_ACTORS = 32;
   final BlockPos center;
   final int radius;
   final Vec3 camera;
   final float yaw;
   final float pitch;
   final AABB bounds;
   final boolean sphere;
   final List<BlockState> palette = new ArrayList<>();
   final List<CompoundTag> frames = new ArrayList<>();
   final Map<BlockState, Integer> entries = new HashMap<>();
   final int[] previous;

   Recording(BlockPos var1, int var2, Vec3 var3, float var4, float var5, boolean var6) {
      this(var1, var2, var3, var4, var5, var6, 2);
   }

   private Recording(BlockPos var1, int var2, Vec3 var3, float var4, float var5, boolean var6, int var7) {
      this.sampleInterval = var7;
      this.center = var1;
      this.sphere = var6;
      this.radius = var2;
      this.camera = var3;
      this.yaw = var4;
      this.pitch = var5;
      this.bounds = new AABB(Vec3.atLowerCornerOf(var1.offset(-var2, -var2, -var2)), Vec3.atLowerCornerOf(var1.offset(var2 + 1, var2 + 1, var2 + 1)));
      this.previous = new int[this.width() * this.width() * this.width()];
      Arrays.fill(this.previous, -1);
   }

   Vec3 fieldCenter() {
      return Vec3.atCenterOf(this.center);
   }

   boolean contains(Vec3 var1) {
      return this.sphere ? this.fieldCenter().distanceToSqr(var1) <= this.radius * this.radius : this.bounds.contains(var1);
   }

   private int width() {
      return 2 * this.radius + 1;
   }

   BlockPos relative(int var1) {
      int var2 = this.width();
      return new BlockPos(var1 % var2 - this.radius, var1 / var2 % var2 - this.radius, var1 / (var2 * var2) - this.radius);
   }

   boolean loaded(ServerLevel var1) {
      return var1.isInWorldBounds(this.center)
         && var1.hasChunksAt(this.center.offset(-this.radius, -this.radius, -this.radius), this.center.offset(this.radius, this.radius, this.radius));
   }

   void sample(ServerLevel var1) {
      IntArrayList var2 = new IntArrayList();
      boolean var3 = this.frames.size() % 2 == 0;

      for (int var4 = 0; var3 && var4 < this.previous.length; var4++) {
         BlockPos var5 = this.center.offset(this.relative(var4));
         BlockState var6 = this.contains(Vec3.atCenterOf(var5)) ? var1.getBlockState(var5) : Blocks.AIR.defaultBlockState();
         int var7 = this.entries.computeIfAbsent(var6, var1x -> {
            this.palette.add(var1x);
            return this.palette.size() - 1;
         });
         if (this.previous[var4] != var7) {
            this.previous[var4] = var7;
            var2.add(var4);
            var2.add(var7);
         }
      }

      ListTag var14 = new ListTag();

      for (Entity var17 : var1.getEntitiesOfClass(
         Entity.class, this.bounds, var1x -> !var1x.isRemoved() && this.contains(var1x.position()) && !(var1x instanceof EvidenceCamera.ThrownCamera)
      )) {
         if (var14.size() >= 32) {
            break;
         }

         CompoundTag var18 = new CompoundTag();
         var18.putUUID("id", var17.getUUID());
         var18.putString("type", BuiltInRegistries.ENTITY_TYPE.getKey(var17.getType()).toString());
         var18.putDouble("x", var17.getX() - this.center.getX());
         var18.putDouble("y", var17.getY() - this.center.getY());
         var18.putDouble("z", var17.getZ() - this.center.getZ());
         var18.putByteArray("synced", ReplayEntityData.save(var17));
         if (var17.getVehicle() != null) {
            var18.putUUID("vehicle", var17.getVehicle().getUUID());
         }

         var18.putFloat("vx", (float)var17.getDeltaMovement().x);
         var18.putFloat("vy", (float)var17.getDeltaMovement().y);
         var18.putFloat("vz", (float)var17.getDeltaMovement().z);
         var18.putFloat("yaw", var17.getYRot());
         var18.putFloat("pitch", var17.getXRot());
         if (var17 instanceof LivingEntity var8) {
            var18.putFloat("body", var8.yBodyRot);
            var18.putFloat("head", var8.yHeadRot);
            var18.putBoolean("crouching", var8.isCrouching());
            var18.putBoolean("swinging", var8.swinging);
            var18.putInt("swingTime", var8.swingTime);
            var18.putString("pose", var8.getPose().name());
            if (var17 instanceof Player var9) {
               var18.putString("name", var9.getScoreboardName());
               ItemStack var10 = new ItemStack(Items.PLAYER_HEAD);
               var10.set(DataComponents.PROFILE, new ResolvableProfile(var9.getGameProfile()));
               var18.put("profile", var10.save(var1.registryAccess()));
            }

            for (EquipmentSlot var12 : EquipmentSlot.values()) {
               ItemStack var13 = var8.getItemBySlot(var12);
               if (!var13.isEmpty()) {
                  var18.put(var12.getName(), var13.save(var1.registryAccess()));
               }
            }
         }

         var14.add(var18);
      }

      CompoundTag var16 = new CompoundTag();
      var16.putIntArray("blocks", var2.toIntArray());
      var16.put("actors", var14);
      this.frames.add(var16);
   }

   private CompoundTag encode() {
      CompoundTag var1 = new CompoundTag();
      var1.putInt("version", 1);
      var1.putInt("radius", this.radius);
      var1.putBoolean("sphere", this.sphere);
      var1.putInt("interval", this.sampleInterval);
      var1.putDouble("x", this.camera.x - this.center.getX());
      var1.putDouble("y", this.camera.y - this.center.getY());
      var1.putDouble("z", this.camera.z - this.center.getZ());
      var1.putFloat("yaw", this.yaw);
      var1.putFloat("pitch", this.pitch);
      ListTag var2 = new ListTag();
      this.palette.forEach(var1x -> var2.add(NbtUtils.writeBlockState(var1x)));
      var1.put("palette", var2);
      ListTag var3 = new ListTag();
      var3.addAll(this.frames);
      var1.put("frames", var3);
      return var1;
   }

   void save(ServerLevel var1, UUID var2) throws IOException {
      Path var3 = path(var1, var2);
      Files.createDirectories(var3.getParent());
      Path var4 = Files.createTempFile(var3.getParent(), "recording-", ".tmp");

      try {
         NbtIo.writeCompressed(this.encode(), var4);
         Files.move(var4, var3, StandardCopyOption.ATOMIC_MOVE);
      } finally {
         Files.deleteIfExists(var4);
      }
   }

   static Recording load(ServerLevel var0, UUID var1) throws IOException {
      CompoundTag var2 = NbtIo.readCompressed(path(var0, var1), NbtAccounter.create(46137344L));
      int var3 = var2.getInt("radius");
      if (var2.getInt("version") == 1 && var3 >= 1 && var3 <= 12) {
         int var4 = var2.contains("interval") ? var2.getInt("interval") : 4;
         if (var4 != 2 && var4 != 4) {
            throw new IOException("Invalid sampling interval");
         } else {
            Recording var5 = new Recording(
               BlockPos.ZERO,
               var3,
               new Vec3(var2.getDouble("x"), var2.getDouble("y"), var2.getDouble("z")),
               var2.getFloat("yaw"),
               var2.getFloat("pitch"),
               var2.getBoolean("sphere"),
               var4
            );
            ListTag var6 = var2.getList("palette", 10);

            for (int var7 = 0; var7 < var6.size(); var7++) {
               var5.palette.add(NbtUtils.readBlockState(var0.holderLookup(Registries.BLOCK), var6.getCompound(var7)));
            }

            ListTag var9 = var2.getList("frames", 10);
            if (!var9.isEmpty() && var9.size() <= 300 / var5.sampleInterval + 1) {
               for (int var8 = 0; var8 < var9.size(); var8++) {
                  var5.frames.add(var9.getCompound(var8));
               }

               return var5;
            } else {
               throw new IOException("Invalid clip duration");
            }
         }
      } else {
         throw new IOException("Invalid clip format");
      }
   }

   private static Path path(ServerLevel var0, UUID var1) {
      return var0.getServer().getWorldPath(LevelResource.ROOT).resolve("evidence_camera").resolve(var1 + ".nbt");
   }
}
