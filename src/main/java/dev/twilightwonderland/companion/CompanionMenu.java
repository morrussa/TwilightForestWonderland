package dev.twilightwonderland.companion;

import com.mojang.datafixers.util.Pair;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.lake.PastWatchItem;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.type.capability.ICuriosItemHandler;
import top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler;
import top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler;

import javax.annotation.Nullable;

/**
 * TouhouLittleMaid-inspired multi-tab container menu for the White Rabbit companion:
 * - Equipment strip (4 armor + mainhand + offhand, configurable)
 * - Tab 0: 27-slot backpack (configurable)
 * - Tab 1: Paginated player-identical Curios slots (36/page, configurable)
 * - Tab 2: Tactics & Calibration panel
 */
public final class CompanionMenu extends AbstractContainerMenu {
    public static final int TAB_BACKPACK = 0;
    public static final int TAB_CURIOS = 1;
    public static final int TAB_TACTICS = 2;

    public static final int CURIOS_PER_PAGE = 36;
    private static final int PLAYER_INV_END = 36;

    private static final ResourceLocation EMPTY_MAINHAND_ICON = new ResourceLocation("item/empty_slot_sword");
    private static final ResourceLocation[] EMPTY_ARMOR_ICONS = {
            InventoryMenu.EMPTY_ARMOR_SLOT_HELMET,
            InventoryMenu.EMPTY_ARMOR_SLOT_CHESTPLATE,
            InventoryMenu.EMPTY_ARMOR_SLOT_LEGGINGS,
            InventoryMenu.EMPTY_ARMOR_SLOT_BOOTS
    };

    @Nullable
    private final WonderlandCompanion companion;
    private final int entityId;
    private final int tab;
    private final int curiosPage;
    private final boolean backpackEnabled;
    private final boolean curiosEnabled;
    private final boolean equipmentEnabled;
    private final int watchThreshold;
    private final boolean watchUnlocked;

    private final int equipStartIndex;
    private final int equipEndIndex;
    private final int tabStartIndex;
    private final int tabEndIndex;
    private int totalCuriosSlots;
    private int totalCuriosPages = 1;
    private int curiosSlotsOnPage;

    public static int defaultTab() {
        if (WonderlandConfig.COMPANION_BACKPACK_ENABLED.get()) return TAB_BACKPACK;
        if (WonderlandConfig.COMPANION_CURIOS_ENABLED.get()) return TAB_CURIOS;
        return TAB_TACTICS;
    }

    public static CompanionMenu fromNetwork(int containerId, Inventory inv, FriendlyByteBuf buf) {
        int entityId = buf.readVarInt();
        int tab = buf.readByte();
        int curiosPage = buf.readVarInt();
        int flags = buf.readByte();
        int watchThreshold = buf.readVarInt();
        boolean watchUnlocked = buf.readBoolean();
        Entity entity = inv.player.level().getEntity(entityId);
        WonderlandCompanion companion = entity instanceof WonderlandCompanion c ? c : null;
        return new CompanionMenu(containerId, inv, companion, entityId, tab, curiosPage, flags, watchThreshold, watchUnlocked);
    }

    public CompanionMenu(
            int containerId,
            Inventory playerInv,
            WonderlandCompanion companion,
            int tab,
            int curiosPage,
            int flags,
            int watchThreshold,
            boolean watchUnlocked) {
        this(containerId, playerInv, companion, companion.getId(), tab, curiosPage, flags, watchThreshold, watchUnlocked);
    }

    private CompanionMenu(
            int containerId,
            Inventory playerInv,
            @Nullable WonderlandCompanion companion,
            int entityId,
            int tab,
            int curiosPage,
            int flags,
            int watchThreshold,
            boolean watchUnlocked) {
        super(CompanionMenus.COMPANION_MENU.get(), containerId);
        this.companion = companion;
        this.entityId = entityId;
        this.backpackEnabled = (flags & 1) != 0;
        this.curiosEnabled = (flags & 2) != 0;
        this.equipmentEnabled = (flags & 4) != 0;
        this.tab = CompanionMenus.sanitizeTab(tab, backpackEnabled, curiosEnabled);
        this.watchThreshold = watchThreshold;
        this.watchUnlocked = watchUnlocked;

        if (companion != null && curiosEnabled) {
            this.totalCuriosSlots = CuriosApi.getCuriosInventory(companion)
                    .map(ICuriosItemHandler::getVisibleSlots).orElse(0);
            this.totalCuriosPages = Math.max(1, (this.totalCuriosSlots + CURIOS_PER_PAGE - 1) / CURIOS_PER_PAGE);
        }
        this.curiosPage = Math.max(0, Math.min(curiosPage, this.totalCuriosPages - 1));

        // 0..35: Player Inventory + Hotbar
        addPlayerInventory(playerInv);

        // Equipment slots (4 armor + 2 hands)
        this.equipStartIndex = this.slots.size();
        if (companion != null && equipmentEnabled) {
            addCompanionEquipmentSlots(companion);
        }
        this.equipEndIndex = this.slots.size();

        // Tab-specific slots
        this.tabStartIndex = this.slots.size();
        if (companion != null) {
            if (this.tab == TAB_BACKPACK && backpackEnabled) {
                Container satchel = playerInv.player instanceof ServerPlayer sp
                        ? CompanionVessel.satchel(sp)
                        : new SimpleContainer(CompanionRecord.SATCHEL_SLOTS);
                for (int row = 0; row < 3; row++) {
                    for (int col = 0; col < 9; col++) {
                        int idx = row * 9 + col;
                        addSlot(new Slot(satchel, idx, 89 + col * 18, 46 + row * 18) {
                            @Override
                            public boolean mayPlace(ItemStack stack) {
                                return !PastWatchItem.isPastRelic(stack);
                            }
                        });
                    }
                }
            } else if (this.tab == TAB_CURIOS && curiosEnabled) {
                CuriosApi.getCuriosInventory(companion).ifPresent(handler -> addCuriosSlots(companion, handler));
            }
        }
        this.tabEndIndex = this.slots.size();
    }

    private void addPlayerInventory(Inventory inv) {
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(inv, col + row * 9 + 9, 89 + col * 18, 144 + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(inv, col, 89 + col * 18, 202));
        }
    }

    private void addCompanionEquipmentSlots(WonderlandCompanion companion) {
        Container equipBacking = new EquipmentBackingContainer(companion);
        for (int i = 0; i < 4; i++) {
            final EquipmentSlot eqSlot = CompanionRecord.EQUIPMENT_ORDER[i];
            final ResourceLocation emptyIcon = EMPTY_ARMOR_ICONS[i];
            addSlot(new Slot(equipBacking, i, 89 + i * 18, 19) {
                @Override
                public int getMaxStackSize() {
                    return 1;
                }

                @Override
                public boolean mayPlace(ItemStack stack) {
                    return stack.canEquip(eqSlot, companion);
                }

                @Override
                public boolean mayPickup(Player player) {
                    ItemStack cur = getItem();
                    return cur.isEmpty() || player.isCreative() || !EnchantmentHelper.hasBindingCurse(cur);
                }

                @Override
                @OnlyIn(Dist.CLIENT)
                public Pair<ResourceLocation, ResourceLocation> getNoItemIcon() {
                    return Pair.of(InventoryMenu.BLOCK_ATLAS, emptyIcon);
                }
            });
        }
        // Mainhand (index 4)
        addSlot(new Slot(equipBacking, 4, 167, 19) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return !PastWatchItem.isPastRelic(stack);
            }

            @Override
            @OnlyIn(Dist.CLIENT)
            public Pair<ResourceLocation, ResourceLocation> getNoItemIcon() {
                return Pair.of(InventoryMenu.BLOCK_ATLAS, EMPTY_MAINHAND_ICON);
            }
        });
        // Offhand (index 5)
        addSlot(new Slot(equipBacking, 5, 185, 19) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return !PastWatchItem.isPastRelic(stack);
            }

            @Override
            @OnlyIn(Dist.CLIENT)
            public Pair<ResourceLocation, ResourceLocation> getNoItemIcon() {
                return Pair.of(InventoryMenu.BLOCK_ATLAS, InventoryMenu.EMPTY_ARMOR_SLOT_SHIELD);
            }
        });
    }

    private void addCuriosSlots(WonderlandCompanion companion, ICuriosItemHandler curios) {
        int start = curiosPage * CURIOS_PER_PAGE;
        int end = start + CURIOS_PER_PAGE;
        int cursor = 0;
        int added = 0;

        for (var entry : curios.getCurios().entrySet()) {
            ICurioStacksHandler handler = entry.getValue();
            if (!handler.isVisible()) continue;
            IDynamicStackHandler stacks = handler.getStacks();
            int count = stacks.getSlots();
            if (cursor + count <= start) {
                cursor += count;
                continue;
            }
            if (cursor >= end) break;

            String identifier = entry.getKey();
            for (int i = 0; i < count && cursor < end; i++, cursor++) {
                if (cursor >= start) {
                    int displayIdx = cursor - start;
                    int x = 89 + (displayIdx % 9) * 18;
                    int y = 46 + (displayIdx / 9) * 18;
                    addSlot(new CompanionCurioSlot(companion, stacks, i, identifier, x, y, handler.getRenders()));
                    added++;
                }
            }
        }
        this.curiosSlotsOnPage = added;
    }

    @Nullable
    public WonderlandCompanion companion() { return companion; }
    public int entityId() { return entityId; }
    public int tab() { return tab; }
    public int curiosPage() { return curiosPage; }
    public int totalCuriosSlots() { return totalCuriosSlots; }
    public int totalCuriosPages() { return totalCuriosPages; }
    public int curiosSlotsOnPage() { return curiosSlotsOnPage; }
    public boolean backpackEnabled() { return backpackEnabled; }
    public boolean curiosEnabled() { return curiosEnabled; }
    public boolean equipmentEnabled() { return equipmentEnabled; }
    public int watchThreshold() { return watchThreshold; }
    public boolean watchUnlocked() { return watchUnlocked; }

    @Override
    public boolean stillValid(Player player) {
        return companion != null && companion.isAlive()
                && companion.belongsTo(player)
                && companion.distanceToSqr(player) <= 100.0;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (index < 0 || index >= this.slots.size()) return ItemStack.EMPTY;
        Slot slot = this.slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();

        if (index < PLAYER_INV_END) {
            boolean moved = false;
            if (tab == TAB_CURIOS && tabEndIndex > tabStartIndex) {
                moved = moveItemStackTo(stack, tabStartIndex, tabEndIndex, false);
            }
            if (!moved && equipEndIndex > equipStartIndex) {
                // Try armor slots first (first 4 slots of equipment)
                int armorEnd = Math.min(equipStartIndex + 4, equipEndIndex);
                moved = moveItemStackTo(stack, equipStartIndex, armorEnd, false);
            }
            if (!moved && tab == TAB_BACKPACK && tabEndIndex > tabStartIndex) {
                moved = moveItemStackTo(stack, tabStartIndex, tabEndIndex, false);
            }
            if (!moved && equipEndIndex > equipStartIndex + 4) {
                moved = moveItemStackTo(stack, equipStartIndex + 4, equipEndIndex, false);
            }
            if (!moved) return ItemStack.EMPTY;
        } else {
            if (!moveItemStackTo(stack, 0, PLAYER_INV_END, true)) {
                return ItemStack.EMPTY;
            }
        }

        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        if (stack.getCount() == copy.getCount()) {
            return ItemStack.EMPTY;
        }
        slot.onTake(player, stack);
        return copy;
    }

    private static final class EquipmentBackingContainer implements Container {
        private final WonderlandCompanion companion;

        EquipmentBackingContainer(WonderlandCompanion companion) {
            this.companion = companion;
        }

        @Override public int getContainerSize() { return CompanionRecord.EQUIPMENT_SLOTS; }

        @Override
        public boolean isEmpty() {
            for (EquipmentSlot slot : CompanionRecord.EQUIPMENT_ORDER) {
                if (!companion.getItemBySlot(slot).isEmpty()) return false;
            }
            return true;
        }

        @Override
        public ItemStack getItem(int index) {
            if (index < 0 || index >= CompanionRecord.EQUIPMENT_ORDER.length) return ItemStack.EMPTY;
            return companion.getItemBySlot(CompanionRecord.EQUIPMENT_ORDER[index]);
        }

        @Override
        public ItemStack removeItem(int index, int count) {
            ItemStack cur = getItem(index);
            if (cur.isEmpty()) return ItemStack.EMPTY;
            ItemStack split = cur.split(count);
            if (cur.isEmpty()) {
                setItem(index, ItemStack.EMPTY);
            } else {
                setChanged();
            }
            return split;
        }

        @Override
        public ItemStack removeItemNoUpdate(int index) {
            ItemStack cur = getItem(index);
            if (cur.isEmpty()) return ItemStack.EMPTY;
            companion.setItemSlot(CompanionRecord.EQUIPMENT_ORDER[index], ItemStack.EMPTY);
            return cur;
        }

        @Override
        public void setItem(int index, ItemStack stack) {
            if (index < 0 || index >= CompanionRecord.EQUIPMENT_ORDER.length) return;
            companion.setItemSlot(CompanionRecord.EQUIPMENT_ORDER[index], stack);
            setChanged();
        }

        @Override
        public void setChanged() {
            if (!companion.level().isClientSide()) {
                ServerPlayer owner = companion.resolveOwner();
                if (owner != null) {
                    companion.saveEquipmentToRecord(CompanionVessel.record(owner));
                    CompanionVessel.commitChanges(owner);
                }
            }
        }

        @Override
        public boolean stillValid(Player player) {
            return companion.isAlive() && companion.belongsTo(player);
        }

        @Override
        public void clearContent() {
            for (EquipmentSlot slot : CompanionRecord.EQUIPMENT_ORDER) {
                companion.setItemSlot(slot, ItemStack.EMPTY);
            }
            setChanged();
        }
    }
}
