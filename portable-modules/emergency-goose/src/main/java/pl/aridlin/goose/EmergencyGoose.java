package pl.aridlin.goose;

import java.util.Comparator;
import java.util.Objects;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.FollowOwnerGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

final class EmergencyGoose extends TamableAnimal {
    private static final EntityDataAccessor<ItemStack> CARRIED =
        SynchedEntityData.defineId(EmergencyGoose.class, EntityDataSerializers.ITEM_STACK);
    private static final net.minecraft.tags.TagKey<EntityType<?>> SCOOTERS =
        net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, EmergencyGooseMod.id("scooters"));
    private static final int FLIGHT_TIME = 20 * 30;
    private int carryTicks;
    private int cooldown;
    private double lastSpeed;
    private boolean slowing;
    private boolean airborne;

    EmergencyGoose(EntityType<? extends TamableAnimal> type, Level level) { super(type, level); }

    static AttributeSupplier.Builder attributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 12).add(Attributes.MOVEMENT_SPEED, .32);
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(CARRIED, ItemStack.EMPTY);
    }

    ItemStack carried() { return entityData.get(CARRIED); }
    private void carry(ItemStack stack) { entityData.set(CARRIED, stack); }
    void honk() { sound(GooseSound.HONK, .75F, .91F + random.nextFloat() * .17F); }

    private void sound(GooseSound sound, float volume, float pitch) {
        if (level() instanceof ServerLevel level) {
            playSound(sound.event(level.getGameRules().getBoolean(EmergencyGooseMod.PRIVATE_ASSETS)), volume, pitch);
        }
    }

    @Override protected void playStepSound(net.minecraft.core.BlockPos pos, net.minecraft.world.level.block.state.BlockState state) {
        if (!isPassenger()) sound(GooseSound.STEP, .17F, 1.14F + random.nextFloat() * .18F);
    }

    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new Mischief());
        goalSelector.addGoal(2, new FollowOwnerGoal(this, 1.12, 3, 1));
        goalSelector.addGoal(3, new LookAtPlayerGoal(this, Player.class, 8));
        goalSelector.addGoal(4, new RandomLookAroundGoal(this));
    }

    @Override public void tick() {
        super.tick();
        if (level().isClientSide || !isAlive()) return;
        boolean inAir = !onGround() && !isPassenger() && !isInWater() && getDeltaMovement().y < -.08;
        if (inAir && !airborne) sound(GooseSound.FLUTTER, .32F, 1.06F);
        airborne = inAir;
        if (cooldown > 0) cooldown--;
        if (!carried().isEmpty() && ++carryTicks >= FLIGHT_TIME) putDown();
        if (tickCount % 5 == 0 && carried().isEmpty() && !isPassenger() && getOwner() instanceof Player owner) {
            Entity scooter = owner.getVehicle();
            if (isScooter(scooter) && scooter.getFirstPassenger() == owner && distanceToSqr(scooter) < 5
                && scooter.getDeltaMovement().horizontalDistance() < .18 && startRiding(scooter)) honk();
        }
    }

    @Override public void rideTick() {
        super.rideTick();
        if (level().isClientSide) return;
        Entity vehicle = getVehicle();
        if (!isScooter(vehicle)) return;
        if (vehicle.getFirstPassenger() != getOwner()) {
            stopRiding();
            return;
        }
        double speed = vehicle.getDeltaMovement().horizontalDistance();
        boolean braking = lastSpeed > .10 && lastSpeed - speed > .018;
        if (braking && !slowing) honk();
        slowing = braking;
        lastSpeed = speed;
    }

    private boolean isScooter(Entity entity) {
        return entity != null && entity.getType().is(SCOOTERS);
    }

    @Override public void stopRiding() {
        super.stopRiding();
        lastSpeed = 0;
        slowing = false;
    }

    @Override public InteractionResult mobInteract(Player player, InteractionHand hand) {
        ItemStack offered = player.getItemInHand(hand);
        if (!isOwnedBy(player) || !offered.is(Items.BREAD) || carried().isEmpty()) return InteractionResult.PASS;
        if (!level().isClientSide) {
            ItemStack item = carried();
            carry(ItemStack.EMPTY);
            if (!player.getAbilities().instabuild) offered.shrink(1);
            if (!player.getInventory().add(item) && !item.isEmpty()) {
                var dropped = player.drop(item, false);
                if (dropped != null) dropped.setTarget(player.getUUID());
            }
            cooldown = 20 * 15;
            navigation.stop();
            sound(GooseSound.BREAD, .52F, 1.05F);
        }
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    private void putDown() {
        if (carried().isEmpty()) return;
        ItemStack item = carried();
        carry(ItemStack.EMPTY);
        ItemEntity drop = spawnAtLocation(item);
        if (drop != null && getOwnerUUID() != null) drop.setTarget(getOwnerUUID());
        cooldown = 20 * 15;
    }

    @Override public void die(DamageSource source) {
        if (!level().isClientSide) putDown();
        super.die(source);
    }

    @Override public void addAdditionalSaveData(CompoundTag data) {
        super.addAdditionalSaveData(data);
        if (!carried().isEmpty()) data.put("Carried", carried().save(registryAccess()));
        data.putInt("CarryTicks", carryTicks);
        data.putInt("GooseCooldown", cooldown);
    }

    @Override public void readAdditionalSaveData(CompoundTag data) {
        super.readAdditionalSaveData(data);
        carry(ItemStack.parseOptional(registryAccess(), data.getCompound("Carried")));
        carryTicks = Math.max(0, data.getInt("CarryTicks"));
        cooldown = Math.max(0, data.getInt("GooseCooldown"));
    }

    @Override public boolean isFood(ItemStack stack) { return false; }

    @Override public AgeableMob getBreedOffspring(ServerLevel level, AgeableMob other) { return null; }

    private final class Mischief extends Goal {
        private ItemEntity prize;
        private int scan;

        Mischief() { setFlags(java.util.EnumSet.of(Flag.MOVE, Flag.LOOK)); }

        private boolean canTake(ItemEntity item) {
            return item.isAlive() && !item.hasPickUpDelay() && !item.getItem().isEmpty()
                && (item.getTarget() == null || Objects.equals(item.getTarget(), getOwnerUUID()));
        }

        @Override public boolean canUse() {
            if (getOwner() == null || isPassenger()) return false;
            if (!carried().isEmpty()) return true;
            if (cooldown > 0 || tickCount < scan) return false;
            scan = tickCount + 10;
            prize = level().getEntitiesOfClass(ItemEntity.class, getBoundingBox().inflate(7, 2, 7), this::canTake)
                .stream().min(Comparator.comparingDouble(EmergencyGoose.this::distanceToSqr)).orElse(null);
            return prize != null;
        }

        @Override public boolean canContinueToUse() {
            return getOwner() != null && !isPassenger() && (!carried().isEmpty()
                || prize != null && canTake(prize) && distanceToSqr(prize) < 100);
        }

        @Override public void tick() {
            if (!carried().isEmpty()) {
                if (tickCount % 10 != 0 || getOwner() == null) return;
                Vec3 away = DefaultRandomPos.getPosAway(EmergencyGoose.this, 9, 4, getOwner().position());
                if (away != null) navigation.moveTo(away.x, away.y, away.z, 1.38);
                return;
            }
            if (prize == null || !canTake(prize)) return;
            getLookControl().setLookAt(prize);
            if (distanceToSqr(prize) <= 1.2) {
                ItemStack remainder = prize.getItem().copy();
                carry(remainder.split(1));
                if (remainder.isEmpty()) prize.discard();
                else prize.setItem(remainder);
                carryTicks = 0;
                navigation.stop();
                sound(GooseSound.SNATCH, .42F, 1.18F);
                honk();
            } else if (tickCount % 5 == 0) {
                navigation.moveTo(prize.getX(), prize.getY(), prize.getZ(), 1.18);
            }
        }

        @Override public boolean requiresUpdateEveryTick() { return true; }

        @Override public void stop() { prize = null; navigation.stop(); }
    }
}
