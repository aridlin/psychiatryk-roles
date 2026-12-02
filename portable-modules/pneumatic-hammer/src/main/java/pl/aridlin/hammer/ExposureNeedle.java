package pl.aridlin.hammer;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

final class ExposureNeedle extends Item {
    private static final int DURATION = 200;

    ExposureNeedle(Properties properties) { super(properties); }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("pneumatic_hammer.exposure_needle.controls").withStyle(ChatFormatting.GRAY));
    }

    static void useOnTarget(PlayerInteractEvent.EntityInteract event) {
        var user = event.getEntity();
        var needle = event.getItemStack();
        if (!needle.is(HammerMod.EXPOSURE_NEEDLE.get()) || user.isSpectator()
            || !(event.getTarget() instanceof LivingEntity target) || !target.isAlive()) return;

        if (target instanceof Player player && !user.canHarmPlayer(player)) return;
        event.setCanceled(true);
        if (user.level().isClientSide) {
            event.setCancellationResult(InteractionResult.SUCCESS);
            return;
        }
        if (!target.addEffect(new MobEffectInstance(HammerMod.EXPOSED, DURATION), user)) {
            event.setCancellationResult(InteractionResult.FAIL);
            return;
        }
        target.invulnerableTime = 0;
        needle.consume(1, user);
        HammerMod.sound(user.level(), target.position(), SoundEvents.BEE_STING, .62F, 1.15F);
        event.setCancellationResult(InteractionResult.CONSUME);
    }

    static void onDamage(LivingIncomingDamageEvent event) {
        var target = event.getEntity();
        if (!target.hasEffect(HammerMod.EXPOSED)) return;
        target.invulnerableTime = 0;
        event.setInvulnerabilityTicks(0);
    }

    static final class Exposed extends MobEffect {
        Exposed() { super(MobEffectCategory.HARMFUL, 0xab164d); }
    }
}
