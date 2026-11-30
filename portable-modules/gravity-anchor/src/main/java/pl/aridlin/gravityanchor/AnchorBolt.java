package pl.aridlin.gravityanchor;

import gravitychanger.api.GravityChangerAPI;
import gravitychanger.util.RotationUtil;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.network.syncher.SynchedEntityData.Builder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ClipContext.Block;
import net.minecraft.world.level.ClipContext.Fluid;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult.Type;

final class AnchorBolt extends Entity {
   private static final EntityDataAccessor<Integer> FACE = SynchedEntityData.defineId(AnchorBolt.class, EntityDataSerializers.INT);
   private static final EntityDataAccessor<Integer> INDEX = SynchedEntityData.defineId(AnchorBolt.class, EntityDataSerializers.INT);
   private static final EntityDataAccessor<Optional<UUID>> GROUP = SynchedEntityData.defineId(AnchorBolt.class, EntityDataSerializers.OPTIONAL_UUID);
   private static final EntityDataAccessor<CompoundTag> LATCH_POSITION = SynchedEntityData.defineId(AnchorBolt.class, EntityDataSerializers.COMPOUND_TAG);
   private static final int LIFETIME = 1200;
   static final byte IMPACT_EVENT = 62;
   private UUID owner;
   private BlockPos support;
   private long expiresAt;
   private int flightTicks;

   AnchorBolt(EntityType<? extends AnchorBolt> var1, Level var2) {
      super(var1, var2);
      this.setNoGravity(true);
      this.noPhysics = true;
   }

   protected void defineSynchedData(Builder var1) {
      var1.define(FACE, -1);
      var1.define(INDEX, -1);
      var1.define(GROUP, Optional.empty());
      var1.define(LATCH_POSITION, new CompoundTag());
   }

   void launch(Player var1, int var2, UUID var3) {
      this.owner = var1.getUUID();
      this.entityData.set(INDEX, var2);
      this.entityData.set(GROUP, Optional.of(var3));
      Vec3 var4 = RotationUtil.vecPlayerToWorld(Vec3.directionFromRotation(var1.getXRot(), var1.getYRot()), GravityChangerAPI.getGravityDirection(var1));
      this.setPos(var1.getEyePosition().add(var4.scale(0.27)));
      this.setDeltaMovement(var4.scale(2.5));
      this.setYRot((float)Math.toDegrees(Math.atan2(-var4.x, var4.z)));
      this.setXRot((float)Math.toDegrees(Math.atan2(-var4.y, var4.horizontalDistance())));
   }

   Vec3 fieldPosition() {
      CompoundTag var1 = (CompoundTag)this.entityData.get(LATCH_POSITION);
      return var1.isEmpty() ? this.position() : new Vec3(var1.getDouble("X"), var1.getDouble("Y"), var1.getDouble("Z"));
   }

   private void syncLatchPosition() {
      CompoundTag var1 = new CompoundTag();
      var1.putDouble("X", this.getX());
      var1.putDouble("Y", this.getY());
      var1.putDouble("Z", this.getZ());
      this.entityData.set(LATCH_POSITION, var1);
   }

   boolean ownedBy(Player var1) {
      return var1.getUUID().equals(this.owner);
   }

   boolean latched() {
      return (Integer)this.entityData.get(FACE) >= 0;
   }

   Direction face() {
      return Direction.from3DDataValue((Integer)this.entityData.get(FACE));
   }

   int index() {
      return (Integer)this.entityData.get(INDEX);
   }

   UUID group() {
      return this.entityData.get(GROUP).orElse(this.getUUID());
   }

   public void onAddedToLevel() {
      super.onAddedToLevel();
      AnchorFields.add(this);
   }

   public void onRemovedFromLevel() {
      AnchorFields.remove(this);
      super.onRemovedFromLevel();
   }

   public void tick() {
      super.tick();
      if (!this.level().isClientSide) {
         ServerLevel var1 = (ServerLevel)this.level();
         if (!this.latched()) {
            if (++this.flightTicks > 18) {
               this.discard();
            } else {
               Player var2 = this.owner == null ? null : var1.getPlayerByUUID(this.owner);
               if (var2 == null) {
                  this.discard();
               } else {
                  Vec3 var3 = this.position().add(this.getDeltaMovement());
                  BlockHitResult var4 = var1.clip(new ClipContext(this.position(), var3, Block.COLLIDER, Fluid.NONE, var2));
                  if (var4.getType() == Type.BLOCK) {
                     this.latch(var1, var2, var4);
                  } else {
                     this.setPos(var3);
                  }
               }
            }
         } else {
            if (var1.getGameTime() >= this.expiresAt || this.support == null || !var1.getBlockState(this.support).isFaceSturdy(var1, this.support, this.face())
               )
             {
               this.discard();
            }
         }
      }
   }

   private void latch(ServerLevel var1, Player var2, BlockHitResult var3) {
      BlockPos var4 = var3.getBlockPos();
      Direction var5 = var3.getDirection();
      if (var1.mayInteract(var2, var4) && var1.getBlockState(var4).isFaceSturdy(var1, var4, var5)) {
         List<AnchorBolt> var6 = AnchorFields.bolts(var1).stream().filter(var2x -> var2x != this && var2x.ownedBy(var2)).toList();
         if (this.index() > 0) {
            AnchorBolt var7 = var6.stream()
               .filter(var1x -> var1x.latched() && this.group().equals(var1x.group()) && var1x.index() == this.index() - 1)
               .findFirst()
               .orElse(null);
            double var8 = var7 == null ? Double.POSITIVE_INFINITY : var7.position().distanceTo(var3.getLocation());
            if (var8 < 2.0 || var8 > 22.0) {
               var2.displayClientMessage(Component.translatable("gravity_anchor.spacing"), true);
               this.discard();
               return;
            }
         } else {
            var6.forEach(Entity::discard);
         }

         this.support = var4.immutable();
         this.setPos(var3.getLocation().add(Vec3.atLowerCornerOf(var5.getNormal()).scale(0.055)));
         this.syncLatchPosition();
         this.entityData.set(FACE, var5.get3DDataValue());
         this.setDeltaMovement(Vec3.ZERO);
         this.expiresAt = var1.getGameTime() + 1200L;
         if (this.index() >= 0) {
            var6.stream().filter(var1x -> this.group().equals(var1x.group())).forEach(var1x -> var1x.expiresAt = this.expiresAt);
            var2.displayClientMessage(
               Component.translatable(this.index() == 2 ? "gravity_anchor.tunnel.ready" : "gravity_anchor.tunnel.progress", new Object[]{this.index() + 1}),
               true
            );
         }

         var1.playSound(null, var4, GravityAnchor.THUNK.get(), SoundSource.BLOCKS, 1.0F, 0.88F);
         var1.broadcastEntityEvent(this, (byte)62);
         AnchorFields.invalidate(var1);
      } else {
         this.discard();
      }
   }

   public boolean isPickable() {
      return this.latched();
   }

   public InteractionResult interact(Player var1, InteractionHand var2) {
      if (!this.latched()) {
         return InteractionResult.PASS;
      } else if (this.level().isClientSide) {
         return InteractionResult.SUCCESS;
      } else if (!this.ownedBy(var1) && !var1.hasPermissions(2)) {
         return InteractionResult.FAIL;
      } else {
         List<AnchorBolt> var3 = AnchorFields.bolts(this.level()).stream().filter(var1x -> this.group().equals(var1x.group())).toList();
         var3.forEach(Entity::discard);
         return InteractionResult.CONSUME;
      }
   }

   public void handleEntityEvent(byte var1) {
      if (var1 == 62 && this.level().isClientSide) {
         AnchorClient.rattle(this.position());
      } else {
         super.handleEntityEvent(var1);
      }
   }

   protected void readAdditionalSaveData(CompoundTag var1) {
      this.owner = var1.hasUUID("Owner") ? var1.getUUID("Owner") : null;
      if (var1.hasUUID("Group")) {
         this.entityData.set(GROUP, Optional.of(var1.getUUID("Group")));
      }

      this.entityData.set(FACE, var1.getInt("Face"));
      this.entityData.set(INDEX, var1.getInt("Index"));
      this.support = var1.contains("Support") ? BlockPos.of(var1.getLong("Support")) : null;
      this.expiresAt = var1.getLong("Expires");
      this.flightTicks = var1.getInt("FlightTicks");
      if (this.latched()) {
         this.syncLatchPosition();
      }
   }

   protected void addAdditionalSaveData(CompoundTag var1) {
      if (this.owner != null) {
         var1.putUUID("Owner", this.owner);
      }

      var1.putUUID("Group", this.group());
      var1.putInt("Face", (Integer)this.entityData.get(FACE));
      var1.putInt("Index", this.index());
      if (this.support != null) {
         var1.putLong("Support", this.support.asLong());
      }

      var1.putLong("Expires", this.expiresAt);
      var1.putInt("FlightTicks", this.flightTicks);
   }
}
