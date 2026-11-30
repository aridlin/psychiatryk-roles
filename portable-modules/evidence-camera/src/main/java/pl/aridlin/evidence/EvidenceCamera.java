package pl.aridlin.evidence;

import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.world.entity.EntityType.Builder;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.DeferredRegister.Items;

@Mod("evidence_camera")
public final class EvidenceCamera {
   public static final String ID = "evidence_camera";
   static final ResourceKey<Level> PLAYBACK = ResourceKey.create(Registries.DIMENSION, id("playback"));
   static final ResourceKey<Enchantment> CHRONICLE = ResourceKey.create(Registries.ENCHANTMENT, id("chronicle"));
   static final Items ITEMS = DeferredRegister.createItems("evidence_camera");
   static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, "evidence_camera");
   public static final DeferredItem<EvidenceCamera.CameraItem> CAMERA = ITEMS.register(
      "gopro", () -> new EvidenceCamera.CameraItem(new Properties().durability(1024))
   );
   static final DeferredItem<Item> CLIP = ITEMS.register("clip", () -> new EvidenceCamera.ClipItem(new Properties().stacksTo(1)));
   static final Supplier<EntityType<EvidenceCamera.ThrownCamera>> THROWN = ENTITIES.register(
      "gopro",
      () -> Builder.of(EvidenceCamera.ThrownCamera::new, MobCategory.MISC)
         .sized(0.3F, 0.25F)
         .clientTrackingRange(8)
         .updateInterval(1)
         .build("evidence_camera:gopro")
   );

   public EvidenceCamera(IEventBus var1, ModContainer var2, Dist var3) {
      ForkItem.register();
      ITEMS.register(var1);
      ENTITIES.register(var1);
      var1.addListener(CameraPackets::register);
      var1.addListener((net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent var0) -> {
         if (var0.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
            var0.accept(CAMERA.get());
            var0.accept(ForkItem.ITEM.get());
         }
      });
      NeoForge.EVENT_BUS.addListener(CaptureSessions::tick);
      NeoForge.EVENT_BUS.addListener(ForkFields::tick);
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
      if (var3 == Dist.CLIENT) {
         CameraClient.install(var1);
         ForkClient.install(var1);
      }
   }

   static ResourceLocation id(String var0) {
      return ResourceLocation.fromNamespaceAndPath("evidence_camera", var0);
   }

   private static void openFramedClip(EntityInteract var0) {
      if (var0.getTarget() instanceof ItemFrame var1 && var1.getItem().is((Item)CLIP.get()) && !var0.getEntity().isShiftKeyDown()) {
         var0.setCanceled(true);
         var0.setCancellationResult(InteractionResult.sidedSuccess(var0.getLevel().isClientSide));
         if (var0.getEntity() instanceof ServerPlayer var4) {
            play(var4, var1.getItem());
         }
      }
   }

   static ItemStack clip(UUID var0) {
      ItemStack var1 = CLIP.toStack();
      CompoundTag var2 = new CompoundTag();
      var2.putUUID("recording", var0);
      var1.set(DataComponents.CUSTOM_DATA, CustomData.of(var2));
      return var1;
   }

   private static void play(ServerPlayer var0, ItemStack var1) {
      CompoundTag var2 = ((CustomData)var1.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY)).copyTag();
      if (var2.hasUUID("recording")) {
         CaptureSessions.play(var0, var2.getUUID("recording"));
      }
   }

   public static final class CameraItem extends Item {
      public CameraItem(Properties var1) {
         super(var1);
      }

      public int getEnchantmentValue() {
         return 16;
      }

      public int getUseDuration(ItemStack var1, LivingEntity var2) {
         return 72000;
      }

      public InteractionResultHolder<ItemStack> use(Level var1, Player var2, InteractionHand var3) {
         ItemStack var4 = var2.getItemInHand(var3);
         if (var1.dimension().equals(EvidenceCamera.PLAYBACK)) {
            return InteractionResultHolder.fail(var4);
         } else {
            var2.startUsingItem(var3);
            return InteractionResultHolder.consume(var4);
         }
      }

      public void releaseUsing(ItemStack var1, Level var2, LivingEntity var3, int var4) {
         if (var3 instanceof ServerPlayer var5 && var2 instanceof ServerLevel var6) {
            int var7 = this.getUseDuration(var1, var3) - var4;
            if (var7 >= 5) {
               if (!CaptureSessions.canThrow(var5)) {
                  var5.displayClientMessage(Component.literal("Finish your current camera capture first."), true);
               } else {
                  EvidenceCamera.ThrownCamera var8 = new EvidenceCamera.ThrownCamera(EvidenceCamera.THROWN.get(), var6);
                  var8.setOwner(var5);
                  var8.setPos(var5.getEyePosition().add(var5.getLookAngle().scale(0.35)));
                  var8.setItem(var1.copyWithCount(1));
                  var8.shootFromRotation(var5, var5.getXRot(), var5.getYRot(), -6.0F, 0.95F + Math.min(var7, 15) * 0.072F, 0.0F);
                  if (var6.addFreshEntity(var8)) {
                     ItemStack escrow=var1.copyWithCount(1);
                     escrow.hurtAndBreak(1,var5,LivingEntity.getSlotForHand(var5.getUsedItemHand()));
                     CaptureSessions.inFlight(var5, var8.getUUID(), escrow);
                     var5.getCooldowns().addCooldown(this, 18);
                     CameraPackets.effect(var6, var5.position(), 0, 0, var5.getUUID());
                     var1.shrink(1);
                  }
               }
            }
         }
      }
   }

   static final class ClipItem extends Item {
      ClipItem(Properties var1) {
         super(var1);
      }

      public InteractionResultHolder<ItemStack> use(Level var1, Player var2, InteractionHand var3) {
         ItemStack var4 = var2.getItemInHand(var3);
         if (var2 instanceof ServerPlayer var5) {
            EvidenceCamera.play(var5, var4);
         }

         return InteractionResultHolder.sidedSuccess(var4, var1.isClientSide);
      }
   }

   static final class ThrownCamera extends ThrowableItemProjectile {
      ThrownCamera(EntityType<? extends EvidenceCamera.ThrownCamera> var1, Level var2) {
         super(var1, var2);
      }

      protected Item getDefaultItem() {
         return (Item)EvidenceCamera.CAMERA.get();
      }

      protected void onHit(HitResult var1) {
         super.onHit(var1);
         if (this.level() instanceof ServerLevel var2 && !this.isRemoved()) {
            BlockPos var6 = var1 instanceof BlockHitResult var4 ? var4.getBlockPos().relative(var4.getDirection()) : BlockPos.containing(var1.getLocation());
            Direction var7 = var1 instanceof BlockHitResult var5 ? var5.getDirection() : Direction.UP;
            CaptureSessions.land(this, var2, var6, var1.getLocation(), var7);
            this.discard();
         }
      }

      protected boolean canHitEntity(Entity var1) {
         return false;
      }

      public void tick() {
         super.tick();
         if (this.tickCount >= 80 && !this.isRemoved() && this.level() instanceof ServerLevel var1) {
            CaptureSessions.land(this, var1, this.blockPosition(), this.position(), Direction.UP);
            this.discard();
         }
      }
   }
}
