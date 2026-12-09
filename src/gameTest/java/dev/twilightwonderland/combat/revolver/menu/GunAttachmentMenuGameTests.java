package dev.twilightwonderland.combat.revolver.menu;

import com.mojang.authlib.GameProfile;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.combat.revolver.GunAttachmentSlot;
import dev.twilightwonderland.combat.revolver.GunAttachments;
import dev.twilightwonderland.combat.revolver.TieScalpelRecipe;
import dev.twilightwonderland.item.WonderlandItems;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

@GameTestHolder(TwilightWonderland.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GunAttachmentMenuGameTests {
    private static final GunAttachmentSlot MOUNT = GunAttachmentSlot.UNDERBARREL;
    private static final int HELD = 4;
    private static final int MATERIAL = 10;

    private GunAttachmentMenuGameTests() {}

    @GameTest(template = "empty")
    public static void attachmentMenuPersistsBoundStack(GameTestHelper helper) {
        FakePlayer player = player(helper);
        Inventory inventory = player.getInventory();
        ItemStack gun = player.getMainHandItem();
        gun.getOrCreateTag().putInt("FixtureGunMarker", 17);
        GunAttachmentMenu menu = menu(player);
        int mount = menu.mountTypes().indexOf(MOUNT);
        ItemStack blade = blade(1);
        ItemStack expected = blade.copy();
        menu.setCarried(blade);
        menu.clicked(mount, 0, ClickType.PICKUP, player);
        helper.assertTrue(ItemStack.matches(menu.getCarried(), expected) && installed(gun).isEmpty(),
                "A cursor install without string must change neither the blade nor the gun");

        inventory.setItem(MATERIAL, new ItemStack(Items.STRING, 2));
        menu.clicked(mount, 1, ClickType.PICKUP, player);
        helper.assertTrue(menu.getCarried().isEmpty() && inventory.getItem(MATERIAL).getCount() == 1,
                "Installing with the mouse must consume one blade and exactly one string");
        helper.assertTrue(player.getMainHandItem() == gun && gun.getTag().getInt("FixtureGunMarker") == 17,
                "An install must mutate only the real held gun's attachment NBT in place");
        ItemStack savedAndReloaded = ItemStack.of(gun.save(new CompoundTag()));
        helper.assertTrue(ItemStack.matches(menu.getSlot(mount).getItem(), expected)
                        && ItemStack.matches(installed(savedAndReloaded), expected),
                "Both the exposed slot and a serialized gun must preserve the full installed stack tag");

        menu.removed(player);
        helper.assertTrue(inventory.countItem(WonderlandItems.SCALPEL.get()) == 0,
                "Closing with an installed blade must not return an extra copy");
        GunAttachmentMenu reopened = menu(player);
        reopened.clicked(mount, 0, ClickType.PICKUP, player);
        helper.assertTrue(installed(gun).isEmpty() && ItemStack.matches(reopened.getCarried(), expected)
                        && inventory.getItem(MATERIAL).getCount() == 1,
                "Detaching after reopening must return the original stack to the cursor, not refund string");
        reopened.removed(player);
        helper.assertTrue(reopened.getCarried().isEmpty() && inventory.countItem(WonderlandItems.SCALPEL.get()) == 1,
                "Vanilla close must return just the detached cursor item");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void attachmentMenuQuickMoveIsAtomic(GameTestHelper helper) {
        FakePlayer player = player(helper);
        Inventory inventory = player.getInventory();
        GunAttachmentMenu menu = menu(player);
        int mount = menu.mountTypes().indexOf(MOUNT);
        // Exercise a source stack greater than one independently of the current scalpel's stack limit.
        inventory.setItem(9, blade(2));
        inventory.setItem(MATERIAL, new ItemStack(Items.STRING, 2));
        ItemStack expected = inventory.getItem(9).copyWithCount(1);
        menu.clicked(playerSlot(menu, inventory, 9), 0, ClickType.QUICK_MOVE, player);
        helper.assertTrue(ItemStack.matches(installed(player.getMainHandItem()), expected)
                        && ItemStack.matches(inventory.getItem(9), expected) && inventory.getItem(MATERIAL).getCount() == 1,
                "Shift install must consume one from a source stack and one string, even when vanilla loops");

        for (int i = 0; i < Inventory.INVENTORY_SIZE; ++i) {
            if (inventory.getItem(i).isEmpty()) inventory.setItem(i, new ItemStack(Items.COBBLESTONE, 64));
        }
        menu.clicked(mount, 0, ClickType.QUICK_MOVE, player);
        helper.assertTrue(ItemStack.matches(installed(player.getMainHandItem()), expected) && menu.getCarried().isEmpty(),
                "Shift detach must not lose, drop or duplicate an attachment when the inventory is full");
        // Make only a hotbar slot after the locked gun available.
        inventory.setItem(8, ItemStack.EMPTY);
        menu.clicked(mount, 0, ClickType.QUICK_MOVE, player);
        helper.assertTrue(installed(player.getMainHandItem()).isEmpty() && ItemStack.matches(inventory.getItem(8), expected)
                        && inventory.countItem(WonderlandItems.SCALPEL.get()) == 2 && inventory.getItem(MATERIAL).getCount() == 1,
                "With one slot available, shift detach must return exactly the installed stack and no string");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void attachmentMenuRejectsStaleOrLockedClicks(GameTestHelper helper) {
        FakePlayer player = player(helper);
        Inventory inventory = player.getInventory();
        ItemStack gun = player.getMainHandItem();
        ItemStack replacement = gun.copy();
        inventory.setItem(5, replacement);
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.SHIELD));
        GunAttachmentMenus.open(player, 5);
        helper.assertTrue(player.containerMenu == player.inventoryMenu, "A stale open request must not pick a different gun");
        GunAttachmentMenu menu = menu(player);
        int mount = menu.mountTypes().indexOf(MOUNT);
        int held = playerSlot(menu, inventory, HELD);
        int other = playerSlot(menu, inventory, 5);

        player.getAbilities().instabuild = true;
        menu.clicked(held, 0, ClickType.PICKUP, player);
        menu.clicked(held, 0, ClickType.QUICK_MOVE, player);
        menu.clicked(held, 0, ClickType.CLONE, player);
        menu.clicked(held, 0, ClickType.THROW, player);
        menu.clicked(held, Inventory.SLOT_OFFHAND, ClickType.SWAP, player);
        menu.clicked(other, HELD, ClickType.SWAP, player);
        menu.clicked(other, -2, ClickType.SWAP, player);
        menu.clicked(other, Inventory.INVENTORY_SIZE, ClickType.SWAP, player);
        helper.assertTrue(player.getMainHandItem() == gun && inventory.getItem(5) == replacement
                        && player.getOffhandItem().is(Items.SHIELD) && menu.getCarried().isEmpty(),
                "The bound gun must be locked as either end of every normal inventory operation");

        inventory.setItem(MATERIAL, new ItemStack(Items.STRING));
        menu.setCarried(blade(1));
        menu.clicked(AbstractContainerMenu.SLOT_CLICKED_OUTSIDE, 0, ClickType.QUICK_CRAFT, player);
        menu.clicked(mount, 1, ClickType.QUICK_CRAFT, player);
        menu.clicked(held, 1, ClickType.QUICK_CRAFT, player);
        menu.clicked(AbstractContainerMenu.SLOT_CLICKED_OUTSIDE, 2, ClickType.QUICK_CRAFT, player);
        helper.assertTrue(installed(gun).isEmpty() && menu.getCarried().getCount() == 1 && !menu.canDragTo(menu.getSlot(held)),
                "Drag distribution must not write a mount or the locked gun");

        inventory.selected = 5;
        helper.assertTrue(!menu.stillValid(player), "Changing to another selected gun must invalidate the menu");
        menu.clicked(mount, 0, ClickType.PICKUP, player);
        inventory.selected = HELD;
        inventory.setItem(HELD, replacement);
        helper.assertTrue(!menu.stillValid(player), "Replacing the held object even with a matching gun must invalidate it");
        menu.clicked(mount, 0, ClickType.PICKUP, player);
        inventory.setItem(HELD, ItemStack.EMPTY);
        player.setItemInHand(InteractionHand.OFF_HAND, gun);
        helper.assertTrue(!menu.stillValid(player), "Moving the gun to the offhand must invalidate the menu");
        menu.clicked(mount, 0, ClickType.PICKUP, player);
        player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        inventory.setItem(HELD, gun);
        player.setHealth(0);
        helper.assertTrue(!menu.stillValid(player), "Death must invalidate the held menu even with keep-inventory");
        menu.clicked(mount, 0, ClickType.PICKUP, player);
        helper.assertTrue(installed(gun).isEmpty() && installed(replacement).isEmpty()
                        && menu.getCarried().getCount() == 1 && inventory.getItem(MATERIAL).getCount() == 1,
                "Stale interactions must not consume a blade or string or mutate either gun");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void attachmentMenuAcceptsOldRecipe(GameTestHelper helper) {
        FakePlayer player = player(helper);
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(TwilightWonderland.MOD_ID, "tie_scalpel");
        TieScalpelRecipe recipe = (TieScalpelRecipe) helper.getLevel().getRecipeManager().byKey(id).orElseThrow();
        CraftingMenu crafting = new CraftingMenu(1, player.getInventory());
        CraftingContainer grid = (CraftingContainer) crafting.getSlot(1).container;
        ItemStack scalpel = blade(1);
        grid.setItem(7, player.getMainHandItem().copy());
        grid.setItem(1, new ItemStack(Items.STRING));
        grid.setItem(3, scalpel);
        helper.assertTrue(recipe.matches(grid, helper.getLevel()), "The existing shapeless recipe must still accept gun, blade and string");
        ItemStack output = recipe.assemble(grid, helper.getLevel().registryAccess());
        player.getInventory().setItem(HELD, output);
        GunAttachmentMenu menu = menu(player);
        int mount = menu.mountTypes().indexOf(MOUNT);
        helper.assertTrue(ItemStack.matches(menu.getSlot(mount).getItem(), scalpel),
                "The old recipe's output must be shown in the same mount slot as GUI-installed blades");
        menu.clicked(mount, 0, ClickType.PICKUP, player);
        helper.assertTrue(installed(output).isEmpty() && ItemStack.matches(menu.getCarried(), scalpel),
                "The recipe's original blade, including its tag, must be detachable in the GUI");
        helper.succeed();
    }

    private static FakePlayer player(GameTestHelper helper) {
        FakePlayer player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "AttachmentTest"));
        player.setGameMode(GameType.SURVIVAL);
        player.getInventory().selected = HELD;
        player.getInventory().setItem(HELD, new ItemStack(WonderlandItems.REVOLVER.get()));
        return player;
    }

    private static GunAttachmentMenu menu(FakePlayer player) {
        ItemStack gun = player.getMainHandItem();
        GunAttachmentMenu menu = new GunAttachmentMenu(2, player.getInventory(), HELD, gun, GunAttachments.slots(gun));
        player.containerMenu = menu;
        return menu;
    }

    private static int playerSlot(GunAttachmentMenu menu, Inventory inventory, int inventoryIndex) {
        return menu.slots.stream().filter(slot -> slot.container == inventory && slot.getSlotIndex() == inventoryIndex)
                .findFirst().orElseThrow().index;
    }

    private static ItemStack blade(int count) {
        ItemStack blade = new ItemStack(WonderlandItems.SCALPEL.get(), count);
        blade.setHoverName(Component.literal("Fixture scalpel"));
        blade.getOrCreateTag().putString("FixtureBladeMarker", "keep this tag");
        return blade;
    }

    private static ItemStack installed(ItemStack gun) {
        return GunAttachments.get(gun, MOUNT);
    }
}
