package pl.aridlin.hammer;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

final class HandWinch extends Item {
    private static final double CAST_RANGE = 14;
    private static final int FLIGHT_TICKS = 8;
    private static final int REEL_TICKS = 16;
    private static final ResourceKey<DamageType> IMPALE = ResourceKey.create(Registries.DAMAGE_TYPE, HammerMod.id("winch_spike"));

    HandWinch(Properties properties) { super(properties); }

    @Override public int getEnchantmentValue() { return 12; }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("pneumatic_hammer.hand_winch.controls").withStyle(ChatFormatting.GRAY));
    }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (hand != InteractionHand.MAIN_HAND || player.isSpectator() || player.isPassenger()
            || player.getCooldowns().isOnCooldown(this)) {
            return InteractionResultHolder.pass(stack);
        }
        if (level instanceof ServerLevel world && player instanceof ServerPlayer owner) {
            Vec3 direction = owner.getLookAngle();
            Vec3 origin = owner.getEyePosition().subtract(0, .1, 0);
            Hook hook = new Hook(HammerMod.WINCH_HOOK.get(), world);
            hook.setOwner(owner);
            hook.origin = origin;
            hook.setPos(origin);
            hook.shoot(direction.x, direction.y, direction.z, 2.4F, 0);
            if (!world.addFreshEntity(hook)) return InteractionResultHolder.fail(stack);
            owner.getCooldowns().addCooldown(this, FLIGHT_TICKS + REEL_TICKS + WinchHitStop.HOLD_TICKS + 6);
            stack.hurtAndBreak(1, owner, EquipmentSlot.MAINHAND);
            owner.swing(InteractionHand.MAIN_HAND, true);
            HammerMod.sound(world, origin, SoundEvents.CROSSBOW_SHOOT, .88F, 1.25F);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }

    private static boolean validTarget(ServerPlayer owner, Entity entity) {
        return entity instanceof LivingEntity target && target != owner && target.isAlive()
            && target.isPickable() && target.isAttackable() && !target.isSpectator() && !target.isPassenger()
            && !(target instanceof Player player && (player.getAbilities().invulnerable || !owner.canHarmPlayer(player)));
    }

    static Vec3 chest(LivingEntity actor, Vec3 feet) {
        return feet.add(0, actor.getBbHeight() * .52, 0);
    }

    static final class Spike extends Item {
        Spike(Properties properties) { super(properties); }
        @Override public int getEnchantmentValue() { return 12; }
        @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
            lines.add(Component.translatable("pneumatic_hammer.winch_spike.controls").withStyle(ChatFormatting.GRAY));
        }
    }

    static final class Hook extends ThrowableProjectile {
        private static final EntityDataAccessor<Integer> TARGET = SynchedEntityData.defineId(Hook.class, EntityDataSerializers.INT);
        private LivingEntity target;
        private Vec3 origin;
        private int reelTicks;

        Hook(EntityType<? extends Hook> type, Level world) { super(type, world); }

        @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
            builder.define(TARGET, -1);
        }

        int targetId() { return getEntityData().get(TARGET); }
        @Override protected double getDefaultGravity() { return .022; }

        @Override protected boolean canHitEntity(Entity entity) {
            return super.canHitEntity(entity) && getOwner() instanceof ServerPlayer owner && validTarget(owner, entity);
        }

        @Override protected void onHit(HitResult hit) {
            if (!(level() instanceof ServerLevel world)) return;
            if (hit instanceof EntityHitResult entityHit && entityHit.getEntity() instanceof LivingEntity living
                && getOwner() instanceof ServerPlayer owner && !owner.isPassenger() && validTarget(owner, living) && origin != null) {
                Vec3 contact = living.getBoundingBox().inflate(.1).clip(position(), position().add(getDeltaMovement()))
                    .orElse(chest(living, living.position()));
                if (contact.distanceToSqr(origin) <= CAST_RANGE * CAST_RANGE) {
                    target = living;
                    getEntityData().set(TARGET, living.getId());
                    setDeltaMovement(Vec3.ZERO);
                    setPos(chest(living, living.position()));
                    WinchHitStop.latch(owner, living, contact);
                    HammerMod.sound(world, contact, SoundEvents.CHAIN_PLACE, 1.05F, .86F);
                    return;
                }
            }
            HammerMod.sound(world, hit.getLocation(), SoundEvents.CHAIN_BREAK, .55F, 1.4F);
            discard();
        }

        @Override public void tick() {
            if (targetId() < 0) {
                super.tick();
                if (!level().isClientSide() && (tickCount >= FLIGHT_TICKS
                    || origin == null || position().distanceToSqr(origin) > CAST_RANGE * CAST_RANGE)) discard();
                return;
            }
            if (level() instanceof ServerLevel world) reel(world);
        }

        private void reel(ServerLevel world) {
            if (!(getOwner() instanceof ServerPlayer owner) || !owner.isAlive() || owner.isSpectator() || owner.isPassenger()
                || owner.level() != world || target == null || target.level() != world || !validTarget(owner, target)
                || reelTicks >= REEL_TICKS || tickCount > FLIGHT_TICKS + WinchHitStop.HOLD_TICKS + REEL_TICKS + 4) {
                discard();
                return;
            }

            Vec3 attached = chest(target, target.position());
            Vec3 destination = chest(owner, owner.position());
            Vec3 pull = destination.subtract(attached);
            double distance = pull.length();
            if (distance > CAST_RANGE + 3 || world.clip(new ClipContext(attached, destination,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, target)).getType() != HitResult.Type.MISS) {
                HammerMod.sound(world, attached, SoundEvents.CHAIN_BREAK, .65F, 1.25F);
                discard();
                return;
            }

            setPos(attached);
            if (WinchHitStop.frozen(owner) || WinchHitStop.frozen(target)) return;
            ++reelTicks;
            double reach = .85 + Math.min(1, target.getBbWidth() * .5);
            if (distance <= reach) {
                impale(owner, world, attached);
                discard();
                return;
            }
            double speed = Math.min(2.45, distance - reach * .75);
            Vec3 step = pull.scale(speed / distance);
            if (target instanceof ServerPlayer player) {
                player.setDeltaMovement(step);
                player.hurtMarked = true;
            } else {
                // Server-controlled mobs, including NoAI targets, need a collision-resolved displacement.
                target.setDeltaMovement(Vec3.ZERO);
                target.move(MoverType.SELF, step);
            }
            if (reelTicks % 3 == 1) HammerMod.sound(world, destination, SoundEvents.CHAIN_PLACE, .52F, 1.25F);
        }

        private void impale(ServerPlayer owner, ServerLevel world, Vec3 contact) {
            ItemStack spike = owner.getOffhandItem();
            if (!spike.is(HammerMod.WINCH_SPIKE.get())) return;
            var type = world.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(IMPALE);
            if (target.hurt(new DamageSource(type, owner), 18)) {
                target.setDeltaMovement(Vec3.ZERO);
                target.hurtMarked = true;
                spike.hurtAndBreak(1, owner, EquipmentSlot.OFFHAND);
                owner.swing(InteractionHand.OFF_HAND, true);
                HammerMod.sound(world, contact, SoundEvents.TRIDENT_HIT, 1.35F, .84F);
                world.sendParticles(net.minecraft.core.particles.ParticleTypes.CRIT,
                    contact.x, contact.y, contact.z, 12, .1, .12, .1, .24);
            }
        }
    }
}
