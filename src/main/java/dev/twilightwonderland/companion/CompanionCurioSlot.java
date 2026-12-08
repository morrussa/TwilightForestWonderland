package dev.twilightwonderland.companion;

import dev.twilightwonderland.item.WonderlandItems;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.NonNullList;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.items.SlotItemHandler;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler;

import javax.annotation.Nonnull;

/**
 * Curios slot bound to the White Rabbit companion (inspired by TouhouLittleMaid's MaidCurioSlot).
 * Displays the authentic Curios slot icon and persists changes straight into the owner's Soul-Vessel record.
 */
public final class CompanionCurioSlot extends SlotItemHandler {
    private final String identifier;
    private final WonderlandCompanion companion;
    private final SlotContext slotContext;

    public CompanionCurioSlot(
            WonderlandCompanion companion,
            IDynamicStackHandler handler,
            int index,
            String identifier,
            int xPosition,
            int yPosition,
            NonNullList<Boolean> renders) {
        super(handler, index, xPosition, yPosition);
        this.identifier = identifier;
        this.companion = companion;
        boolean visible = index >= 0 && index < renders.size() ? renders.get(index) : true;
        this.slotContext = new SlotContext(identifier, companion, index, false, visible);
        CuriosApi.getSlot(identifier, companion.level())
                .ifPresent(slotType -> this.setBackground(InventoryMenu.BLOCK_ATLAS, slotType.getIcon()));
    }

    public String identifier() {
        return identifier;
    }

    @OnlyIn(Dist.CLIENT)
    public String slotDisplayName() {
        String key = "curios.identifier." + this.identifier;
        if (I18n.exists(key)) {
            return I18n.get(key);
        }
        if (this.identifier.isEmpty()) return "";
        return Character.toUpperCase(this.identifier.charAt(0)) + this.identifier.substring(1).toLowerCase();
    }

    @Override
    public boolean mayPlace(@Nonnull ItemStack stack) {
        if (stack.isEmpty() || stack.is(WonderlandItems.RABBIT_CHARM.get())) {
            return false;
        }
        return super.mayPlace(stack);
    }

    @Override
    public void set(@Nonnull ItemStack stack) {
        ItemStack previous = this.getItem();
        boolean wasBothEmpty = previous.isEmpty() && stack.isEmpty();
        super.set(stack);

        if (!wasBothEmpty && !ItemStack.matches(previous, stack) && companion.tickCount > 0) {
            CuriosApi.getCurio(stack).ifPresent(curio -> curio.onEquipFromUse(this.slotContext));
        }
        persistToVessel();
    }

    @Override
    public void setChanged() {
        super.setChanged();
        persistToVessel();
    }

    @Override
    public boolean allowModification(@Nonnull Player player) {
        return companion.belongsTo(player);
    }

    private void persistToVessel() {
        if (!companion.level().isClientSide()) {
            ServerPlayer owner = companion.resolveOwner();
            if (owner != null) {
                companion.saveCuriosToRecord(CompanionVessel.record(owner));
                CompanionVessel.commitChanges(owner);
            }
        }
    }
}
