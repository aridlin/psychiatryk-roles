package pl.aridlin.evidence;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

@Mod(EvidenceCamera.ID)
public final class EvidenceCamera {
    public static final String ID = "evidence_camera";
    static final ResourceKey<Level> PLAYBACK = ResourceKey.create(Registries.DIMENSION, id("playback"));
    static final ResourceKey<Enchantment> CHRONICLE = ResourceKey.create(Registries.ENCHANTMENT, id("chronicle"));
    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ID);
    static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, ID);
    public static final net.neoforged.neoforge.registries.DeferredItem<CameraItem> CAMERA =
        ITEMS.register("gopro", () -> new CameraItem(new Item.Properties().stacksTo(1)));
    static final net.neoforged.neoforge.registries.DeferredItem<Item> CLIP =
        ITEMS.register("clip", () -> new ClipItem(new Item.Properties().stacksTo(1)));
    static final java.util.function.Supplier<EntityType<ThrownCamera>> THROWN = ENTITIES.register("gopro",
        () -> EntityType.Builder.<ThrownCamera>of(ThrownCamera::new, MobCategory.MISC)
            .sized(0.3f, 0.25f).clientTrackingRange(8).updateInterval(1).build(ID + ":gopro"));

    public EvidenceCamera(IEventBus bus, ModContainer container, Dist dist) {
        ITEMS.register(bus);
        ENTITIES.register(bus);
        bus.addListener(CameraPackets::register);
        bus.addListener((BuildCreativeModeTabContentsEvent event) -> {
            if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) event.accept(CAMERA.get());
        });
        NeoForge.EVENT_BUS.addListener(CaptureSessions::tick);
        NeoForge.EVENT_BUS.addListener(CaptureSessions::pauseActor);
        NeoForge.EVENT_BUS.addListener(CaptureSessions::leave);
        NeoForge.EVENT_BUS.addListener(CaptureSessions::login);
        NeoForge.EVENT_BUS.addListener(CaptureSessions::clonePlayer);
        NeoForge.EVENT_BUS.addListener(CaptureSessions::stop);
        NeoForge.EVENT_BUS.addListener(EvidenceCamera::openFramedClip);
        NeoForge.EVENT_BUS.addListener(CaptureSessions::protectBlock);
        NeoForge.EVENT_BUS.addListener(CaptureSessions::protectPlace);
        NeoForge.EVENT_BUS.addListener(CaptureSessions::protectBreak);
        NeoForge.EVENT_BUS.addListener(CaptureSessions::protectEntity);
        NeoForge.EVENT_BUS.addListener(CaptureSessions::protectDamage);
        NeoForge.EVENT_BUS.addListener(CaptureSessions::protectPickup);
        NeoForge.EVENT_BUS.addListener(CaptureSessions::protectTravel);
        NeoForge.EVENT_BUS.addListener(CaptureSessions::protectPiston);
        NeoForge.EVENT_BUS.addListener(CaptureSessions::protectExplosion);
        NeoForge.EVENT_BUS.addListener(CaptureSessions::externalCommand);
        NeoForge.EVENT_BUS.addListener(CaptureSessions::checkActor);
        NeoForge.EVENT_BUS.addListener(CaptureSessions::checkMenu);
        NeoForge.EVENT_BUS.addListener(CaptureSessions::checkItemUse);
        if (dist == Dist.CLIENT) CameraClient.install(bus);
    }

    static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(ID, path);
    }

    private static void openFramedClip(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getTarget() instanceof ItemFrame frame) || !frame.getItem().is(CLIP.get())
            || event.getEntity().isShiftKeyDown()) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide));
        if (event.getEntity() instanceof ServerPlayer player) play(player, frame.getItem());
    }

    static ItemStack clip(UUID id) {
        ItemStack item = CLIP.toStack();
        CompoundTag tag = new CompoundTag();
        tag.putUUID("recording", id);
        item.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        return item;
    }

    private static void play(ServerPlayer player, ItemStack item) {
        CompoundTag tag = item.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        if (!tag.hasUUID("recording")) return;
        CaptureSessions.play(player, tag.getUUID("recording"));
    }

    public static final class CameraItem extends Item {
        public CameraItem(Properties properties) { super(properties); }

        @Override
        public int getEnchantmentValue() { return 16; }

        @Override
        public int getUseDuration(ItemStack stack, LivingEntity entity) { return 72000; }

        @Override
        public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            ItemStack stack = player.getItemInHand(hand);
            if (level.dimension().equals(PLAYBACK)) return InteractionResultHolder.fail(stack);
            player.startUsingItem(hand);
            return InteractionResultHolder.consume(stack);
        }

        @Override
        public void releaseUsing(ItemStack stack, Level level, LivingEntity entity, int remaining) {
            if (!(entity instanceof ServerPlayer player) || !(level instanceof ServerLevel serverLevel)) return;
            int wound = getUseDuration(stack, entity) - remaining;
            if (wound < 5) return;
            if (!CaptureSessions.canThrow(player)) {
                player.displayClientMessage(Component.literal("Finish your current camera capture first."), true);
                return;
            }
            ThrownCamera camera = new ThrownCamera(THROWN.get(), serverLevel);
            camera.setOwner(player);
            camera.setPos(player.getEyePosition().add(player.getLookAngle().scale(.35)));
            camera.setItem(stack.copyWithCount(1));
            camera.shootFromRotation(player, player.getXRot(), player.getYRot(), -6f, 0.95f + Math.min(wound, 15) * .072f, 0);
            if (serverLevel.addFreshEntity(camera)) {
                CaptureSessions.inFlight(player, camera.getUUID(), stack.copyWithCount(1));
                player.getCooldowns().addCooldown(this, 18);
                CameraPackets.effect(serverLevel, player.position(), 0, 0, player.getUUID());
                stack.shrink(1);
            }
        }
    }

    static final class ClipItem extends Item {
        ClipItem(Properties properties) { super(properties); }

        @Override
        public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            ItemStack item = player.getItemInHand(hand);
            if (player instanceof ServerPlayer serverPlayer) play(serverPlayer, item);
            return InteractionResultHolder.sidedSuccess(item, level.isClientSide);
        }
    }

    static final class ThrownCamera extends ThrowableItemProjectile {
        ThrownCamera(EntityType<? extends ThrownCamera> type, Level level) { super(type, level); }

        @Override
        protected Item getDefaultItem() { return CAMERA.get(); }

        @Override
        protected void onHit(HitResult hit) {
            super.onHit(hit);
            if (!(level() instanceof ServerLevel level) || isRemoved()) return;
            BlockPos center = hit instanceof BlockHitResult block ? block.getBlockPos().relative(block.getDirection())
                : BlockPos.containing(hit.getLocation());
            var offset = hit instanceof BlockHitResult block
                ? net.minecraft.world.phys.Vec3.atLowerCornerOf(block.getDirection().getNormal()).scale(.27)
                : net.minecraft.world.phys.Vec3.ZERO;
            CaptureSessions.land(this, level, center, hit.getLocation().add(offset));
            discard();
        }

        @Override
        protected boolean canHitEntity(Entity entity) { return false; }

        @Override
        public void tick() {
            super.tick();
            if (tickCount >= 80 && !isRemoved() && level() instanceof ServerLevel level) {
                CaptureSessions.land(this, level, blockPosition(), position());
                discard();
            }
        }
    }
}
