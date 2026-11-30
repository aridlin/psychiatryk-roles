package pl.aridlin.bass;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SmithingRecipeInput;
import net.minecraft.world.item.crafting.SmithingTransformRecipe;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

final class BoomboxUpgrade extends SmithingTransformRecipe {
    private static final ResourceLocation SCOOTER_ITEM = ResourceLocation.parse("goplanska_kukirin:kukirin_scooter");
    private static final ResourceLocation SCOOTER_TYPE = ResourceLocation.parse("goplanska_kukirin:scooter");
    private static final String KEY = "GoplanskaScooterBassCannon";

    BoomboxUpgrade() {
        super(Ingredient.EMPTY, Ingredient.of(BuiltInRegistries.ITEM.get(SCOOTER_ITEM)),
              Ingredient.of(BassMod.BOX_ITEM.get()), upgraded(new ItemStack(BuiltInRegistries.ITEM.get(SCOOTER_ITEM))));
    }

    private static ItemStack upgraded(ItemStack stack) {
        ItemStack result = stack.copyWithCount(1);
        if (!result.isEmpty()) CustomData.update(DataComponents.CUSTOM_DATA, result, tag -> tag.putBoolean(KEY, true));
        return result;
    }

    static boolean mounted(Entity vehicle) {
        return vehicle instanceof LivingEntity scooter && SCOOTER_TYPE.equals(BuiltInRegistries.ENTITY_TYPE.getKey(scooter.getType()))
            && hasUpgrade(scooter.getItemBySlot(EquipmentSlot.FEET));
    }

    private static boolean hasUpgrade(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).getUnsafe().getBoolean(KEY);
    }

    @Override public boolean matches(SmithingRecipeInput input, Level level) {
        return !hasUpgrade(input.base()) && super.matches(input, level);
    }

    @Override public ItemStack assemble(SmithingRecipeInput input, HolderLookup.Provider registries) {
        return upgraded(input.base());
    }

    @Override public boolean isIncomplete() {
        return !BuiltInRegistries.ITEM.containsKey(SCOOTER_ITEM);
    }

    @Override public RecipeSerializer<?> getSerializer() {
        return BassMod.UPGRADE.get();
    }

    static void tooltip(ItemTooltipEvent event) {
        if (hasUpgrade(event.getItemStack()))
            event.getToolTip().add(Component.translatable("psychiatryk_bass.scooter_upgrade"));
    }

    static final class Serializer implements RecipeSerializer<BoomboxUpgrade> {
        @Override public MapCodec<BoomboxUpgrade> codec() {
            return MapCodec.unit(BoomboxUpgrade::new);
        }
        @Override public StreamCodec<RegistryFriendlyByteBuf, BoomboxUpgrade> streamCodec() {
            return StreamCodec.of((buffer, recipe) -> {}, buffer -> new BoomboxUpgrade());
        }
    }
}
