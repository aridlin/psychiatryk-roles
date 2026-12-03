package pl.aridlin.hammer;

import java.util.List;
import java.util.function.Supplier;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.item.Item.TooltipContext;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister.Items;

@Mod("pneumatic_hammer")
public final class HammerMod {
   public static final String ID = "pneumatic_hammer";
   private static final String PRESSURE = "Pressure";
   static final int FULL = 200;
   static final int USE_TICKS = 72000;
   private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, "pneumatic_hammer");
   static final Supplier<SoundEvent> HORN_BWONK = SOUNDS.register("horn_bwonk",
      () -> SoundEvent.createVariableRangeEvent(id("horn_bwonk")));
   static final Supplier<SoundEvent> SOVIET_ANTHEM = SOUNDS.register("soviet_anthem",
      () -> SoundEvent.createVariableRangeEvent(id("soviet_anthem")));
   static final Supplier<SoundEvent> CHAIR_SWISH = SOUNDS.register("chair_swish", () -> SoundEvent.createVariableRangeEvent(id("chair_swish")));
   static final Supplier<SoundEvent> STRIKE = SOUNDS.register("strike", () -> SoundEvent.createVariableRangeEvent(id("strike")));
   static final Supplier<SoundEvent> STRIKE_REVERB = SOUNDS.register("strike_reverb", () -> SoundEvent.createVariableRangeEvent(id("strike_reverb")));
   private static final Supplier<SoundEvent> MOTOR = SOUNDS.register("motor", () -> SoundEvent.createVariableRangeEvent(id("motor")));
   static final Supplier<SoundEvent> RIVET_AIR = SOUNDS.register("rivet_air", () -> SoundEvent.createVariableRangeEvent(id("rivet_air")));
   static final Supplier<SoundEvent> RIVET_TAP = SOUNDS.register("rivet_tap", () -> SoundEvent.createVariableRangeEvent(id("rivet_tap")));
   static final Supplier<SoundEvent> RIVET_LOAD = SOUNDS.register("rivet_load", () -> SoundEvent.createVariableRangeEvent(id("rivet_load")));
   static final Supplier<SoundEvent> RIVET_SEAT = SOUNDS.register("rivet_seat", () -> SoundEvent.createVariableRangeEvent(id("rivet_seat")));
   static final Supplier<SoundEvent> RIBBIT = SOUNDS.register("ribbit", () -> SoundEvent.createVariableRangeEvent(id("ribbit")));
   private static final DeferredRegister<MobEffect> EFFECTS = DeferredRegister.create(Registries.MOB_EFFECT, ID);
   static final DeferredHolder<MobEffect, ExposureNeedle.Exposed> EXPOSED =
      EFFECTS.register("exposed", ExposureNeedle.Exposed::new);
   static final Items ITEMS = DeferredRegister.createItems("pneumatic_hammer");
   static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, ID);
   static final DeferredItem<ThinkPad> THINKPAD = ITEMS.register("thinkpad", () -> new ThinkPad(new Properties().stacksTo(1)));
   static final Supplier<EntityType<ThinkPad.Placed>> PLACED_THINKPAD = ENTITIES.register("thinkpad",
      () -> EntityType.Builder.<ThinkPad.Placed>of(ThinkPad.Placed::new, MobCategory.MISC)
         .sized(.88F, .72F).clientTrackingRange(6).updateInterval(10).build("pneumatic_hammer:thinkpad"));
   static final Supplier<SoundEvent> THINKPAD_SPEAKERS = SOUNDS.register("thinkpad_speakers",
      () -> SoundEvent.createVariableRangeEvent(id("thinkpad_speakers")));
   static final Supplier<EntityType<ThrowingCards.Card>> FLYING_CARD = ENTITIES.register("flying_card",
      () -> EntityType.Builder.<ThrowingCards.Card>of(ThrowingCards.Card::new, MobCategory.MISC)
         .sized(.16F, .12F).noSave().clientTrackingRange(8).updateInterval(1)
         .build("pneumatic_hammer:flying_card"));
   static final DeferredItem<ThrowingCards> CARDS = ITEMS.register("throwing_cards",
      () -> new ThrowingCards(new Properties().durability(512)));
   static final Supplier<EntityType<HandWinch.Hook>> WINCH_HOOK = ENTITIES.register("winch_hook",
      () -> EntityType.Builder.<HandWinch.Hook>of(HandWinch.Hook::new, MobCategory.MISC)
         .sized(.22F, .22F).noSave().clientTrackingRange(8).updateInterval(1)
         .build("pneumatic_hammer:winch_hook"));
   static final DeferredItem<HandWinch> HAND_WINCH = ITEMS.register("hand_winch",
      () -> new HandWinch(new Properties().durability(768).rarity(Rarity.UNCOMMON)));
   static final DeferredItem<HandWinch.Spike> WINCH_SPIKE = ITEMS.register("winch_spike",
      () -> new HandWinch.Spike(new Properties().durability(512).rarity(Rarity.UNCOMMON)));
   static final Supplier<EntityType<PocketBarricade.Barrier>> BARRICADE = ENTITIES.register("pocket_barricade",
      () -> EntityType.Builder.<PocketBarricade.Barrier>of(PocketBarricade.Barrier::new, MobCategory.MISC)
         .sized(.32F, .13F).clientTrackingRange(8).updateInterval(3)
         .build("pneumatic_hammer:pocket_barricade"));
   static final Supplier<EntityType<BarricadeDebris>> BARRICADE_DEBRIS = ENTITIES.register("barricade_panel",
      () -> EntityType.Builder.<BarricadeDebris>of(BarricadeDebris::new, MobCategory.MISC)
         .sized(.80F, .26F).noSave().clientTrackingRange(8).updateInterval(1)
         .build("pneumatic_hammer:barricade_panel"));
   static final DeferredItem<PocketBarricade> POCKET_BARRICADE = ITEMS.register("pocket_barricade",
      () -> new PocketBarricade(new Properties().stacksTo(1)));
   static final Supplier<EntityType<HornOBoom.Mounted>> MOUNTED_HORN = ENTITIES.register("mounted_horn",
      () -> EntityType.Builder.<HornOBoom.Mounted>of(HornOBoom.Mounted::new, MobCategory.MISC)
         .sized(.60F, .64F).clientTrackingRange(8).updateInterval(1)
         .build("pneumatic_hammer:mounted_horn"));
   static final DeferredItem<HornOBoom> HORN_O_BOOM = ITEMS.register("horn_o_boom",
      () -> new HornOBoom(new Properties().stacksTo(1).rarity(Rarity.UNCOMMON)));
   static final Supplier<EntityType<TntVial.Projectile>> THROWN_VIAL = ENTITIES.register("thrown_vial",
      () -> EntityType.Builder.<TntVial.Projectile>of(TntVial.Projectile::new, MobCategory.MISC)
         .sized(.16F, .16F).noSave().clientTrackingRange(8).updateInterval(1)
         .build("pneumatic_hammer:thrown_vial"));
   static final DeferredItem<ExposureNeedle> EXPOSURE_NEEDLE = ITEMS.register("exposure_needle",
      () -> new ExposureNeedle(new Properties().stacksTo(16)));
   static final DeferredItem<SurveyTripod> SURVEY_TRIPOD = ITEMS.register("survey_tripod",
      () -> new SurveyTripod(new Properties().stacksTo(1)));
   static final DeferredItem<SpiderDrill> SPIDER_DRILL = ITEMS.register("spider_drill",
      () -> new SpiderDrill(new Properties().stacksTo(1)));
   static final Supplier<EntityType<SurveyTripod.Station>> SURVEY_STATION = ENTITIES.register("survey_tripod",
      () -> EntityType.Builder.<SurveyTripod.Station>of(SurveyTripod.Station::new, MobCategory.MISC)
         .sized(.65F, .75F).clientTrackingRange(8).updateInterval(2).build("pneumatic_hammer:survey_tripod"));
   static final Supplier<EntityType<SpiderDrill.Bot>> DRILL_BOT = ENTITIES.register("spider_drill",
      () -> EntityType.Builder.<SpiderDrill.Bot>of(SpiderDrill.Bot::new, MobCategory.MISC)
         .sized(.38F, .41F).clientTrackingRange(8).updateInterval(1).build("pneumatic_hammer:spider_drill"));
   static final DeferredItem<SurfaceZipper> ZIPPER = ITEMS.register("industrial_zipper",
      () -> new SurfaceZipper(new Properties().stacksTo(16)));
   private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ID);
   static final net.neoforged.neoforge.registries.DeferredBlock<ZipperPanel> ZIPPER_PANEL =
      BLOCKS.register("zipper_panel", ZipperPanel::new);
   static final DeferredRegister<net.minecraft.world.level.block.entity.BlockEntityType<?>> BLOCK_ENTITIES =
      DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ID);
   static final Supplier<net.minecraft.world.level.block.entity.BlockEntityType<ZipperPanel.Panel>> ZIPPER_TILE =
      BLOCK_ENTITIES.register("zipper_panel", () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder
         .of(ZipperPanel.Panel::new, ZIPPER_PANEL.get()).build(null));
   static final Supplier<EntityType<WallVinyl.Panel>> WALL_VINYL = ENTITIES.register("wall_vinyl",
      () -> EntityType.Builder.<WallVinyl.Panel>of(WallVinyl.Panel::new,MobCategory.MISC)
         .sized(.24F,.24F).clientTrackingRange(10).updateInterval(2).build("pneumatic_hammer:wall_vinyl"));
   static final Supplier<EntityType<SurfaceZipper.Thrown>> THROWN_ZIPPER = ENTITIES.register("thrown_zipper",
      () -> EntityType.Builder.<SurfaceZipper.Thrown>of(SurfaceZipper.Thrown::new, MobCategory.MISC)
         .sized(.24F, .24F).clientTrackingRange(8).updateInterval(1).build("pneumatic_hammer:thrown_zipper"));
   static final DeferredItem<TntVial> TNT_VIAL = ITEMS.register("tnt_vial", () -> new TntVial(new Properties().stacksTo(16)));
   static final Supplier<EntityType<FoldingChair.Seat>> CHAIR_SEAT = ENTITIES.register("steel_chair",
      () -> EntityType.Builder.<FoldingChair.Seat>of(FoldingChair.Seat::new, MobCategory.MISC)
         .sized(.80F, 1.12F).clientTrackingRange(6).updateInterval(3)
         .build("pneumatic_hammer:steel_chair"));
   static final DeferredItem<RhythmPipe> RHYTHM_PIPE = ITEMS.register("rhythm_pipe",
      () -> new RhythmPipe(new Properties().durability(768).rarity(Rarity.UNCOMMON)));
   static final DeferredItem<FoldingChair> FOLDING_CHAIR = ITEMS.register("steel_folding_chair",
      () -> new FoldingChair(new Properties().durability(425)));
   static final DeferredItem<FoldingChair> FONDLING_CHAIR = ITEMS.register("steel_fondling_chair",
      () -> new FoldingChair(new Properties().durability(425).rarity(Rarity.UNCOMMON)));
   public static final DeferredItem<Item> HAMMER = ITEMS.register(
      "hammer", () -> new HammerMod.HammerItem(new Properties().durability(1024).rarity(Rarity.UNCOMMON))
   );
   public static final DeferredItem<Item> ELECTRIC_HAMMER = ITEMS.register(
      "electric_hammer", () -> new HammerMod.HammerItem(new Properties().stacksTo(1).rarity(Rarity.RARE))
   );
   public static final DeferredItem<Item> RIVETER = ITEMS.register(
      "riveter", () -> new Riveter(new Properties().durability(4096).rarity(Rarity.UNCOMMON))
   );

   static final DeferredItem<HarvestSickle> SICKLE = ITEMS.register("sickle",
      () -> new HarvestSickle(new Properties().attributes(net.minecraft.world.item.SwordItem.createAttributes(
         net.minecraft.world.item.Tiers.IRON,2,-2.5F))));
   public static final DeferredItem<Item> HANDBRAKE = ITEMS.register(
      "handbrake", () -> new Handbrake(new Properties().stacksTo(1).rarity(Rarity.UNCOMMON))
   );
   static final DeferredRegister<net.minecraft.world.item.crafting.RecipeSerializer<?>> RECIPES =
      DeferredRegister.create(Registries.RECIPE_SERIALIZER, ID);
   static final Supplier<net.minecraft.world.item.crafting.RecipeSerializer<ChairRecipe>> CHAIR_RECIPE =
      RECIPES.register("folding_chair", ChairRecipe.Serializer::new);
   static final Supplier<net.minecraft.world.item.crafting.RecipeSerializer<HandbrakeUpgrade>> BRAKE_UPGRADE =
      RECIPES.register("handbrake_upgrade", HandbrakeUpgrade.Serializer::new);
   static final Supplier<net.minecraft.world.item.crafting.RecipeSerializer<ZipperHarness>> ZIPPER_HARNESS =
      RECIPES.register("zipper_harness", ZipperHarness.Serializer::new);
   static final Supplier<SoundEvent> BRAKE_PULL = SOUNDS.register("brake_pull", () -> SoundEvent.createVariableRangeEvent(id("brake_pull")));
   static final Supplier<SoundEvent> BRAKE_RELEASE = SOUNDS.register("brake_release", () -> SoundEvent.createVariableRangeEvent(id("brake_release")));

   public static boolean isHammer(ItemStack var0) {
      return var0.is((Item)HAMMER.get()) || var0.is((Item)ELECTRIC_HAMMER.get());
   }

   public static boolean electric(ItemStack var0) {
      return var0.is((Item)ELECTRIC_HAMMER.get());
   }

   static int pressureGain(ItemStack stack, int ticks) {
      int baseRate = electric(stack) ? 10 : 1;
      for (var entry : EnchantmentHelper.getEnchantmentsForCrafting(stack).entrySet()) {
         if (entry.getKey().is(Enchantments.QUICK_CHARGE)) {
            return ticks * baseRate * (2 + Math.min(3, entry.getIntValue())) / 2;
         }
      }
      return ticks * baseRate;
   }

   public HammerMod(IEventBus var1, Dist var2) {
      StickerItems.install(var1);
      ITEMS.register(var1);
      BLOCKS.register(var1);
      BLOCK_ENTITIES.register(var1);
      EFFECTS.register(var1);
      ENTITIES.register(var1);
      SOUNDS.register(var1);
      RECIPES.register(var1);
      var1.addListener(HammerNet::register);
      var1.addListener((net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent var0) -> {
         if (var0.getTabKey().equals(ResourceKey.create(Registries.CREATIVE_MODE_TAB,
             ResourceLocation.fromNamespaceAndPath("psychiatryk_roles", "custom_items")))) {
            var0.accept(ZIPPER);
            var0.accept(SURVEY_TRIPOD);
            var0.accept(SPIDER_DRILL);
         }
         if (var0.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
            var0.accept(SURVEY_TRIPOD);
            var0.accept(SPIDER_DRILL);
            var0.accept(HAMMER);
            var0.accept(ELECTRIC_HAMMER);
            var0.accept(RIVETER);
            var0.accept(SICKLE);
            var0.accept(HANDBRAKE);
            var0.accept(CARDS);
            var0.accept(HAND_WINCH);
            var0.accept(WINCH_SPIKE);
            var0.accept(RHYTHM_PIPE);
            var0.accept(HORN_O_BOOM);
            var0.accept(TNT_VIAL);
            var0.accept(ZIPPER);
            var0.accept(EXPOSURE_NEEDLE);
            var0.accept(POCKET_BARRICADE);
            var0.accept(THINKPAD);
            var0.accept(FOLDING_CHAIR);
            var0.accept(FONDLING_CHAIR);
         }
      });
      NeoForge.EVENT_BUS.addListener(HammerCombat::tick);
      NeoForge.EVENT_BUS.addListener(ChairCombat::tick);
      NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.HIGH, HornOBoom.Mounted::attack);
      NeoForge.EVENT_BUS.addListener(ExposureNeedle::useOnTarget);
      NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, ExposureNeedle::onDamage);
      NeoForge.EVENT_BUS.addListener(RhythmPipe::tick);
      NeoForge.EVENT_BUS.addListener(RhythmPipe::stop);
      NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, RhythmPipe::cancelVanilla);
      NeoForge.EVENT_BUS.addListener(ChairCombat::stop);
      NeoForge.EVENT_BUS.addListener(HammerCombat::jump);
      NeoForge.EVENT_BUS.addListener(MaceImpact::afterDamage);
      NeoForge.EVENT_BUS.addListener(HammerCombat::holdTarget);
      NeoForge.EVENT_BUS.addListener(HammerCombat::stop);
      NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, HammerCombat::melee);
      NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, ThrowingCards::cancelMelee);
      NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, ChairCombat::cancelVanilla);
      NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, Riveter::attack);
      NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, Riveter::death);
      NeoForge.EVENT_BUS.addListener(Riveter::tick);
      NeoForge.EVENT_BUS.addListener(Riveter::tracking);
      NeoForge.EVENT_BUS.addListener(Riveter::fireHeld);
      NeoForge.EVENT_BUS.addListener(Riveter::stop);
      NeoForge.EVENT_BUS.addListener(Riveter::holdImpact);
      NeoForge.EVENT_BUS.addListener(Handbrake::tick);
      NeoForge.EVENT_BUS.addListener(Handbrake::tracking);
      NeoForge.EVENT_BUS.addListener(Handbrake::stopServer);
      NeoForge.EVENT_BUS.addListener(Handbrake::leaveLevel);
      NeoForge.EVENT_BUS.addListener(Handbrake::joinLevel);
      NeoForge.EVENT_BUS.addListener(WinchHitStop::tick);
      NeoForge.EVENT_BUS.addListener(WinchHitStop::holdPose);
      NeoForge.EVENT_BUS.addListener(WinchHitStop::stop);
      NeoForge.EVENT_BUS.addListener(HandbrakeUpgrade::tooltip);
      NeoForge.EVENT_BUS.addListener(ZipperHarness::tooltip);
      NeoForge.EVENT_BUS.addListener(ZipperHarness::detach);
      if (var2 == Dist.CLIENT) {
         HammerClient.install(var1);
         HandbrakeArt.install(var1);
         CardArt.install(var1);
         WinchArt.install(var1);
         ChairArt.install(var1);
         PipeHud.install();
         HornArt.install(var1);
         BarricadeArt.install(var1);
         ZipperArt.install(var1);
         SurveyArt.install(var1);
         StickerClient.install(var1);
         WallVinylArt.install(var1);
         HammerPaint.install(var1);
         HammerSickleClient.install();
         ThinkPadClient.install(var1);
      }
   }

   public static ResourceLocation id(String var0) {
      return ResourceLocation.fromNamespaceAndPath("pneumatic_hammer", var0);
   }

   static int pressure(ItemStack var0) {
      return Mth.clamp(((CustomData)var0.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY)).copyTag().getInt("Pressure"), 0, 200);
   }

   static void pressure(ItemStack var0, int var1) {
      CompoundTag var2 = ((CustomData)var0.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY)).copyTag();
      if (var1 == 0) {
         var2.remove("Pressure");
      } else {
         var2.putInt("Pressure", var1);
      }

      if (var2.isEmpty()) {
         var0.remove(DataComponents.CUSTOM_DATA);
      } else {
         var0.set(DataComponents.CUSTOM_DATA, CustomData.of(var2));
      }
   }

   static void sound(Level var0, Vec3 var1, SoundEvent var2, float var3, float var4) {
      var0.playSound(null, var1.x, var1.y, var1.z, var2, SoundSource.PLAYERS, var3, var4);
   }

   private static final class HammerItem extends Item {
      HammerItem(Properties var1) {
         super(var1);
      }

      @Override
      public boolean isEnchantable(ItemStack stack) {
         return true;
      }

      @Override
      public int getEnchantmentValue() {
         return 12;
      }

      @Override
      public boolean supportsEnchantment(ItemStack stack, Holder<Enchantment> enchantment) {
         return enchantment.is(Enchantments.QUICK_CHARGE) || enchantment.is(Enchantments.SHARPNESS)
            || super.supportsEnchantment(stack, enchantment);
      }

      @Override
      public boolean isPrimaryItemFor(ItemStack stack, Holder<Enchantment> enchantment) {
         return enchantment.is(Enchantments.QUICK_CHARGE) || enchantment.is(Enchantments.SHARPNESS)
            || super.isPrimaryItemFor(stack, enchantment);
      }

      public void appendHoverText(ItemStack var1, TooltipContext var2, List<Component> var3, TooltipFlag var4) {
         var3.add(
            Component.translatable(HammerMod.electric(var1) ? "pneumatic_hammer.electric_charge_hint" : "pneumatic_hammer.charge_hint")
               .withStyle(ChatFormatting.GRAY)
         );
         var3.add(Component.translatable("pneumatic_hammer.attack_hint").withStyle(ChatFormatting.GRAY));
         var3.add(Component.translatable("pneumatic_hammer.blast_jump_hint").withStyle(ChatFormatting.GRAY));
         if (HammerCombat.hasDeadStop(var1)) {
            var3.add(Component.translatable("pneumatic_hammer.dead_stop_hint").withStyle(ChatFormatting.GRAY));
         }
      }

      public int getUseDuration(ItemStack var1, LivingEntity var2) {
         return 72000;
      }

      public InteractionResultHolder<ItemStack> use(Level var1, Player var2, InteractionHand var3) {
         ItemStack var4 = var2.getItemInHand(var3);
         if (var3 == InteractionHand.MAIN_HAND && HammerMod.pressure(var4) < 200 && !var2.getCooldowns().isOnCooldown(this)) {
            if (!var1.isClientSide && var2 instanceof ServerPlayer var5 && HammerCombat.swinging(var5)) {
               return InteractionResultHolder.fail(var4);
            } else {
               var2.startUsingItem(var3);
               if (!var1.isClientSide && HammerMod.electric(var4)) {
                  HammerMod.sound(var1, var2.position(), HammerMod.MOTOR.get(), 0.85F, 1.0F);
               }

               return InteractionResultHolder.consume(var4);
            }
         } else {
            return InteractionResultHolder.pass(var4);
         }
      }

      public void onUseTick(Level var1, LivingEntity var2, ItemStack var3, int var4) {
         if (var2 instanceof ServerPlayer var5) {
            int var6 = 72000 - var4;
            int var7 = HammerMod.pressure(var3) + HammerMod.pressureGain(var3, var6);
            if (var7 >= 200) {
               HammerMod.pressure(var3, 200);
               var5.stopUsingItem();
               HammerMod.sound(var1, var5.position(), SoundEvents.IRON_TRAPDOOR_CLOSE, 1.25F, 0.74F);
               HammerMod.sound(var1, var5.position(), SoundEvents.FIRE_EXTINGUISH, 0.75F, 0.84F);
               HammerNet.around(var5, 5, var5.position(), -1);
            } else if (!HammerMod.electric(var3) && var6 % 5 == 0) {
               HammerMod.sound(var1, var5.position(), SoundEvents.CHAIN_PLACE, 0.58F, 0.68F + 0.6F * var7 / 200.0F + (var6 % 10 == 0 ? 0.13F : 0.0F));
               if (var6 % 10 == 0) {
                  HammerMod.sound(var1, var5.position(), SoundEvents.PISTON_CONTRACT, 0.26F, 1.45F);
               }
            }
         }
      }

      public void releaseUsing(ItemStack var1, Level var2, LivingEntity var3, int var4) {
         if (!var2.isClientSide) {
            HammerMod.pressure(var1, Math.min(200, HammerMod.pressure(var1) + HammerMod.pressureGain(var1, Math.max(0, 72000 - var4))));
         }
      }
   }
}
