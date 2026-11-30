package pl.aridlin.train;

import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.EntityType.Builder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.item.Item.TooltipContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.DeferredRegister.Blocks;
import net.neoforged.neoforge.registries.DeferredRegister.Items;

@Mod("psychiatryk_train")
public final class TrainMod {
   public static final String ID = "psychiatryk_train";
   private static final Blocks BLOCKS = DeferredRegister.createBlocks("psychiatryk_train");
   private static final Items ITEMS = DeferredRegister.createItems("psychiatryk_train");
   private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, "psychiatryk_train");
   private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, "psychiatryk_train");
   static final Supplier<Block> FLAG = BLOCKS.register("signal_flag", TrainMod.FlagBlock::new);
   static final Supplier<Item> FLAG_ITEM = ITEMS.register("signal_flag", () -> new BlockItem(FLAG.get(), new Properties()));
   static final Supplier<Item> WHISTLE = ITEMS.register("train_whistle", () -> new TrainMod.Whistle(new Properties().durability(1024)));
   static final Supplier<Item> HORN = ITEMS.register("a_train_horn", () -> new TrainMod.Horn(new Properties().durability(768).rarity(Rarity.RARE), false));
   static final Supplier<Item> CREATIVE_HORN = ITEMS.register("a_train_horn_creative",
      () -> new Horn(new Properties().stacksTo(1).rarity(Rarity.EPIC), true));

   static boolean isHorn(ItemStack horn) {
      return horn.is(HORN.get()) || horn.is(CREATIVE_HORN.get());
   }
   static final Supplier<EntityType<TrainCar>> CAR = ENTITIES.register(
      "train_car",
      () -> Builder.of(TrainCar::new, MobCategory.MISC)
         .sized(2.3F, 2.35F)
         .clientTrackingRange(11)
         .updateInterval(1)
         .fireImmune()
         .build("psychiatryk_train:train_car")
   );
   static final Supplier<SoundEvent> WHISTLE_SOUND = sound("whistle");
   static final Supplier<SoundEvent> WHISTLE_REPLY = sound("whistle_reply");
   static final Supplier<SoundEvent> ENGINE_SOUND = sound("engine");
   static final Supplier<SoundEvent> BULLET_SOUND = sound("bullet_loop");
   static final Supplier<SoundEvent> LIVE_HORN = sound("live_horn");
   static final Supplier<SoundEvent> ZOOM_SOUND = sound("zoom");
   static final Supplier<SoundEvent> IMPACT_SOUND = sound("bullet_impact");

   public TrainMod(IEventBus var1, Dist var2) {
      ITEMS.register(var1);
      BLOCKS.register(var1);
      SOUNDS.register(var1);
      ENTITIES.register(var1);
      var1.addListener(TrainNet::register);
      var1.addListener((net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent var0) -> {
         if (var0.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
            var0.accept((ItemLike)WHISTLE.get());
            var0.accept((ItemLike)FLAG_ITEM.get());
            var0.accept((ItemLike)HORN.get());
            var0.accept((ItemLike)CREATIVE_HORN.get());
         }
      });
      NeoForge.EVENT_BUS.addListener(TrainService::tick);
      NeoForge.EVENT_BUS.addListener(TrainService::stop);
      NeoForge.EVENT_BUS.addListener(HornStrike::hold);
      NeoForge.EVENT_BUS.addListener(HornStrike::drops);
      if (var2 == Dist.CLIENT) {
         TrainClient.install(var1);
      }
   }

   static ResourceLocation id(String var0) {
      return ResourceLocation.fromNamespaceAndPath("psychiatryk_train", var0);
   }

   private static Supplier<SoundEvent> sound(String var0) {
      return SOUNDS.register(var0, () -> SoundEvent.createVariableRangeEvent(id(var0)));
   }

   private static final class FlagBlock extends Block {
      private static final VoxelShape SHAPE = Shapes.or(box(7.0, 0.0, 7.0, 9.0, 16.0, 9.0), box(8.0, 9.0, 7.0, 15.0, 15.0, 9.0));

      FlagBlock() {
         super(net.minecraft.world.level.block.state.BlockBehaviour.Properties.of().noCollission().noOcclusion().strength(0.3F));
      }

      protected VoxelShape getShape(BlockState var1, BlockGetter var2, BlockPos var3, CollisionContext var4) {
         return SHAPE;
      }
   }

   private static final class Horn extends Item {
      private final boolean creativeOnly;

      Horn(Properties properties, boolean creativeOnly) {
         super(properties);
         this.creativeOnly = creativeOnly;
      }

      @Override public int getEnchantmentValue() { return 12; }

      public InteractionResultHolder<ItemStack> use(Level var1, Player var2, InteractionHand var3) {
         if (var3 != InteractionHand.MAIN_HAND) {
            return InteractionResultHolder.pass(var2.getItemInHand(var3));
         } else {
            if (creativeOnly && !var2.isCreative()) {
               if (var2 instanceof ServerPlayer player) TrainService.message(player, "horn_creative_only");
               return InteractionResultHolder.fail(var2.getItemInHand(var3));
            }
            if (var2 instanceof ServerPlayer var4) {
               if (var4.isShiftKeyDown()) {
                  HornStrike.toggleSound(var4);
               } else {
                  HornStrike.aim(var4);
               }
            }

            return InteractionResultHolder.sidedSuccess(var2.getItemInHand(var3), var1.isClientSide);
         }
      }

      public void appendHoverText(ItemStack var1, TooltipContext var2, List<Component> var3, TooltipFlag var4) {
         var3.add(Component.translatable("psychiatryk_train.horn_hint"));
         var3.add(Component.translatable(creativeOnly ? "psychiatryk_train.horn_creative_only" : "psychiatryk_train.horn_survival_hint"));
         var3.add(Component.translatable("psychiatryk_train.horn_sound_hint"));
         var3.add(Component.translatable(HornStrike.recorded(var1) ? "psychiatryk_train.sound_recording" : "psychiatryk_train.sound_simulated"));
      }
   }

   private static final class Whistle extends Item {
      Whistle(Properties var1) {
         super(var1);
      }

      @Override public int getEnchantmentValue() { return 12; }

      public InteractionResult useOn(UseOnContext var1) {
         if (!var1.getLevel().getBlockState(var1.getClickedPos()).is(TrainMod.FLAG.get())) {
            return InteractionResult.PASS;
         } else {
            if (var1.getPlayer() instanceof ServerPlayer var2) {
               TrainService.flag(var2, var1.getItemInHand(), var1.getClickedPos());
            }

            return InteractionResult.sidedSuccess(var1.getLevel().isClientSide);
         }
      }

      public InteractionResultHolder<ItemStack> use(Level var1, Player var2, InteractionHand var3) {
         if (var2 instanceof ServerPlayer var4) {
            TrainService.whistle(var4, var4.getItemInHand(var3));
         }

         return InteractionResultHolder.sidedSuccess(var2.getItemInHand(var3), var1.isClientSide);
      }

      public void appendHoverText(ItemStack var1, TooltipContext var2, List<Component> var3, TooltipFlag var4) {
         var3.add(Component.translatable("psychiatryk_train.whistle_hint"));
      }
   }
}
