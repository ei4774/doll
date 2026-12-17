package dev.tiningdoll;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SimpleCraftingRecipeSerializer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModRecipes {
    private static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS =
            DeferredRegister.create(Registries.RECIPE_SERIALIZER, DollMod.MOD_ID);
    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<DollCopyRecipe>> COPY =
            SERIALIZERS.register("copy_doll", () -> new SimpleCraftingRecipeSerializer<>(DollCopyRecipe::new));
    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<DollNamedRecipe>> NAMED =
            SERIALIZERS.register("named_doll", () -> new SimpleCraftingRecipeSerializer<>(DollNamedRecipe::new));

    private ModRecipes() {
    }

    public static void register(IEventBus bus) {
        SERIALIZERS.register(bus);
    }
}
