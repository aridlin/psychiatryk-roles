package pl.aridlin.hammer;

import com.mojang.serialization.MapCodec;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.level.Level;

record ChairRecipe(ShapedRecipe recipe) implements CraftingRecipe {
    @Override public boolean matches(CraftingInput input, Level level) { return recipe.matches(input, level); }
    @Override public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        return ThreadLocalRandom.current().nextInt(10) == 0 ? HammerMod.FONDLING_CHAIR.toStack() : recipe.assemble(input, registries);
    }

    @Override public boolean canCraftInDimensions(int w, int h) { return recipe.canCraftInDimensions(w, h); }
    @Override public ItemStack getResultItem(HolderLookup.Provider registries) { return recipe.getResultItem(registries); }
    @Override public NonNullList<Ingredient> getIngredients() { return recipe.getIngredients(); }
    @Override public CraftingBookCategory category() { return recipe.category(); }
    @Override public RecipeSerializer<?> getSerializer() { return HammerMod.CHAIR_RECIPE.get(); }

    static final class Serializer implements RecipeSerializer<ChairRecipe> {
        @Override public MapCodec<ChairRecipe> codec() {
            return RecipeSerializer.SHAPED_RECIPE.codec().xmap(ChairRecipe::new, ChairRecipe::recipe);
        }

        @Override public StreamCodec<RegistryFriendlyByteBuf, ChairRecipe> streamCodec() {
            return RecipeSerializer.SHAPED_RECIPE.streamCodec().map(ChairRecipe::new, ChairRecipe::recipe);
        }
    }
}
