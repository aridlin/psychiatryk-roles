package pl.aridlin.gravityanchor;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

@Mod(GravityAnchor.ID)
public final class GravityAnchor {
    static final String ID = "gravity_anchor";
    static final int RADIUS = 8;
    static final double TUNNEL_RADIUS = 3.5;
    private static final DeferredRegister<EntityType<?>> TYPES = DeferredRegister.create(Registries.ENTITY_TYPE, ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ID);
    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, ID);
    static final Supplier<EntityType<AnchorBolt>> BOLT = TYPES.register("anchor",
        () -> EntityType.Builder.<AnchorBolt>of(AnchorBolt::new, MobCategory.MISC).sized(.28F, .28F)
            .clientTrackingRange(12).updateInterval(1).build(ID + ":anchor"));
    static final Supplier<Item> LAUNCHER = ITEMS.register("launcher", Launcher::new);
    static final Supplier<Item> BOLT_MODEL = ITEMS.registerSimpleItem("bolt_model");
    static final Supplier<SoundEvent> THUNK = SOUNDS.register("latch", () -> SoundEvent.createVariableRangeEvent(id("latch")));

    public GravityAnchor(IEventBus bus) {
        TYPES.register(bus);
        ITEMS.register(bus);
        SOUNDS.register(bus);
        bus.addListener((BuildCreativeModeTabContentsEvent event) -> {
            if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) event.accept(LAUNCHER.get());
        });
        NeoForge.EVENT_BUS.addListener(AnchorGravity::update);
        NeoForge.EVENT_BUS.addListener(AnchorGravity::applyTunnelPull);
        if (FMLEnvironment.dist == Dist.CLIENT) AnchorClient.install(bus);
    }

    static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(ID, path); }

    private static final class Launcher extends Item {
        Launcher() { super(new Properties().stacksTo(1)); }

        private static boolean inSeriesMode(ItemStack stack) {
            return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getBoolean("Series");
        }

        @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
            lines.add(Component.translatable(inSeriesMode(stack) ? "gravity_anchor.tooltip.tunnel" : "gravity_anchor.tooltip.dome"));
            lines.add(Component.translatable("gravity_anchor.tooltip.controls").withStyle(net.minecraft.ChatFormatting.GRAY));
        }

        @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            ItemStack stack = player.getItemInHand(hand);
            if (!(level instanceof ServerLevel server)) return InteractionResultHolder.success(stack);
            boolean series = inSeriesMode(stack);
            var owned = AnchorFields.bolts(level).stream().filter(bolt -> bolt.ownedBy(player)).toList();
            if (player.isShiftKeyDown()) {
                CustomData.update(DataComponents.CUSTOM_DATA, stack, nbt -> nbt.putBoolean("Series", !series));
                owned.forEach(Entity::discard);
                player.displayClientMessage(Component.translatable(series ? "gravity_anchor.mode.dome" : "gravity_anchor.mode.tunnel"), true);
                return InteractionResultHolder.consume(stack);
            }
            if (owned.stream().anyMatch(bolt -> !bolt.latched())) return InteractionResultHolder.fail(stack);
            var last = series ? owned.stream().filter(bolt -> bolt.index() >= 0)
                .max(Comparator.comparingInt(AnchorBolt::index)).orElse(null) : null;
            int index = series ? last == null || last.index() >= 2 ? 0 : last.index() + 1 : -1;
            UUID group = index > 0 ? last.group() : UUID.randomUUID();
            AnchorBolt bolt = BOLT.get().create(level);
            if (bolt == null) return InteractionResultHolder.fail(stack);
            bolt.launch(player, index, group);
            if (!server.addFreshEntity(bolt)) return InteractionResultHolder.fail(stack);
            server.playSound(null, player.blockPosition(), SoundEvents.PISTON_EXTEND, SoundSource.PLAYERS, .65F, .74F);
            player.getCooldowns().addCooldown(this, 8);
            return InteractionResultHolder.consume(stack);
        }
    }
}
