package pl.aridlin.evidence;

import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public final class ForkItem extends Item {
    static final int DURATION = 600;
    static final float RADIUS = 9;
    static final net.neoforged.neoforge.registries.DeferredItem<ForkItem> ITEM = EvidenceCamera.ITEMS.register("fork", () -> new ForkItem(new Item.Properties().durability(1024)));
    static final java.util.function.Supplier<EntityType<Projectile>> THROWN = EvidenceCamera.ENTITIES.register("fork", () -> EntityType.Builder
        .<Projectile>of(Projectile::new, MobCategory.MISC).sized(.28f,.28f).noSave().clientTrackingRange(8).updateInterval(1)
        .build(EvidenceCamera.id("fork").toString()));

    private ForkItem(Properties properties) { super(properties); }
    @Override public int getEnchantmentValue() { return 12; }
    static void register() {} // Called before the deferred registers are attached to the mod bus.

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        var stack = player.getItemInHand(hand);
        if (player.getCooldowns().isOnCooldown(this)) return InteractionResultHolder.fail(stack);
        if (level instanceof ServerLevel world && player instanceof ServerPlayer owner) {
            var projectile = new Projectile(THROWN.get(), world);
            projectile.setOwner(owner);
            projectile.setPos(owner.getEyePosition().add(owner.getLookAngle().scale(.32)));
            projectile.shootFromRotation(owner, owner.getXRot(), owner.getYRot(), 0, 1.8f, 0);
            if (!world.addFreshEntity(projectile)) return InteractionResultHolder.fail(stack);
            owner.getCooldowns().addCooldown(this, DURATION);
            stack.hurtAndBreak(1,owner,net.minecraft.world.entity.LivingEntity.getSlotForHand(hand));
            world.playSound(null, owner.blockPosition(), SoundEvents.TRIDENT_THROW.value(), SoundSource.PLAYERS, .8f, 1.19f);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }

    static final class Projectile extends ThrowableItemProjectile {
        private static final EntityDataAccessor<Boolean> ANCHORED = SynchedEntityData.defineId(Projectile.class, EntityDataSerializers.BOOLEAN);
        private long expires;

        Projectile(EntityType<? extends Projectile> type, Level world) { super(type, world); }
        @Override protected Item getDefaultItem() { return ITEM.get(); }
        @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
            super.defineSynchedData(builder);
            builder.define(ANCHORED, false);
        }
        boolean anchored() { return entityData.get(ANCHORED); }
        @Override protected boolean canHitEntity(Entity target) {
            return target instanceof Player && super.canHitEntity(target);
        }

        @Override protected void onHit(HitResult hit) {
            if (!(level() instanceof ServerLevel world) || !(getOwner() instanceof ServerPlayer owner)) return;
            ServerPlayer target = hit instanceof EntityHitResult entity && entity.getEntity() instanceof ServerPlayer player ? player : null;
            boolean dome = target != null && !target.onGround();
            Vec3 contact = hit.getLocation();
            Vec3 center = target == null ? contact : target.position().add(0, dome ? -.035 : .85, 0);
            if (target != null) {
                target.setDeltaMovement(Vec3.ZERO);
                target.hurtMarked = true;
                target.resetFallDistance();
                if (target.connection != null) target.connection.send(new ClientboundSetEntityMotionPacket(target));
            }
            var field = ForkFields.open(world, owner, target, center, contact, dome);
            if (dome) {
                var anchor = new Projectile(THROWN.get(), world);
                anchor.setPos(contact);
                anchor.setYRot(owner.getYRot());
                anchor.expires = field.end();
                anchor.entityData.set(ANCHORED, true);
                anchor.setNoGravity(true);
                world.addFreshEntity(anchor);
            }
            world.playSound(null, net.minecraft.core.BlockPos.containing(contact), SoundEvents.AMETHYST_BLOCK_BREAK, SoundSource.PLAYERS, 1f, .76f);
            discard();
        }

        @Override public void tick() {
            if (anchored()) {
                if (!level().isClientSide() && level().getGameTime() >= expires) discard();
                return;
            }
            super.tick();
            if (!level().isClientSide() && tickCount > 80) discard();
        }
    }
}
