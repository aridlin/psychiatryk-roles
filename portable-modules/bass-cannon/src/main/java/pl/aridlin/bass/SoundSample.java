package pl.aridlin.bass;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;

final class SoundSample extends Item {
    record Captured(ResourceLocation id, float pitch) {}

    SoundSample() {
        super(new Properties().stacksTo(16));
    }

    static ItemStack create(RecentSounds.Heard heard) {
        ItemStack stack = new ItemStack(BassMod.SAMPLE.get());
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
            tag.putString("Sound", heard.sound().toString());
            tag.putFloat("Pitch", heard.pitch());
        });
        return stack;
    }

    static Captured read(ItemStack stack) {
        if (!stack.is(BassMod.SAMPLE.get())) return null;
        var tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        var id = ResourceLocation.tryParse(tag.getString("Sound"));
        if (id == null || !BuiltInRegistries.SOUND_EVENT.containsKey(id)) return null;
        float pitch = tag.getFloat("Pitch");
        return new Captured(id, Float.isFinite(pitch) ? Mth.clamp(pitch, .5f, 1.65f) : 1);
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return read(stack) != null;
    }

    @Override
    public Component getName(ItemStack stack) {
        Captured sample = read(stack);
        return sample == null ? super.getName(stack)
            : Component.translatable("psychiatryk_bass.named_sample", sample.id().getPath().replace('.', ' ').replace('_', ' '));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        var stack = player.getItemInHand(hand);
        var vehicle = player.getVehicle();
        var sample = read(stack);
        if (sample == null || !BoomboxUpgrade.mounted(vehicle)
            || vehicle.getControllingPassenger() != player || player.getCooldowns().isOnCooldown(this)) {
            return InteractionResultHolder.pass(stack);
        }
        if (player instanceof ServerPlayer server) {
            var refund = player.isCreative() ? ItemStack.EMPTY : stack.copyWithCount(1);
            if (!BassBlast.armMounted(server, vehicle, sample, refund)) return InteractionResultHolder.fail(stack);
            player.getCooldowns().addCooldown(this, 24);
            stack.consume(1, player);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }
}
