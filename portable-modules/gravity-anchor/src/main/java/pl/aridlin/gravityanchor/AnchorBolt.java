package pl.aridlin.gravityanchor;

import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

final class AnchorBolt extends Entity {
    private static final EntityDataAccessor<Integer> FACE =
        SynchedEntityData.defineId(AnchorBolt.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> INDEX =
        SynchedEntityData.defineId(AnchorBolt.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Optional<UUID>> GROUP =
        SynchedEntityData.defineId(AnchorBolt.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<CompoundTag> LATCH_POSITION =
        SynchedEntityData.defineId(AnchorBolt.class, EntityDataSerializers.COMPOUND_TAG);
    private static final int LIFETIME = 20 * 60;
    static final byte IMPACT_EVENT = 62;
    private UUID owner;
    private BlockPos support;
    private long expiresAt;
    private int flightTicks;

    AnchorBolt(EntityType<? extends AnchorBolt> type, Level world) {
        super(type, world);
        setNoGravity(true);
        noPhysics = true;
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(FACE, -1);
        builder.define(INDEX, -1);
        builder.define(GROUP, Optional.empty());
        builder.define(LATCH_POSITION, new CompoundTag());
    }

    void launch(Player player, int index, UUID group) {
        owner = player.getUUID();
        entityData.set(INDEX, index);
        entityData.set(GROUP, Optional.of(group));
        Vec3 direction = gravitychanger.util.RotationUtil.vecPlayerToWorld(
            Vec3.directionFromRotation(player.getXRot(), player.getYRot()),
            gravitychanger.api.GravityChangerAPI.getGravityDirection(player));
        setPos(player.getEyePosition().add(direction.scale(.27)));
        setDeltaMovement(direction.scale(2.5));
        setYRot((float) Math.toDegrees(Math.atan2(-direction.x, direction.z)));
        setXRot((float) Math.toDegrees(Math.atan2(-direction.y, direction.horizontalDistance())));
    }

    Vec3 fieldPosition() {
        CompoundTag tag = entityData.get(LATCH_POSITION);
        return tag.isEmpty() ? position() : new Vec3(tag.getDouble("X"), tag.getDouble("Y"), tag.getDouble("Z"));
    }

    private void syncLatchPosition() {
        CompoundTag tag = new CompoundTag();
        tag.putDouble("X", getX());
        tag.putDouble("Y", getY());
        tag.putDouble("Z", getZ());
        entityData.set(LATCH_POSITION, tag);
    }

    boolean ownedBy(Player player) { return player.getUUID().equals(owner); }
    boolean latched() { return entityData.get(FACE) >= 0; }
    Direction face() { return Direction.from3DDataValue(entityData.get(FACE)); }
    int index() { return entityData.get(INDEX); }
    UUID group() { return entityData.get(GROUP).orElse(getUUID()); }

    @Override public void onAddedToLevel() { super.onAddedToLevel(); AnchorFields.add(this); }
    @Override public void onRemovedFromLevel() { AnchorFields.remove(this); super.onRemovedFromLevel(); }

    @Override public void tick() {
        super.tick();
        if (level().isClientSide) return;
        ServerLevel world = (ServerLevel) level();
        if (latched()) {
            if (world.getGameTime() >= expiresAt || support == null
                || !world.getBlockState(support).isFaceSturdy(world, support, face())) discard();
            return;
        }
        if (++flightTicks > 18) { discard(); return; }
        var player = owner == null ? null : world.getPlayerByUUID(owner);
        if (player == null) { discard(); return; }
        Vec3 end = position().add(getDeltaMovement());
        BlockHitResult hit = world.clip(new ClipContext(position(), end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        if (hit.getType() == HitResult.Type.BLOCK) {
            latch(world, player, hit);
        } else {
            setPos(end);
        }
    }

    private void latch(ServerLevel world, Player player, BlockHitResult hit) {
        BlockPos block = hit.getBlockPos();
        Direction normal = hit.getDirection();
        if (!world.mayInteract(player, block) || !world.getBlockState(block).isFaceSturdy(world, block, normal)) {
            discard();
            return;
        }
        var sameOwner = AnchorFields.bolts(world).stream().filter(bolt -> bolt != this && bolt.ownedBy(player)).toList();
        if (index() > 0) {
            AnchorBolt previous = sameOwner.stream().filter(bolt -> bolt.latched() && group().equals(bolt.group())
                && bolt.index() == index() - 1).findFirst().orElse(null);
            double gap = previous == null ? Double.POSITIVE_INFINITY : previous.position().distanceTo(hit.getLocation());
            if (gap < 2 || gap > 22) {
                player.displayClientMessage(Component.translatable("gravity_anchor.spacing"), true);
                discard();
                return;
            }
        } else {
            sameOwner.forEach(Entity::discard);
        }
        support = block.immutable();
        setPos(hit.getLocation().add(Vec3.atLowerCornerOf(normal.getNormal()).scale(.055)));
        syncLatchPosition();
        entityData.set(FACE, normal.get3DDataValue());
        setDeltaMovement(Vec3.ZERO);
        expiresAt = world.getGameTime() + LIFETIME;
        if (index() >= 0) {
            sameOwner.stream().filter(bolt -> group().equals(bolt.group())).forEach(bolt -> bolt.expiresAt = expiresAt);
            player.displayClientMessage(Component.translatable(index() == 2 ? "gravity_anchor.tunnel.ready" : "gravity_anchor.tunnel.progress", index() + 1), true);
        }
        world.playSound(null, block, GravityAnchor.THUNK.get(), SoundSource.BLOCKS, 1.0F, .88F);
        world.broadcastEntityEvent(this, IMPACT_EVENT);
        AnchorFields.invalidate(world);
    }

    @Override public boolean isPickable() { return latched(); }

    @Override public InteractionResult interact(Player player, InteractionHand hand) {
        if (!latched()) return InteractionResult.PASS;
        if (level().isClientSide) return InteractionResult.SUCCESS;
        if (!ownedBy(player) && !player.hasPermissions(2)) return InteractionResult.FAIL;
        var members = AnchorFields.bolts(level()).stream().filter(bolt -> group().equals(bolt.group())).toList();
        members.forEach(Entity::discard);
        return InteractionResult.CONSUME;
    }

    @Override public void handleEntityEvent(byte value) {
        if (value == IMPACT_EVENT && level().isClientSide) AnchorClient.rattle(position());
        else super.handleEntityEvent(value);
    }

    @Override protected void readAdditionalSaveData(CompoundTag tag) {
        owner = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        if (tag.hasUUID("Group")) entityData.set(GROUP, Optional.of(tag.getUUID("Group")));
        entityData.set(FACE, tag.getInt("Face"));
        entityData.set(INDEX, tag.getInt("Index"));
        support = tag.contains("Support") ? BlockPos.of(tag.getLong("Support")) : null;
        expiresAt = tag.getLong("Expires");
        flightTicks = tag.getInt("FlightTicks");
        if (latched()) syncLatchPosition();
    }

    @Override protected void addAdditionalSaveData(CompoundTag tag) {
        if (owner != null) tag.putUUID("Owner", owner);
        tag.putUUID("Group", group());
        tag.putInt("Face", entityData.get(FACE));
        tag.putInt("Index", index());
        if (support != null) tag.putLong("Support", support.asLong());
        tag.putLong("Expires", expiresAt);
        tag.putInt("FlightTicks", flightTicks);
    }
}
