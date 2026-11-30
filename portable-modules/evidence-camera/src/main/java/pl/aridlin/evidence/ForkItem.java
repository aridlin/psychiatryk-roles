package pl.aridlin.evidence;

import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public final class ForkItem extends Item {
    static final int DURATION = 600;
    static final float RADIUS = 9;
    private static final int MAX_FLIGHT_TICKS = 80;
    static final net.neoforged.neoforge.registries.DeferredItem<ForkItem> ITEM = EvidenceCamera.ITEMS.register("fork", () -> new ForkItem(new Item.Properties().durability(1024)));
    static final java.util.function.Supplier<EntityType<Projectile>> THROWN = EvidenceCamera.ENTITIES.register("fork", () -> EntityType.Builder
        .<Projectile>of(Projectile::new, MobCategory.MISC).sized(.28f,.28f).noSave().clientTrackingRange(8).updateInterval(1)
        .build(EvidenceCamera.id("fork").toString()));

    private ForkItem(Properties properties) { super(properties); }
    @Override public int getEnchantmentValue() { return 12; }
    @Override public void appendHoverText(ItemStack stack, TooltipContext context, java.util.List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("item.evidence_camera.fork.recall").withStyle(ChatFormatting.GRAY));
    }
    static void register() {} // Called before the deferred registers are attached to the mod bus.

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        var stack = player.getItemInHand(hand);
        if (player.getCooldowns().isOnCooldown(this)) return InteractionResultHolder.fail(stack);
        if (level instanceof ServerLevel world && player instanceof ServerPlayer owner) {
            var returns = ForkReturns.get(owner.server);
            if (returns.pending(owner.getUUID())) return InteractionResultHolder.fail(stack);
            var projectile = new Projectile(THROWN.get(), world);
            projectile.setOwner(owner);
            projectile.thrower = owner.getUUID();
            projectile.setPos(owner.getEyePosition().add(owner.getLookAngle().scale(.32)));
            projectile.shootFromRotation(owner, owner.getXRot(), owner.getYRot(), 0, 1.8f, 0);
            if (!world.addFreshEntity(projectile)) return InteractionResultHolder.fail(stack);
            owner.getCooldowns().addCooldown(this, MAX_FLIGHT_TICKS);
            stack.hurtAndBreak(1,owner,net.minecraft.world.entity.LivingEntity.getSlotForHand(hand));
            returns.take(owner, projectile.getUUID(), stack.split(1), MAX_FLIGHT_TICKS);
            world.playSound(null, owner.blockPosition(), SoundEvents.TRIDENT_THROW.value(), SoundSource.PLAYERS, .8f, 1.19f);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }

    static final class Projectile extends ThrowableItemProjectile {
        private UUID thrower;

        Projectile(EntityType<? extends Projectile> type, Level world) { super(type, world); }
        @Override protected Item getDefaultItem() { return ITEM.get(); }
        @Override protected boolean canHitEntity(Entity target) {
            return target instanceof LivingEntity living && living.isAlive() && super.canHitEntity(target);
        }

        @Override protected void onHit(HitResult hit) {
            if (!(level() instanceof ServerLevel world)) return;
            var server = world.getServer();
            if (thrower == null || !ForkReturns.get(server).landed(server, thrower, getUUID(), DURATION)) {
                discard();
                return;
            }
            LivingEntity target = hit instanceof EntityHitResult entity && entity.getEntity() instanceof LivingEntity living ? living : null;
            boolean dome = target != null && !target.onGround();
            Vec3 contact = target == null ? hit.getLocation() : contactWith(target);
            Vec3 center = target == null ? contact : target.position().add(0, dome ? -.035 : target.getBbHeight() * .5, 0);
            if (target != null) {
                target.setDeltaMovement(Vec3.ZERO);
                target.hurtMarked = true;
                target.resetFallDistance();
                if (target instanceof ServerPlayer player && player.connection != null) {
                    player.connection.send(new ClientboundSetEntityMotionPacket(player));
                }
            }
            Vec3 outward = hit instanceof BlockHitResult block
                ? Vec3.atLowerCornerOf(block.getDirection().getNormal())
                : getDeltaMovement().normalize().reverse();
            if (outward.lengthSqr() < .001) outward = new Vec3(0, 1, 0);
            ForkFields.open(world, getUUID(), target, center, contact, outward, dome);
            world.playSound(null, net.minecraft.core.BlockPos.containing(contact), SoundEvents.AMETHYST_BLOCK_BREAK, SoundSource.PLAYERS, 1f, .76f);
            discard();
        }

        private Vec3 contactWith(LivingEntity target) {
            var bounds = target.getBoundingBox();
            Vec3 from = position();
            return bounds.clip(from, from.add(getDeltaMovement())).orElseGet(() -> {
                // Vanilla also accepts grazes outside the body. Project those onto the surface.
                Vec3 center = bounds.getCenter();
                Vec3 atHeight = new Vec3(center.x, Math.clamp(from.y, bounds.minY, bounds.maxY), center.z);
                return bounds.clip(from, atHeight).orElse(atHeight);
            });
        }

        @Override public void tick() {
            super.tick();
            if (!level().isClientSide() && tickCount >= MAX_FLIGHT_TICKS) discard();
        }
    }
}
