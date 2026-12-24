package dev.twilightwonderland.decor;

import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Three single-item tiers or a small quantity of tea. No per-frame or per-tick server scan. */
public final class TeaSetting extends BlockEntity {
    private final NonNullList<ItemStack> tiers = NonNullList.withSize(3, ItemStack.EMPTY);
    private int servings;
    private String cupName;

    public TeaSetting(BlockPos pos, BlockState state) {
        super(WonderlandDecorContent.TEA_SETTING.get(), pos, state);
    }

    public ItemStack tier(int i) { return tiers.get(i); }
    public int servings() { return servings; }
    public void fill(int amount) { servings = amount; sync(); }

    public boolean offer(ItemStack food) {
        for (int i = 0; i < tiers.size(); i++) if (tiers.get(i).isEmpty()) {
            tiers.set(i, food.copyWithCount(1));
            sync();
            return true;
        }
        return false;
    }

    public ItemStack take() {
        for (int i = tiers.size() - 1; i >= 0; i--) if (!tiers.get(i).isEmpty()) {
            ItemStack item = tiers.set(i, ItemStack.EMPTY);
            sync();
            return item;
        }
        return ItemStack.EMPTY;
    }

    void dropContents() {
        if (level != null && !level.isClientSide) {
            Containers.dropContents(level, worldPosition, tiers);
            tiers.clear();
        }
    }

    void rememberName(ItemStack stack) {
        if (stack.hasCustomHoverName()) {
            cupName = net.minecraft.network.chat.Component.Serializer.toJson(stack.getHoverName());
            setChanged();
        }
    }

    ItemStack cup() {
        var item = new ItemStack(getBlockState().getBlock());
        if (cupName != null) item.setHoverName(net.minecraft.network.chat.Component.Serializer.fromJson(cupName));
        return item;
    }

    private void sync() {
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    @Override public void load(CompoundTag tag) {
        super.load(tag);
        servings = Math.max(0, Math.min(4, tag.getInt("Servings")));
        tiers.clear();
        ContainerHelper.loadAllItems(tag, tiers);
        cupName = tag.contains("CustomName") ? tag.getString("CustomName") : null;
    }

    @Override protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        ContainerHelper.saveAllItems(tag, tiers, false);
        // An empty update tag can be omitted by the block entity packet. Send zero too,
        // so drinking the last cup or taking the last snack clears the client display.
        tag.putInt("Servings", servings);
        if (cupName != null) tag.putString("CustomName", cupName);
    }

    @Override public CompoundTag getUpdateTag() { return saveWithoutMetadata(); }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
