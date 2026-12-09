package dev.twilightwonderland.item;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.combat.revolver.TieScalpelRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SimpleCraftingRecipeSerializer;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class WonderlandRecipes {
    public static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS =
            DeferredRegister.create(ForgeRegistries.RECIPE_SERIALIZERS, TwilightWonderland.MOD_ID);

    public static final RegistryObject<RecipeSerializer<CalibrationLockedShapedRecipe>> CALIBRATION_SHAPED =
            SERIALIZERS.register("calibration_shaped", CalibrationLockedShapedRecipe.Serializer::new);
    public static final RegistryObject<SimpleCraftingRecipeSerializer<TieScalpelRecipe>> TIE_SCALPEL =
            SERIALIZERS.register("tie_scalpel", () -> new SimpleCraftingRecipeSerializer<>(TieScalpelRecipe::new));

    private WonderlandRecipes() {}
}
