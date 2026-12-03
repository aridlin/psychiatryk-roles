package pl.aridlin.hammer;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SmithingRecipeInput;
import net.minecraft.world.item.crafting.SmithingTransformRecipe;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

public final class ZipperHarness extends SmithingTransformRecipe {
    private static final String KEY = "PsychiatrykZippedWings";

    ZipperHarness() {
        super(Ingredient.of(HammerMod.ZIPPER.get()), Ingredient.of(Items.LEATHER_CHESTPLATE,
            Items.CHAINMAIL_CHESTPLATE, Items.IRON_CHESTPLATE, Items.GOLDEN_CHESTPLATE,
            Items.DIAMOND_CHESTPLATE, Items.NETHERITE_CHESTPLATE), Ingredient.of(Items.ELYTRA),
            new ItemStack(Items.IRON_CHESTPLATE));
    }

    private static CompoundTag data(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).getUnsafe();
    }

    public static boolean attached(ItemStack stack) {
        return stack.getItem() instanceof ArmorItem armor && armor.getEquipmentSlot() == EquipmentSlot.CHEST
            && data(stack).contains(KEY, CompoundTag.TAG_COMPOUND);
    }

    public static ItemStack wings(ItemStack stack, HolderLookup.Provider registries) {
        if (!attached(stack)) return ItemStack.EMPTY;
        ItemStack wings = ItemStack.parseOptional(registries, data(stack).getCompound(KEY));
        return wings.is(Items.ELYTRA) ? wings : ItemStack.EMPTY;
    }

    public static void store(ItemStack stack, ItemStack wings, HolderLookup.Provider registries) {
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.put(KEY, wings.save(registries)));
    }

    public static boolean fly(ItemStack stack, LivingEntity entity, int flightTicks) {
        var wings = wings(stack, entity.registryAccess());
        if (wings.isEmpty() || !wings.canElytraFly(entity)) return false;
        int previousDamage = wings.getDamageValue();
        boolean flying = wings.elytraFlightTick(entity, flightTicks);
        if (!entity.level().isClientSide && wings.getDamageValue() != previousDamage) {
            store(stack, wings, entity.registryAccess());
        }
        return flying;
    }

    @Override public boolean isBaseIngredient(ItemStack stack) {
        return stack.getItem() instanceof ArmorItem armor && armor.getEquipmentSlot() == EquipmentSlot.CHEST;
    }

    @Override public boolean matches(SmithingRecipeInput input, Level level) {
        return isTemplateIngredient(input.template()) && isBaseIngredient(input.base())
            && !attached(input.base()) && isAdditionIngredient(input.addition());
    }

    @Override public ItemStack assemble(SmithingRecipeInput input, HolderLookup.Provider registries) {
        ItemStack result = input.base().copyWithCount(1);
        store(result, input.addition().copyWithCount(1), registries);
        return result;
    }

    @Override public RecipeSerializer<?> getSerializer() { return HammerMod.ZIPPER_HARNESS.get(); }

    static void detach(PlayerInteractEvent.RightClickItem event) {
        if (event.getHand() != InteractionHand.MAIN_HAND || !event.getEntity().isShiftKeyDown()) return;
        var plate = event.getItemStack();
        var wings = wings(plate, event.getEntity().registryAccess());
        if (wings.isEmpty()) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide));
        if (event.getLevel().isClientSide) return;
        CustomData.update(DataComponents.CUSTOM_DATA, plate, tag -> tag.remove(KEY));
        if (!event.getEntity().addItem(wings)) event.getEntity().drop(wings, false);
    }

    static void tooltip(ItemTooltipEvent event) {
        if (attached(event.getItemStack())) {
            event.getToolTip().add(Component.translatable("pneumatic_hammer.zipped_wings"));
            event.getToolTip().add(Component.translatable("pneumatic_hammer.unzip_wings"));
        }
    }

    static final class Serializer implements RecipeSerializer<ZipperHarness> {
        @Override public MapCodec<ZipperHarness> codec() { return MapCodec.unit(ZipperHarness::new); }
        @Override public StreamCodec<RegistryFriendlyByteBuf, ZipperHarness> streamCodec() {
            return StreamCodec.of((buffer, recipe) -> {}, buffer -> new ZipperHarness());
        }
    }
}
