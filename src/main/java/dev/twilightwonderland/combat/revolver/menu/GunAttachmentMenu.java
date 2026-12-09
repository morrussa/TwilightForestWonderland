package dev.twilightwonderland.combat.revolver.menu;

import dev.twilightwonderland.combat.revolver.GunAttachmentSlot;
import dev.twilightwonderland.combat.revolver.GunAttachments;
import dev.twilightwonderland.item.WonderlandItems;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.List;

public final class GunAttachmentMenu extends AbstractContainerMenu {
    private static final int COLUMNS = 9;
    private static final int STORAGE_ROWS = 3;
    private static final int SLOT_STEP = 18;
    private static final int MOUNT_TOP = 24;
    private static final int MOUNT_STEP = 34;

    private final Inventory inventory;
    private final int hotbarIndex;
    private final int hotbarStart;
    private final int gunSlotIndex;
    private final List<GunAttachmentSlot> mountTypes;
    // Server-only identity; client inventory stacks are replaced by vanilla slot sync.
    @Nullable
    private final ItemStack boundGun;
    private boolean closed;

    GunAttachmentMenu(int id, Inventory inventory, int hotbarIndex, @Nullable ItemStack boundGun,
                      List<GunAttachmentSlot> mountTypes) {
        super(GunAttachmentMenus.GUN_ATTACHMENTS.get(), id);
        this.inventory = inventory;
        this.hotbarIndex = hotbarIndex;
        this.boundGun = boundGun;
        this.mountTypes = List.copyOf(mountTypes);
        this.hotbarStart = mountTypes.size() + STORAGE_ROWS * COLUMNS;
        this.gunSlotIndex = hotbarStart + hotbarIndex;

        SimpleContainer syncedMounts = new SimpleContainer(mountTypes.size());
        for (int i = 0; i < mountTypes.size(); ++i) {
            addSlot(new MountSlot(syncedMounts, i, mountTypes.get(i)));
        }
        int inventoryTop = inventoryTop();
        for (int row = 0; row < STORAGE_ROWS; ++row) {
            for (int col = 0; col < COLUMNS; ++col) {
                addSlot(new Slot(inventory, COLUMNS + row * COLUMNS + col,
                        8 + col * SLOT_STEP, inventoryTop + row * SLOT_STEP));
            }
        }
        for (int col = 0; col < COLUMNS; ++col) {
            int x = 8 + col * SLOT_STEP;
            int y = inventoryTop + 58;
            addSlot(col == hotbarIndex ? new LockedGunSlot(inventory, col, x, y) : new Slot(inventory, col, x, y));
        }
    }

    static GunAttachmentMenu fromNetwork(int id, Inventory inventory, FriendlyByteBuf buf) {
        int hotbarIndex = buf.readVarInt();
        List<GunAttachmentSlot> mountTypes = buf.readList(in -> in.readEnum(GunAttachmentSlot.class));
        return new GunAttachmentMenu(id, inventory, hotbarIndex, null, mountTypes);
    }

    public List<GunAttachmentSlot> mountTypes() {
        return mountTypes;
    }

    public int inventoryTop() {
        return Math.max(78, MOUNT_TOP + mountTypes.size() * MOUNT_STEP + 18);
    }

    public ItemStack gunStack() {
        return inventory.getItem(hotbarIndex);
    }

    public boolean isGunSlot(Slot slot) {
        return slot.index == gunSlotIndex;
    }

    @Override
    public boolean stillValid(Player player) {
        if (closed || player != inventory.player || !player.isAlive() || player.isSpectator()
                || inventory.selected != hotbarIndex) return false;
        ItemStack current = gunStack();
        return current.getCount() == 1 && player.getMainHandItem() == current
                && (boundGun == null || current == boundGun) && GunAttachments.slots(current).equals(mountTypes);
    }

    @Override
    public void clicked(int index, int button, ClickType type, Player player) {
        if (!stillValid(player)) {
            resetQuickCraft();
            return;
        }
        boolean hasSlot = index >= 0 && index < slots.size();
        if (type == ClickType.QUICK_CRAFT) {
            int header = getQuickcraftHeader(button);
            // The native drag start/end use the outside sentinel; adding a slot requires a real index.
            if (header == QUICKCRAFT_HEADER_CONTINUE ? !hasSlot : index != SLOT_CLICKED_OUTSIDE) {
                resetQuickCraft();
                return;
            }
        } else if (!hasSlot) {
            if (index != SLOT_CLICKED_OUTSIDE || type != ClickType.PICKUP) return;
        } else if (index == gunSlotIndex
                || (index < mountTypes.size() && type != ClickType.PICKUP && type != ClickType.QUICK_MOVE)
                || (type == ClickType.SWAP && (button == hotbarIndex
                        || (!Inventory.isHotbarSlot(button) && button != Inventory.SLOT_OFFHAND)))) {
            resetQuickCraft();
            return;
        }
        super.clicked(index, button, type, player);
    }

    @Override
    public boolean canDragTo(Slot slot) {
        return !isGunSlot(slot) && slot.index >= mountTypes.size();
    }

    @Override
    public boolean canTakeItemForPickAll(ItemStack stack, Slot slot) {
        return canDragTo(slot);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (!stillValid(player) || index < 0 || index >= slots.size() || index == gunSlotIndex) return ItemStack.EMPTY;
        Slot slot = getSlot(index);
        ItemStack source = slot.getItem();
        if (source.isEmpty() || !slot.mayPickup(player)) return ItemStack.EMPTY;
        ItemStack original = source.copy();
        if (slot instanceof MountSlot mount) {
            // Move a copy first. Leave the mount unchanged if no inventory slot accepts it.
            if (!moveToPlayer(source.copy(), mountTypes.size())) return ItemStack.EMPTY;
            mount.remove(1);
        } else {
            if (!quickMoveFromPlayer(index, source)) return ItemStack.EMPTY;
            if (source.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        }
        slot.onTake(player, original);
        return original;
    }

    private boolean quickMoveFromPlayer(int index, ItemStack stack) {
        boolean isAttachment = false;
        for (int i = 0; i < mountTypes.size(); ++i) {
            MountSlot mount = (MountSlot) getSlot(i);
            if (fitsMount(mount, stack)) {
                if (install(mount, stack)) return true;
                isAttachment = true;
            }
        }
        return !isAttachment && (index < hotbarStart ? moveToPlayer(stack, hotbarStart)
                : moveItemStackTo(stack, mountTypes.size(), hotbarStart, false));
    }

    private boolean fitsMount(MountSlot mount, ItemStack source) {
        ItemStack unit = source.getCount() > 1 ? source.copyWithCount(1) : source;
        return GunAttachments.fits(gunStack(), mount.type, unit);
    }

    private boolean moveToPlayer(ItemStack stack, int start) {
        // moveItemStackTo does not consult mayPlace when merging into an existing stack.
        boolean moved = moveItemStackTo(stack, start, gunSlotIndex, false);
        return moveItemStackTo(stack, gunSlotIndex + 1, slots.size(), false) || moved;
    }

    private static boolean requiresString(GunAttachmentSlot type, ItemStack candidate) {
        return type == GunAttachmentSlot.UNDERBARREL && candidate.is(WonderlandItems.SCALPEL.get());
    }

    private int bindingStringSlot() {
        for (int i = 0; i < Inventory.INVENTORY_SIZE; ++i) {
            if (inventory.getItem(i).is(Items.STRING)) return i;
        }
        return -1;
    }

    private boolean canInstall(MountSlot mount, ItemStack source) {
        return stillValid(inventory.player) && !source.isEmpty() && !mount.hasItem() && fitsMount(mount, source);
    }

    private boolean install(MountSlot mount, ItemStack source) {
        if (!canInstall(mount, source)) return false;
        int stringSlot = -1;
        if (requiresString(mount.type, source)) {
            stringSlot = bindingStringSlot();
            if (stringSlot == -1) return false;
        }
        ItemStack installed = source.copyWithCount(1);
        if (boundGun != null) GunAttachments.set(boundGun, mount.type, installed);
        else mount.set(installed); // Client prediction; only the server writes the gun's true NBT.
        source.shrink(1);
        if (stringSlot != -1) inventory.removeItem(stringSlot, 1);
        inventory.setChanged();
        return true;
    }

    @Override
    public void removed(Player player) {
        closed = true;
        // Vanilla returns only the cursor, never the mounts (which are already saved on the gun).
        super.removed(player);
    }

    private final class MountSlot extends Slot {
        private final GunAttachmentSlot type;

        MountSlot(SimpleContainer clientContents, int index, GunAttachmentSlot type) {
            super(clientContents, index, 68, MOUNT_TOP + index * MOUNT_STEP);
            this.type = type;
        }

        @Override
        public ItemStack getItem() {
            return boundGun != null ? GunAttachments.get(boundGun, type) : super.getItem();
        }

        @Override
        public void set(ItemStack stack) {
            // Vanilla slot sync fills the client mirror. Server mutations must pass through install/remove.
            if (boundGun == null) super.set(stack);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return canInstall(this, stack) && (!requiresString(type, stack) || bindingStringSlot() != -1);
        }

        @Override
        public boolean mayPickup(Player player) {
            return stillValid(player);
        }

        @Override
        public int getMaxStackSize() {
            return 1;
        }

        @Override
        public ItemStack safeInsert(ItemStack stack, int amount) {
            if (amount > 0) install(this, stack);
            return stack;
        }

        @Override
        public ItemStack remove(int amount) {
            if (amount <= 0 || !stillValid(inventory.player)) return ItemStack.EMPTY;
            ItemStack installed = getItem().copy();
            if (installed.isEmpty()) return ItemStack.EMPTY;
            if (boundGun != null) GunAttachments.set(boundGun, type, ItemStack.EMPTY);
            else set(ItemStack.EMPTY);
            inventory.setChanged();
            return installed;
        }
    }

    private static final class LockedGunSlot extends Slot {
        LockedGunSlot(Inventory inventory, int index, int x, int y) {
            super(inventory, index, x, y);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return false;
        }

        @Override
        public boolean mayPickup(Player player) {
            return false;
        }
    }
}
