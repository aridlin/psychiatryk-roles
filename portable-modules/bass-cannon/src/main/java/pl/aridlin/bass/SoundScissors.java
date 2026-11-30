package pl.aridlin.bass;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

final class SoundScissors extends Item {
    SoundScissors() {
        super(new Properties().durability(1024));
    }

    @Override public int getEnchantmentValue() { return 12; }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer server) capture(server,hand);
        return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide());
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (context.getPlayer() instanceof ServerPlayer player) capture(player,context.getHand());
        return InteractionResult.sidedSuccess(context.getLevel().isClientSide());
    }

    private void capture(ServerPlayer player, InteractionHand hand) {
        if (player.getCooldowns().isOnCooldown(this)) return;
        var heard = RecentSounds.select(player);
        var eyes = player.getEyePosition();
        var point = heard == null ? eyes : heard.point();
        net.neoforged.neoforge.network.PacketDistributor.sendToPlayersNear(player.serverLevel(), null,
            eyes.x, eyes.y, eyes.z, 30, new BassNet.Motion(BassNet.Motion.SNIP, player.getId(), point, eyes, 0));
        if (heard == null) {
            player.getCooldowns().addCooldown(this, 7);
            player.displayClientMessage(Component.translatable("psychiatryk_bass.no_sound"), true);
            return;
        }
        ItemStack sample = SoundSample.create(heard);
        if (!player.addItem(sample)) player.drop(sample, false);
        player.getCooldowns().addCooldown(this, 15);
        player.getItemInHand(hand).hurtAndBreak(1,player,net.minecraft.world.entity.LivingEntity.getSlotForHand(hand));
    }
}
