package pl.aridlin.hammer;

import java.util.List;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SimpleCraftingRecipeSerializer;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.neoforged.neoforge.registries.DeferredItem;

final class StickerItems {
    static final DeferredItem<Tool> SHEET = HammerMod.ITEMS.register("sticker_sheet", () -> new Tool(new Item.Properties().stacksTo(1)));
    static final DeferredItem<Tool> FLAG_SHEET = HammerMod.ITEMS.register("flag_sticker_sheet", () -> new Tool(new Item.Properties().stacksTo(1)));
    static final DeferredItem<Tool> STICKER = HammerMod.ITEMS.register("loose_sticker", () -> new Tool(new Item.Properties().stacksTo(1)));
    static final DeferredItem<Tool> SCRAPER = HammerMod.ITEMS.register("sticker_scraper", () -> new Tool(new Item.Properties().stacksTo(1)));
    static final DeferredItem<Tool> REMOVER = HammerMod.ITEMS.register("lessa_remover", () -> new Tool(new Item.Properties().stacksTo(1)));
    static final net.neoforged.neoforge.registries.DeferredHolder<RecipeSerializer<?>,SimpleCraftingRecipeSerializer<Glue>> GLUE =
        HammerMod.RECIPES.register("sticker_glue", () -> new SimpleCraftingRecipeSerializer<>(Glue::new));
    static final DeferredItem<WallVinyl> VINYL =
        HammerMod.ITEMS.register("wall_vinyl", () -> new WallVinyl(new Item.Properties().stacksTo(1)));
    static final DeferredItem<WallVinyl.Squeegee> SQUEEGEE =
        HammerMod.ITEMS.register("vinyl_squeegee", () -> new WallVinyl.Squeegee(new Item.Properties().stacksTo(1)));
    static final java.util.function.Supplier<SimpleCraftingRecipeSerializer<WallVinyl.Recipe>> VINYL_RECIPE =
        HammerMod.RECIPES.register("wall_vinyl", () -> new SimpleCraftingRecipeSerializer<>(WallVinyl.Recipe::new));
    static final long WAIT=60;
    static final int TAKE=0, APPLY=1, SCRAPE=2, TREAT=3, UNCAP=4, FIT=5;

    private static final net.neoforged.neoforge.registries.DeferredRegister<net.minecraft.world.item.CreativeModeTab> TABS =
        net.neoforged.neoforge.registries.DeferredRegister.create(net.minecraft.core.registries.Registries.CREATIVE_MODE_TAB,HammerMod.ID);
    private static final net.minecraft.core.Direction FRONT=net.minecraft.core.Direction.SOUTH;
    private static final java.util.function.Supplier<net.minecraft.world.item.CreativeModeTab> STICKERS = TABS.register("stickers",()->
        net.minecraft.world.item.CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.pneumatic_hammer.stickers"))
            .icon(()->new ItemStack(SHEET.get())).withTabsBefore(CreativeModeTabs.TOOLS_AND_UTILITIES)
            .displayItems((access,output)->{
                output.accept(SHEET); output.accept(SCRAPER); output.accept(REMOVER);
                output.accept(SQUEEGEE);
                output.accept(WallVinyl.roll(16));
                FunctionalStickers.fillTab(output);
                for (int id=0;id<StickerCatalog.COUNT;id++) output.accept(StickerData.looseStack(
                    new StickerData.Decal(id,0,FRONT,127,127,0,0),true));
            }).build());

    private static final java.util.function.Supplier<net.minecraft.world.item.CreativeModeTab> FLAGS = TABS.register("flag_stickers",()->
        net.minecraft.world.item.CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.pneumatic_hammer.flag_stickers"))
            .icon(()->new ItemStack(FLAG_SHEET.get())).withTabsBefore(CreativeModeTabs.TOOLS_AND_UTILITIES)
            .displayItems((access,output)->{
                output.accept(FLAG_SHEET);
                for (int id=StickerCatalog.FIRST_FLAG;id<StickerCatalog.FIRST_FLAG+StickerCatalog.FLAGS.size();id++) {
                    output.accept(StickerData.looseStack(new StickerData.Decal(id,0,FRONT,127,127,0,0),true));
                    output.accept(WallVinyl.roll(id));
                }
            }).build());

    static boolean isSheet(ItemStack stack) { return stack.is(SHEET.get())||stack.is(FLAG_SHEET.get()); }

    static void install(IEventBus mod) {
        TABS.register(mod);
        FunctionalStickers.install(mod);
        StickerEffects.install();
        NeoForge.EVENT_BUS.addListener(StickerItems::tooltip);
        StickerWorld.install();
    }

    static void ensureSheet(ItemStack stack,Level level) {
        if (!StickerData.read(stack).contains("Seed")) StickerData.update(stack, tag -> {
            tag.putLong("Seed", level.random.nextLong());
            tag.putInt("CatalogSize",stack.is(FLAG_SHEET.get())?StickerCatalog.FLAG_POOL:StickerCatalog.COUNT);
        });
    }

    static final class Tool extends Item {
        Tool(Properties properties) { super(properties); }

        @Override public void onCraftedBy(ItemStack stack,Level level,Player player) {
            super.onCraftedBy(stack,level,player);
            if (!level.isClientSide && isSheet(stack)) ensureSheet(stack,level);
        }

        @Override public void inventoryTick(ItemStack stack,Level level,net.minecraft.world.entity.Entity owner,int slot,boolean selected) {
            if (!level.isClientSide && isSheet(stack)) ensureSheet(stack,level);
        }

        @Override public InteractionResultHolder<ItemStack> use(Level level,Player player,InteractionHand hand) {
            ItemStack stack=player.getItemInHand(hand);
            if (hand!=InteractionHand.MAIN_HAND) return InteractionResultHolder.pass(stack);
            if (level.isClientSide) StickerHandling.begin(player.getInventory().selected);
            else if (isSheet(stack)) ensureSheet(stack,level);
            return InteractionResultHolder.sidedSuccess(stack,level.isClientSide);
        }

        @Override public InteractionResult useOn(UseOnContext context) {
            ItemStack stack=context.getItemInHand();
            if (isSheet(stack) || (context.getPlayer()!=null && context.getPlayer().isShiftKeyDown())) return InteractionResult.PASS;
            if (stack.is(REMOVER.get()) && StickerData.prep(stack)!=StickerData.STRAW) return InteractionResult.PASS;
            if (context.getLevel().isClientSide) return InteractionResult.SUCCESS;
            if (context.getPlayer() instanceof ServerPlayer player && StickerWorld.use(player,context)) return InteractionResult.CONSUME;
            return InteractionResult.PASS;
        }

        @Override public Component getName(ItemStack stack) {
            StickerData.Decal decal=StickerData.loose(stack);
            if (stack.is(STICKER.get()) && decal!=null) {
                return Component.translatable(StickerData.sticky(stack)?"item.pneumatic_hammer.loose_sticker.named":
                    "item.pneumatic_hammer.loose_sticker.dry",StickerCatalog.name(decal.id()));
            }
            return super.getName(stack);
        }

        @Override public void appendHoverText(ItemStack stack, TooltipContext context,List<Component> lines,TooltipFlag flag) {
            StickerData.Decal decal=StickerData.loose(stack);
            if (decal != null) {
                lines.add(Component.translatable("sticker.pneumatic_hammer.finish."+StickerCatalog.finish(decal.id())));
                var effect = StickerEffects.forDesign(decal.id() / StickerCatalog.COLORS);
                if (effect != null) lines.add(Component.translatable(effect.key()));
                lines.add(Component.literal("Sneak-use with a target item in your offhand"));
            } else if (stack.is(REMOVER.get())) {
                lines.add(Component.translatable("sticker.pneumatic_hammer.prep."+StickerData.prep(stack)));
            } else if (isSheet(stack)) {
                lines.add(Component.translatable("sticker.pneumatic_hammer.sheet"));
            }
        }
    }

    static void action(ServerPlayer player,StickerNet.Action action) {
        int selected=player.getInventory().selected;
        if (selected!=action.source() || player.isSpectator()) return;
        ItemStack held=player.getInventory().getItem(selected);
        int operation=action.operation();
        if (held.is(REMOVER.get()) && (operation==UNCAP || operation==FIT)) {
            int required=operation==UNCAP?StickerData.SEALED:StickerData.UNCAPPED;
            if (StickerData.prep(held)==required) {
                StickerData.prep(held,required+1);
                HammerMod.sound(player.level(),player.position(),SoundEvents.IRON_TRAPDOOR_CLOSE,.38F,operation==UNCAP?1.52F:1.93F);
            }
        } else if (operation==TAKE && isSheet(held)) {
            int index=action.index();
            ensureSheet(held,player.level());
            if (index<0 || index>=StickerCatalog.STICKERS_PER_SHEET || StickerData.peeled(held,index)) return;
            int id=StickerData.sheet(held).get(index).id();
            StickerData.peel(held,index);
            player.getInventory().placeItemBackInInventory(StickerData.looseStack(
                new StickerData.Decal(id,0,net.minecraft.core.Direction.SOUTH,127,127,0,0),true));
            HammerMod.sound(player.level(),player.position(),SoundEvents.BOOK_PAGE_TURN,.54F,1.18F);
        } else {
            editItem(player,held,action);
        }
        player.getInventory().setChanged();
        player.containerMenu.broadcastChanges();
    }

    private static void editItem(ServerPlayer player,ItemStack held,StickerNet.Action a) {
        int slot=a.target();
        if (slot==a.source() || slot<0 || slot>=player.getInventory().getContainerSize()) return;
        ItemStack target=player.getInventory().getItem(slot);
        if (target.isEmpty()) return;
        List<StickerData.Decal> stickers= new java.util.ArrayList<>(StickerData.list(target));
        ItemStack recovered=null;
        if (a.operation()==APPLY && held.is(STICKER.get()) && StickerData.sticky(held)
            && stickers.size()<StickerData.MAX_DECALS && a.face()>=0 && a.face()<6) {
            StickerData.Decal decal=StickerData.loose(held);
            if (decal==null) return;
            stickers.add(decal.at(net.minecraft.core.Direction.from3DDataValue(a.face()),a.u(),a.v(),a.angle()));
            held.consume(1,player);
        } else {
            int index=a.index();
            if (index<0 || index>=stickers.size()) return;
            StickerData.Decal sticker=stickers.get(index);
            if (a.operation()==SCRAPE && held.is(SCRAPER.get())) {
                stickers.set(index,sticker.scuff());
            } else if (a.operation()==TREAT && held.is(REMOVER.get()) && StickerData.prep(held)==StickerData.STRAW) {
                long time=player.level().getGameTime();
                if (sticker.loosenedAt()==0) {
                    stickers.set(index,sticker.wet(time+WAIT));
                    spray(player,player.getEyePosition());
                } else if (time>=sticker.loosenedAt()) {
                    recovered=StickerData.looseStack(stickers.remove(index),false);
                    HammerMod.sound(player.level(),player.position(),SoundEvents.BOOK_PAGE_TURN,.81F,.67F);
                } else return;
            } else return;
        }
        ItemStack remainder=ItemStack.EMPTY;
        if (target.getCount()>1) {
            remainder=target.copyWithCount(target.getCount()-1);
            target.setCount(1);
        }
        StickerData.write(target,stickers);
        if (!remainder.isEmpty()) player.getInventory().placeItemBackInInventory(remainder);
        if (recovered!=null) player.getInventory().placeItemBackInInventory(recovered);
        if (a.operation()==APPLY) HammerMod.sound(player.level(),player.position(),SoundEvents.BOOK_PAGE_TURN,.43F,.87F);
    }

    static void spray(ServerPlayer player,net.minecraft.world.phys.Vec3 at) {
        HammerMod.sound(player.level(),at,SoundEvents.FIRE_EXTINGUISH,.37F,1.8F);
        player.serverLevel().sendParticles(net.minecraft.core.particles.ParticleTypes.CLOUD,
            at.x,at.y,at.z,7,.055,.055,.055,.019);
    }

    private static void tooltip(ItemTooltipEvent event) {
        var decals=StickerData.list(event.getItemStack());
        if (!decals.isEmpty()) event.getToolTip().add(Component.translatable("sticker.pneumatic_hammer.count",decals.size()));
    }

    static final class Glue extends CustomRecipe {
        Glue(CraftingBookCategory category) { super(category); }

        private ItemStack dry(CraftingInput input) {
            ItemStack found=ItemStack.EMPTY;
            boolean slime=false;
            for (int i=0;i<input.size();i++) {
                ItemStack stack=input.getItem(i);
                if (stack.isEmpty()) continue;
                if (stack.is(Items.SLIME_BALL) && !slime) slime=true;
                else if (stack.is(STICKER.get()) && found.isEmpty() && StickerData.loose(stack)!=null && !StickerData.sticky(stack)) found=stack;
                else return ItemStack.EMPTY;
            }
            return slime?found:ItemStack.EMPTY;
        }
        @Override public boolean matches(CraftingInput input,Level level) { return !dry(input).isEmpty(); }
        @Override public ItemStack assemble(CraftingInput input,HolderLookup.Provider lookup) {
            ItemStack dry=dry(input);
            return dry.isEmpty()?ItemStack.EMPTY:StickerData.looseStack(StickerData.loose(dry),true);
        }
        @Override public boolean canCraftInDimensions(int w,int h) { return w*h>=2; }
        @Override public RecipeSerializer<?> getSerializer() { return GLUE.get(); }
    }
}
