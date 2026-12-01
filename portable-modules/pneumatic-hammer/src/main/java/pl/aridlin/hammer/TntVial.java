package pl.aridlin.hammer;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;

final class TntVial extends Item {
    private static final int WINDUP_TICKS = 15;

    TntVial(Properties properties) { super(properties); }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(player.getItemInHand(hand));
    }

    @Override public UseAnim getUseAnimation(ItemStack stack) { return UseAnim.SPEAR; }
    @Override public int getUseDuration(ItemStack stack, LivingEntity user) { return 72000; }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("pneumatic_hammer.tnt_vial.throw").withStyle(ChatFormatting.GRAY));
    }

    @Override public void releaseUsing(ItemStack stack, Level level, LivingEntity user, int remaining) {
        int held = getUseDuration(stack, user) - remaining;
        if (!(level instanceof ServerLevel world) || !(user instanceof Player player) || held < 4) return;
        float charge = Mth.clamp(held / (float)WINDUP_TICKS, 0, 1);
        var vial = new Projectile(player, world);
        vial.setItem(stack.copyWithCount(1));
        vial.shootFromRotation(player, player.getXRot(), player.getYRot(), -4, .45F + 1.22F * charge, .75F);
        if (!world.addFreshEntity(vial)) return;
        stack.consume(1, player);
        player.getCooldowns().addCooldown(this, 8);
        world.playSound(null, player.blockPosition(), SoundEvents.SNOWBALL_THROW, SoundSource.PLAYERS, .65F, .83F);
    }

    static final class Projectile extends ThrowableItemProjectile {
        Projectile(EntityType<? extends Projectile> type, Level level) { super(type, level); }
        Projectile(LivingEntity owner, Level level) { super(HammerMod.THROWN_VIAL.get(), owner, level); }

        @Override protected Item getDefaultItem() { return HammerMod.TNT_VIAL.get(); }

        @Override protected void onHit(HitResult hit) {
            super.onHit(hit);
            if (!(level() instanceof ServerLevel world) || isRemoved()) return;
            var at = hit.getLocation();
            world.playSound(null, blockPosition(), SoundEvents.GLASS_BREAK, SoundSource.BLOCKS, 1F, 1.15F);
            world.explode(this, at.x, at.y, at.z, 2.0F, Level.ExplosionInteraction.TNT);
            discard();
        }

        @Override public void tick() {
            super.tick();
            if (!level().isClientSide && tickCount > 160) discard();
        }
    }
}
