package pl.aridlin.gravityanchor;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.ChatFormatting;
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
import net.minecraft.world.entity.EntityType.Builder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.item.Item.TooltipContext;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.DeferredRegister.Items;

@Mod("gravity_anchor")
public final class GravityAnchor {
   static final String ID = "gravity_anchor";
   static final int RADIUS = 8;
   static final double TUNNEL_RADIUS = 3.5;
   private static final DeferredRegister<EntityType<?>> TYPES = DeferredRegister.create(Registries.ENTITY_TYPE, "gravity_anchor");
   private static final Items ITEMS = DeferredRegister.createItems("gravity_anchor");
   private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, "gravity_anchor");
   static final Supplier<EntityType<AnchorBolt>> BOLT = TYPES.register(
      "anchor",
      () -> Builder.of(AnchorBolt::new, MobCategory.MISC).sized(0.28F, 0.28F).clientTrackingRange(12).updateInterval(1).build("gravity_anchor:anchor")
   );
   static final Supplier<Item> LAUNCHER = ITEMS.register("launcher", GravityAnchor.Launcher::new);
   static final Supplier<Item> BOLT_MODEL = ITEMS.registerSimpleItem("bolt_model");
   static final Supplier<SoundEvent> THUNK = SOUNDS.register("latch", () -> SoundEvent.createVariableRangeEvent(id("latch")));

   public GravityAnchor(IEventBus var1) {
      TYPES.register(var1);
      ITEMS.register(var1);
      SOUNDS.register(var1);
      var1.addListener((net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent var0) -> {
         if (var0.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
            var0.accept((ItemLike)LAUNCHER.get());
         }
      });
      NeoForge.EVENT_BUS.addListener(AnchorGravity::update);
      NeoForge.EVENT_BUS.addListener(AnchorGravity::applyTunnelPull);
      if (FMLEnvironment.dist == Dist.CLIENT) {
         AnchorClient.install(var1);
      }
   }

   static ResourceLocation id(String var0) {
      return ResourceLocation.fromNamespaceAndPath("gravity_anchor", var0);
   }

   private static final class Launcher extends Item {
      Launcher() {
         super(new Properties().durability(1024));
      }

      @Override public int getEnchantmentValue() { return 12; }

      private static boolean inSeriesMode(ItemStack var0) {
         return ((CustomData)var0.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY)).copyTag().getBoolean("Series");
      }

      public void appendHoverText(ItemStack var1, TooltipContext var2, List<Component> var3, TooltipFlag var4) {
         var3.add(Component.translatable(inSeriesMode(var1) ? "gravity_anchor.tooltip.tunnel" : "gravity_anchor.tooltip.dome"));
         var3.add(Component.translatable("gravity_anchor.tooltip.controls").withStyle(ChatFormatting.GRAY));
      }

      public InteractionResultHolder<ItemStack> use(Level var1, Player var2, InteractionHand var3) {
         ItemStack var4 = var2.getItemInHand(var3);
         if (var1 instanceof ServerLevel var5) {
            boolean var6 = inSeriesMode(var4);
            List<AnchorBolt> var7 = AnchorFields.bolts(var1).stream().filter(var1x -> var1x.ownedBy(var2)).toList();
            if (var2.isShiftKeyDown()) {
               CustomData.update(DataComponents.CUSTOM_DATA, var4, var1x -> var1x.putBoolean("Series", !var6));
               var7.forEach(Entity::discard);
               var2.displayClientMessage(Component.translatable(var6 ? "gravity_anchor.mode.dome" : "gravity_anchor.mode.tunnel"), true);
               return InteractionResultHolder.consume(var4);
            } else if (var7.stream().anyMatch(var0 -> !var0.latched())) {
               return InteractionResultHolder.fail(var4);
            } else {
               AnchorBolt var8 = var6 ? var7.stream().filter(var0 -> var0.index() >= 0).max(Comparator.comparingInt(AnchorBolt::index)).orElse(null) : null;
               int var9 = var6 ? (var8 != null && var8.index() < 2 ? var8.index() + 1 : 0) : -1;
               UUID var10 = var9 > 0 ? var8.group() : UUID.randomUUID();
               AnchorBolt var11 = (AnchorBolt)GravityAnchor.BOLT.get().create(var1);
               if (var11 == null) {
                  return InteractionResultHolder.fail(var4);
               } else {
                  var11.launch(var2, var9, var10);
                  if (!var5.addFreshEntity(var11)) {
                     return InteractionResultHolder.fail(var4);
                  } else {
                     var5.playSound(null, var2.blockPosition(), SoundEvents.PISTON_EXTEND, SoundSource.PLAYERS, 0.65F, 0.74F);
                     var2.getCooldowns().addCooldown(this, 8);
                     var4.hurtAndBreak(1,var2,net.minecraft.world.entity.LivingEntity.getSlotForHand(var3));
                     return InteractionResultHolder.consume(var4);
                  }
               }
            }
         } else {
            return InteractionResultHolder.success(var4);
         }
      }
   }
}
