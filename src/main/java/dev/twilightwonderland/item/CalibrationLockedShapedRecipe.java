package dev.twilightwonderland.item;

import com.google.gson.JsonObject;
import dev.twilightwonderland.client.companion.ClientCompanionState;
import dev.twilightwonderland.companion.CompanionVessel;
import dev.twilightwonderland.mixin.CraftingMenuAccessor;
import dev.twilightwonderland.mixin.InventoryMenuAccessor;
import dev.twilightwonderland.mixin.TransientCraftingContainerAccessor;
import net.minecraft.core.NonNullList;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

import javax.annotation.Nullable;

/** The command watch can be replaced with materials while the contract is equipped or after landing unlock. */
public final class CalibrationLockedShapedRecipe extends ShapedRecipe {
    public CalibrationLockedShapedRecipe(
            ResourceLocation id,
            String group,
            CraftingBookCategory category,
            int width,
            int height,
            NonNullList<Ingredient> ingredients,
            ItemStack result,
            boolean showNotification) {
        super(id, group, category, width, height, ingredients, result, showNotification);
    }

    @Override
    public boolean matches(CraftingContainer container, Level level) {
        if (!super.matches(container, level)) {
            return false;
        }
        return canCraftForContainer(container, level);
    }

    public static boolean canCraftForContainer(CraftingContainer container, Level level) {
        if (level.isClientSide) {
            Boolean canCraft = DistExecutor.unsafeCallWhenOn(Dist.CLIENT, () -> ClientCompanionState::canCraftPocketWatch);
            return Boolean.TRUE.equals(canCraft);
        }
        return resolvePlayer(container) instanceof ServerPlayer serverPlayer && CompanionVessel.canCraftPocketWatch(serverPlayer);
    }

    /** The cached output must also follow eligibility changes when a crafting grid is already open. */
    public static void refreshCraftingResult(ServerPlayer player) {
        if (player.connection == null) return;
        AbstractContainerMenu menu = player.containerMenu;
        if (menu instanceof CraftingMenu craftingMenu) {
            craftingMenu.slotsChanged(craftingMenu.getSlot(1).container); // First input slot, after the result.
        } else if (menu instanceof InventoryMenu inventoryMenu) {
            inventoryMenu.slotsChanged(inventoryMenu.getCraftSlots());
        }
    }

    @Nullable
    private static Player resolvePlayer(CraftingContainer container) {
        if (container instanceof TransientCraftingContainer transientContainer) {
            AbstractContainerMenu menu = ((TransientCraftingContainerAccessor) transientContainer).wonderland$getMenu();
            if (menu instanceof CraftingMenu craftingMenu) {
                return ((CraftingMenuAccessor) craftingMenu).wonderland$getPlayer();
            }
            if (menu instanceof InventoryMenu inventoryMenu) {
                return ((InventoryMenuAccessor) inventoryMenu).wonderland$getOwner();
            }
        }
        return null;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return WonderlandRecipes.CALIBRATION_SHAPED.get();
    }

    public static final class Serializer implements RecipeSerializer<CalibrationLockedShapedRecipe> {
        @Override
        public CalibrationLockedShapedRecipe fromJson(ResourceLocation id, JsonObject json) {
            ShapedRecipe base = RecipeSerializer.SHAPED_RECIPE.fromJson(id, json);
            return new CalibrationLockedShapedRecipe(
                    base.getId(),
                    base.getGroup(),
                    base.category(),
                    base.getWidth(),
                    base.getHeight(),
                    base.getIngredients(),
                    base.getResultItem(null),
                    base.showNotification());
        }

        @Override
        public CalibrationLockedShapedRecipe fromNetwork(ResourceLocation id, FriendlyByteBuf buf) {
            ShapedRecipe base = RecipeSerializer.SHAPED_RECIPE.fromNetwork(id, buf);
            if (base == null) return null;
            return new CalibrationLockedShapedRecipe(
                    base.getId(),
                    base.getGroup(),
                    base.category(),
                    base.getWidth(),
                    base.getHeight(),
                    base.getIngredients(),
                    base.getResultItem(null),
                    base.showNotification());
        }

        @Override
        public void toNetwork(FriendlyByteBuf buf, CalibrationLockedShapedRecipe recipe) {
            RecipeSerializer.SHAPED_RECIPE.toNetwork(buf, recipe);
        }
    }
}
