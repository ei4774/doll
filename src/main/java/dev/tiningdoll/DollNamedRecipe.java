package dev.tiningdoll;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;

public final class DollNamedRecipe extends CustomRecipe {
    public DollNamedRecipe(CraftingBookCategory category) {
        super(category);
    }

    @Override
    public boolean matches(CraftingInput input, Level level) {
        if (input.width() != 3 || input.height() != 3 || DollItem.nameTagSkin(input.getItem(4)).isEmpty()) {
            return false;
        }
        for (int slot = 0; slot < input.size(); slot++) {
            if (slot != 4 && !input.getItem(slot).is(DollTags.WOOL)) return false;
        }
        return true;
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        return DollItem.nameTagSkin(input.getItem(4)).map(name -> {
            ItemStack result = new ItemStack(ModBlocks.DOLL_ITEM.get());
            DollItem.setSkin(result, name);
            result.set(DataComponents.CUSTOM_NAME, Component.translatable("item.doll.named", name));
            return result;
        }).orElse(ItemStack.EMPTY);
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width >= 3 && height >= 3;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return ModRecipes.NAMED.get();
    }
}
