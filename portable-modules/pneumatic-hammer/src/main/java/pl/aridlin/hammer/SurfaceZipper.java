package pl.aridlin.hammer;

import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;

final class SurfaceZipper extends Item {
    SurfaceZipper(Properties properties) { super(properties); }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(player.getItemInHand(hand));
    }

    @Override public int getUseDuration(ItemStack stack, LivingEntity user) { return 72000; }
    @Override public UseAnim getUseAnimation(ItemStack stack) { return UseAnim.SPEAR; }

    @Override public void releaseUsing(ItemStack stack, Level level, LivingEntity user, int remaining) {
        if (!(level instanceof ServerLevel world) || !(user instanceof ServerPlayer player)) return;
        int age = getUseDuration(stack, user) - remaining;
        if (age < 3) return;
        var flying = new Thrown(player, world);
        flying.setItem(stack.copyWithCount(1));
        flying.noRefund = player.isCreative();
        flying.shootFromRotation(player, player.getXRot(), player.getYRot(), 0, 1.65F + Math.min(age, 12) * .095F, 0);
        if (!world.addFreshEntity(flying)) return;
        stack.consume(1, player);
        player.swing(player.getUsedItemHand(), true);
        player.getCooldowns().addCooldown(this, 7);
        world.playSound(null, player.blockPosition(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, .85F, 1.4F);
    }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("pneumatic_hammer.zipper.throw"));
        lines.add(Component.translatable("pneumatic_hammer.zipper.grab"));
    }

    static final class Thrown extends ThrowableItemProjectile {
        private boolean noRefund;

        Thrown(EntityType<? extends Thrown> type, Level level) { super(type, level); }
        Thrown(LivingEntity owner, Level level) { super(HammerMod.THROWN_ZIPPER.get(), owner, level); }

        @Override protected Item getDefaultItem() { return HammerMod.ZIPPER.get(); }
        @Override protected boolean canHitEntity(Entity entity) { return false; }

        @Override protected void onHitBlock(BlockHitResult hit) {
            super.onHitBlock(hit);
            if (!(level() instanceof ServerLevel world) || isRemoved()) return;
            if (!(getOwner() instanceof ServerPlayer player) || !ZipperPanel.install(world, player, hit, getItem(), noRefund)) {
                refund();
                return;
            }
            world.playSound(null, blockPosition(), SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 1, 1.28F);
            discard();
        }

        private void refund() {
            if (!noRefund) spawnAtLocation(getItem().copy());
            discard();
        }

        @Override public void tick() {
            super.tick();
            if (!level().isClientSide && !isRemoved() && tickCount > 65) refund();
        }

        @Override public void addAdditionalSaveData(net.minecraft.nbt.CompoundTag tag) {
            super.addAdditionalSaveData(tag);
            tag.putBoolean("NoRefund", noRefund);
        }

        @Override public void readAdditionalSaveData(net.minecraft.nbt.CompoundTag tag) {
            super.readAdditionalSaveData(tag);
            noRefund = tag.getBoolean("NoRefund");
        }
    }
}
