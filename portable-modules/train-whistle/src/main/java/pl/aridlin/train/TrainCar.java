package pl.aridlin.train;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.network.syncher.SynchedEntityData.Builder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

final class TrainCar extends Entity {
   static final int CARS = 3;
   static final double COUPLING = 4.9;
   private static final double MAX_SPEED = 0.43;
   private static final EntityDataAccessor<Integer> CAR = SynchedEntityData.defineId(TrainCar.class, EntityDataSerializers.INT);
   private static final EntityDataAccessor<Float> SPEED = SynchedEntityData.defineId(TrainCar.class, EntityDataSerializers.FLOAT);
   private static final EntityDataAccessor<Float> DISTANCE = SynchedEntityData.defineId(TrainCar.class, EntityDataSerializers.FLOAT);
   private UUID engineId;
   private UUID owner;
   private TrainPath path;
   private double progress;
   private double speed;
   private int dwell;
   private boolean stationReached;
   private boolean terminalReached;
   private boolean braking;
   private int exitPortalTick = -1000;
   private int syncClock;
   private int missingEngine;
   private final SimpleContainer cargo = new SimpleContainer(27) {
      public boolean stillValid(Player var1) {
         return TrainCar.this.isAlive() && var1.distanceToSqr(TrainCar.this) < 100.0;
      }
   };
   private double updateX;
   private double updateY;
   private double updateZ;
   private float updateYaw;
   private float updatePitch;
   private int updateTicks;

   TrainCar(EntityType<? extends TrainCar> var1, Level var2) {
      super(var1, var2);
      this.noPhysics = true;
      this.setNoGravity(true);
   }

   void configure(TrainPath var1, UUID var2, UUID var3, int var4, double var5) {
      this.path = var1;
      this.owner = var2;
      this.engineId = var3;
      this.entityData.set(CAR, var4);
      this.progress = var5;
      this.entityData.set(DISTANCE, (float)(var5 - var4 * 4.9));
      this.moveAlong(var1, var5 - var4 * 4.9);
   }

   int index() {
      return (Integer)this.entityData.get(CAR);
   }

   float rollingSpeed() {
      return (Float)this.entityData.get(SPEED);
   }

   float distance() {
      return (Float)this.entityData.get(DISTANCE);
   }

   UUID owner() {
      return this.owner;
   }

   TrainPath path() {
      return this.path;
   }

   protected void defineSynchedData(Builder var1) {
      var1.define(CAR, 0);
      var1.define(SPEED, 0.0F);
      var1.define(DISTANCE, 0.0F);
   }

   public boolean isPickable() {
      return !this.isRemoved();
   }

   public boolean isPushable() {
      return false;
   }

   public InteractionResult interact(Player var1, InteractionHand var2) {
      if (var2 != InteractionHand.MAIN_HAND) {
         return InteractionResult.PASS;
      } else {
         if (!this.level().isClientSide && var1 instanceof ServerPlayer var3) {
            if (this.index() == 2 && scooter(var3.getVehicle())) {
               if (this.rollingSpeed() > 0.08F || !var3.getVehicle().startRiding(this)) {
                  return InteractionResult.FAIL;
               }
            } else if (var3.isShiftKeyDown()) {
               if (this.index() == 2 && var3.getItemInHand(var2).is(TrainMod.WHISTLE.get())) {
                  Optional var4 = this.getPassengers().stream().filter(TrainCar::scooter).findFirst();
                  if (var4.isPresent() && this.rollingSpeed() <= 0.08F) {
                     Entity var5 = (Entity)var4.get();
                     Vec3 var6 = this.position().add(Vec3.directionFromRotation(0.0F, this.getYRot() + 90.0F).scale(2.3)).add(0.0, 0.15, 0.0);
                     if (this.level().noCollision(var5, var5.getBoundingBox().move(var6.subtract(var5.position())))) {
                        var5.stopRiding();
                        var5.setPos(var6);
                     }
                  }
               } else if (this.index() == 2) {
                  var3.openMenu(
                     new SimpleMenuProvider(
                        (var1x, var2x, var3x) -> ChestMenu.threeRows(var1x, var2x, this.cargo), Component.translatable("psychiatryk_train.cargo")
                     )
                  );
               } else {
                  this.toggleBrake(var3);
               }
            } else if (!var3.startRiding(this)) {
               return InteractionResult.FAIL;
            }
         }

         return InteractionResult.sidedSuccess(this.level().isClientSide);
      }
   }

   void toggleBrake(ServerPlayer var1) {
      TrainCar var2 = this.engine();
      if (var2 != null) {
         if (var2.path != null) {
            if (var2.dwell > 0) {
               var2.dwell = 0;
               var2.braking = false;
               TrainService.message(var1, "departing");
            } else if (var2.progress >= var2.path.length() - 0.5) {
               TrainService.message(var1, "end");
            } else {
               var2.braking = !var2.braking;
               var1.displayClientMessage(Component.translatable(var2.braking ? "psychiatryk_train.brake_on" : "psychiatryk_train.brake_off"), true);
            }
         }
      }
   }

   private static boolean scooter(Entity var0) {
      if (var0 == null) {
         return false;
      } else {
         ResourceLocation var1 = BuiltInRegistries.ENTITY_TYPE.getKey(var0.getType());
         return var1.getNamespace().equals("goplanska_kukirin") && var1.getPath().contains("scooter");
      }
   }

   protected boolean canAddPassenger(Entity var1) {
      return scooter(var1)
         ? this.index() == 2 && this.getPassengers().isEmpty()
         : var1 instanceof Player && this.getPassengers().stream().noneMatch(TrainCar::scooter) && this.getPassengers().size() < (this.index() == 0 ? 1 : 2);
   }

   protected Vec3 getPassengerAttachmentPoint(Entity var1, EntityDimensions var2, float var3) {
      if (scooter(var1)) {
         return new Vec3(0.0, 1.64, 0.0);
      } else {
         int var4 = this.getPassengers().indexOf(var1);
         double var5 = this.index() == 0 ? -1.05 : (var4 == 0 ? -0.94 : 0.95);
         return new Vec3(this.index() == 0 ? 0.05 : 0.25, this.index() == 0 ? 1.08 : 0.86, var5).yRot(-this.getYRot() * (float) (Math.PI / 180.0));
      }
   }

   private TrainCar engine() {
      if (this.index() == 0) {
         return this;
      } else {
         return this.level() instanceof ServerLevel var1 && this.engineId != null && var1.getEntity(this.engineId) instanceof TrainCar var2 ? var2 : null;
      }
   }

   public void tick() {
      super.tick();
      if (this.level().isClientSide) {
         if (this.updateTicks > 0 && !this.isControlledByLocalInstance()) {
            this.lerpPositionAndRotationStep(this.updateTicks--, this.updateX, this.updateY, this.updateZ, this.updateYaw, this.updatePitch);
         }
      } else if (this.level() instanceof ServerLevel var1) {
         if (this.index() > 0) {
            TrainCar var13 = this.engine();
            if (var13 != null && var13.path != null) {
               this.missingEngine = 0;
               this.moveAlong(var13.path, var13.progress - this.index() * 4.9);
               this.entityData.set(SPEED, (float)var13.speed);
               this.entityData.set(DISTANCE, (float)(var13.progress - this.index() * 4.9));
            } else {
               if (++this.missingEngine == 200 && this.getPassengers().isEmpty() && this.cargo.isEmpty()) {
                  this.discard();
               }
            }
         } else if (this.path == null) {
            this.discard();
         } else {
            if (this.dwell > 0) {
               this.dwell--;
            }

            if (this.stationReached && !this.terminalReached && this.dwell > 32 && this.isVehicle()) {
               this.dwell = 32;
            }

            double var12 = !this.braking && this.dwell <= 0 ? 0.43 : 0.0;
            double var4 = this.path.station(this.path.points.size() - 2);
            double var6 = !this.stationReached ? this.path.station(1) : (!this.terminalReached ? var4 : this.path.length() + 9.8 + 3.0);
            double var8 = Math.max(0.0, var6 - this.progress);
            if (var8 < 3.0) {
               var12 = Math.min(var12, Math.sqrt(var8 * 0.048));
            }

            Vec3 var10 = this.path.at(Math.min(var6, this.progress + Math.max(0.1, this.speed)) + 2.0);
            if (!var1.hasChunkAt(BlockPos.containing(var10))) {
               var12 = 0.0;
            }

            this.speed = Mth.approach((float)this.speed, (float)var12, var12 == 0.0 ? 0.046F : 0.022F);
            this.progress = Math.min(var6, this.progress + this.speed);
            if (!this.braking && this.progress >= var6 - 0.035) {
               this.progress = var6;
               this.speed = 0.0;
               if (!this.stationReached) {
                  this.stationReached = true;
                  this.dwell = 55;
                  TrainService.sound(var1, this.position(), TrainMod.WHISTLE_SOUND.get(), 0.62F, 0.87F);
               } else if (!this.terminalReached) {
                  this.terminalReached = true;
                  this.dwell = 70;
                  TrainService.sound(var1, this.position(), TrainMod.WHISTLE_SOUND.get(), 0.65F, 0.8F);
               }
            }

            int var11 = var1.getServer().getTickCount();
            if (this.terminalReached && !this.braking && var11 - this.exitPortalTick >= 165) {
               this.exitPortalTick = var11;
               TrainNet.portal(var1, this.path.at(this.path.length()).add(0.0, 1.22, 0.0), this.path.direction(this.path.length()), 1.72F, 190);
            }

            this.moveAlong(this.path, this.progress);
            if (this.terminalReached && this.progress >= this.path.length() - 0.85) {
               this.unboardAt(var1, var4);
            }

            if (!this.terminalReached || !(this.progress >= var6 - 0.04) || !this.pack(var1, this.blockAt(var4))) {
               this.entityData.set(SPEED, (float)this.speed);
               this.entityData.set(DISTANCE, (float)this.progress);
               if (++this.syncClock >= 40) {
                  this.syncClock = 0;
                  TrainNet.route(this);
               }
            }
         }
      }
   }

   private List<TrainCar> consist(ServerLevel var1) {
      ArrayList var2 = new ArrayList();
      var2.add(this);
      var2.addAll(var1.getEntitiesOfClass(TrainCar.class, this.getBoundingBox().inflate(31.0), var1x -> this.getUUID().equals(var1x.engineId)));
      return var2;
   }

   private BlockPos blockAt(double var1) {
      return BlockPos.containing(this.path.at(var1));
   }

   private void unboardAt(ServerLevel var1, double var2) {
      Vec3 var4 = this.path.at(var2);
      Vec3 var5 = this.path.direction(var2);
      Vec3 var6 = new Vec3(var5.z, 0.0, -var5.x);

      for (TrainCar var8 : this.consist(var1)) {
         for (Entity var10 : var8.getPassengers()) {
            if (var10 instanceof ServerPlayer var11 && var11.getMainHandItem().is(TrainMod.WHISTLE.get())) {
               TrainService.message(var11, "end");
            }

            Vec3 var13 = var4.add(var6.scale(2.25 + var8.index() * 0.35)).add(0.0, 0.12, 0.0);
            if (!var1.noCollision(var10, var10.getBoundingBox().move(var13.subtract(var10.position())))) {
               var13 = var4.add(var6.scale(-2.55)).add(0.0, 0.3, 0.0);
            }

            if (!var1.noCollision(var10, var10.getBoundingBox().move(var13.subtract(var10.position())))) {
               var13 = var4.add(0.0, 1.4, 0.0);
            }

            var10.stopRiding();
            if (var10 instanceof ServerPlayer var12) {
               var12.teleportTo(var1, var13.x, var13.y, var13.z, Set.of(), var12.getYRot(), var12.getXRot());
            } else {
               var10.setPos(var13);
            }

            var10.setDeltaMovement(Vec3.ZERO);
         }
      }
   }

   private boolean pack(ServerLevel var1, BlockPos var2) {
      List<TrainCar> var3 = this.consist(var1);
      if (var3.size() == 3 && !var3.stream().anyMatch(Entity::isVehicle)) {
         for (TrainCar var5 : var3) {
            Containers.dropContents(var1, var2, var5.cargo);
            var5.discard();
         }

         TrainNet.route(var1, this.path.at(1.0), this.getUUID(), List.of());
         return true;
      } else {
         return false;
      }
   }

   private void moveAlong(TrainPath var1, double var2) {
      Vec3 var4 = var1.at(var2);
      Vec3 var5 = var1.direction(var2);
      this.setPos(var4);
      this.setYRot(TrainPath.yaw(var5));
      this.setXRot((float)Math.toDegrees(Math.atan2(-var5.y, var5.horizontalDistance())));
   }

   public void lerpTo(double var1, double var3, double var5, float var7, float var8, int var9) {
      this.updateX = var1;
      this.updateY = var3;
      this.updateZ = var5;
      this.updateYaw = var7;
      this.updatePitch = var8;
      this.updateTicks = Math.max(1, Math.min(3, var9));
   }

   protected void addAdditionalSaveData(CompoundTag var1) {
      var1.putInt("Car", this.index());
      if (this.owner != null) {
         var1.putUUID("Owner", this.owner);
      }

      if (this.engineId != null) {
         var1.putUUID("Engine", this.engineId);
      }

      var1.putDouble("Progress", this.progress);
      var1.putBoolean("Station", this.stationReached);
      var1.putBoolean("Terminal", this.terminalReached);
      var1.putBoolean("ExitRoute", true);
      var1.putBoolean("Brake", this.braking);
      var1.putInt("Dwell", this.dwell);
      if (this.path != null && this.index() == 0) {
         var1.put("Route", TrainService.savePath(this.path.points));
      }

      var1.put("Cargo", this.cargo.createTag(this.registryAccess()));
   }

   protected void readAdditionalSaveData(CompoundTag var1) {
      this.entityData.set(CAR, Mth.clamp(var1.getInt("Car"), 0, 2));
      this.owner = var1.hasUUID("Owner") ? var1.getUUID("Owner") : null;
      this.engineId = var1.hasUUID("Engine") ? var1.getUUID("Engine") : null;
      this.progress = var1.getDouble("Progress");
      this.stationReached = var1.getBoolean("Station");
      this.terminalReached = var1.getBoolean("Terminal");
      this.braking = var1.getBoolean("Brake");
      this.dwell = var1.getInt("Dwell");
      List var2 = TrainService.loadPath(var1);
      if (var2.size() >= 2) {
         if (!var1.getBoolean("ExitRoute")) {
            Vec3 var3 = TrainPath.horizontal(((Vec3)var2.getLast()).subtract((Vec3)var2.get(var2.size() - 2)));
            var2.add(((Vec3)var2.getLast()).add(var3.scale(13.0)));
         }

         this.path = new TrainPath(var2);
      }

      this.cargo.fromTag(var1.getList("Cargo", 10), this.registryAccess());
   }

   boolean stow(ServerPlayer var1) {
      return var1.getUUID().equals(this.owner) && this.index() == 0 && !(this.speed > 0.025) && this.path != null
         ? this.pack(var1.serverLevel(), var1.blockPosition())
         : false;
   }
}
