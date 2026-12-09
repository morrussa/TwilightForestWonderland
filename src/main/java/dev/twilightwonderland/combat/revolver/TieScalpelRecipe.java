package dev.twilightwonderland.combat.revolver;

import dev.twilightwonderland.item.WonderlandItems;
import dev.twilightwonderland.item.WonderlandRecipes;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;

public final class TieScalpelRecipe extends CustomRecipe {
    public TieScalpelRecipe(ResourceLocation id, CraftingBookCategory category) {
        super(id, category);
    }

    @Override
    public boolean matches(CraftingContainer input, Level level) {
        return parts(input) != null;
    }

    @Override
    public ItemStack assemble(CraftingContainer input, RegistryAccess registries) {
        Parts parts = parts(input);
        if (parts == null) return ItemStack.EMPTY;
        ItemStack gun = parts.revolver().copyWithCount(1);
        GunAttachments.set(gun, GunAttachmentSlot.UNDERBARREL, parts.scalpel());
        return gun;
    }

    private static Parts parts(CraftingContainer input) {
        ItemStack revolver = ItemStack.EMPTY;
        ItemStack scalpel = ItemStack.EMPTY;
        boolean string = false;
        for (int slot = 0; slot < input.getContainerSize(); slot++) {
            ItemStack stack = input.getItem(slot);
            if (stack.isEmpty()) continue;
            if (stack.is(WonderlandItems.REVOLVER.get()) && revolver.isEmpty()
                    && GunAttachments.get(stack, GunAttachmentSlot.UNDERBARREL).isEmpty()) {
                revolver = stack;
            } else if (stack.is(WonderlandItems.SCALPEL.get()) && scalpel.isEmpty()) {
                scalpel = stack;
            } else if (stack.is(Items.STRING) && !string) {
                string = true;
            } else {
                return null;
            }
        }
        return string && GunAttachments.fits(revolver, GunAttachmentSlot.UNDERBARREL, scalpel)
                ? new Parts(revolver, scalpel) : null;
    }

    private record Parts(ItemStack revolver, ItemStack scalpel) {}

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width * height >= 3;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return WonderlandRecipes.TIE_SCALPEL.get();
    }
}
