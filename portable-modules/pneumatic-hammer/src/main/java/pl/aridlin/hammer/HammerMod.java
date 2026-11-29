package pl.aridlin.hammer;

import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

@Mod(HammerMod.ID)
public final class HammerMod {
    public static final String ID = "pneumatic_hammer";
    private static final String PRESSURE = "Pressure";
    static final int FULL = 200;
    static final int USE_TICKS = 72000;
    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(net.minecraft.core.registries.Registries.SOUND_EVENT, ID);
    static final java.util.function.Supplier<SoundEvent> STRIKE =
        SOUNDS.register("strike", () -> SoundEvent.createVariableRangeEvent(id("strike")));
    static final java.util.function.Supplier<SoundEvent> STRIKE_REVERB =
        SOUNDS.register("strike_reverb", () -> SoundEvent.createVariableRangeEvent(id("strike_reverb")));
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ID);
    public static final net.neoforged.neoforge.registries.DeferredItem<Item> HAMMER =
        ITEMS.register("hammer", () -> new HammerItem(new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON)));

    public HammerMod(IEventBus bus, Dist dist) {
        ITEMS.register(bus);
        SOUNDS.register(bus);
        bus.addListener(HammerNet::register);
        bus.addListener((BuildCreativeModeTabContentsEvent event) -> {
            if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) event.accept(HAMMER);
        });
        NeoForge.EVENT_BUS.addListener(HammerCombat::tick);
        NeoForge.EVENT_BUS.addListener(HammerCombat::holdTarget);
        NeoForge.EVENT_BUS.addListener(HammerCombat::stop);
        NeoForge.EVENT_BUS.addListener(HammerCombat::melee);
        if (dist == Dist.CLIENT) HammerClient.install(bus);
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(ID, path);
    }

    static int pressure(ItemStack stack) {
        return net.minecraft.util.Mth.clamp(stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY)
            .copyTag().getInt(PRESSURE), 0, FULL);
    }

    static void pressure(ItemStack stack, int value) {
        CompoundTag data = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        if (value == 0) data.remove(PRESSURE);
        else data.putInt(PRESSURE, value);
        if (data.isEmpty()) stack.remove(DataComponents.CUSTOM_DATA);
        else stack.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
    }

    static void sound(Level level, net.minecraft.world.phys.Vec3 at, SoundEvent sound, float volume, float pitch) {
        level.playSound(null, at.x, at.y, at.z, sound, SoundSource.PLAYERS, volume, pitch);
    }

    private static final class HammerItem extends Item {
        HammerItem(Properties properties) { super(properties); }

        @Override
        public void appendHoverText(ItemStack stack, TooltipContext context,
                                    java.util.List<net.minecraft.network.chat.Component> tooltip,
                                    net.minecraft.world.item.TooltipFlag flag) {
            tooltip.add(net.minecraft.network.chat.Component.translatable("pneumatic_hammer.charge_hint").withStyle(net.minecraft.ChatFormatting.GRAY));
            tooltip.add(net.minecraft.network.chat.Component.translatable("pneumatic_hammer.attack_hint").withStyle(net.minecraft.ChatFormatting.GRAY));
        }

        @Override
        public int getUseDuration(ItemStack stack, LivingEntity entity) { return USE_TICKS; }

        @Override
        public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            ItemStack stack = player.getItemInHand(hand);
            if (hand != InteractionHand.MAIN_HAND || pressure(stack) >= FULL
                || player.getCooldowns().isOnCooldown(this)) return InteractionResultHolder.pass(stack);
            if (!level.isClientSide && player instanceof ServerPlayer server && HammerCombat.swinging(server)) {
                return InteractionResultHolder.fail(stack);
            }
            player.startUsingItem(hand);
            return InteractionResultHolder.consume(stack);
        }

        @Override
        public void onUseTick(Level level, LivingEntity entity, ItemStack stack, int remaining) {
            if (!(entity instanceof ServerPlayer player)) return;
            int elapsed = USE_TICKS - remaining;
            int progress = pressure(stack) + elapsed;
            if (progress >= FULL) {
                pressure(stack, FULL);
                player.stopUsingItem();
                sound(level, player.position(), SoundEvents.IRON_TRAPDOOR_CLOSE, 1.25f, .74f);
                sound(level, player.position(), SoundEvents.FIRE_EXTINGUISH, .75f, .84f);
                HammerNet.around(player, HammerNet.READY, player.position(), -1);
            } else if (elapsed % 5 == 0) {
                sound(level, player.position(), SoundEvents.CHAIN_PLACE, .58f,
                    .68f + .6f * progress / FULL + (elapsed % 10 == 0 ? .13f : 0));
                if (elapsed % 10 == 0) sound(level, player.position(), SoundEvents.PISTON_CONTRACT, .26f, 1.45f);
            }
        }

        @Override
        public void releaseUsing(ItemStack stack, Level level, LivingEntity actor, int remaining) {
            if (!level.isClientSide) pressure(stack, Math.min(FULL, pressure(stack) + Math.max(0, USE_TICKS - remaining)));
        }
    }
}
