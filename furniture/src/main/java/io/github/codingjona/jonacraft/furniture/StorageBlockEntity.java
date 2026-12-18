package io.github.codingjona.jonacraft.furniture;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.network.chat.Component;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Inventory of a shelf unit (9 slots) or a chest of drawers (27 slots). The size comes from the block, never from
 * saved data: stacks saved for slots the block does not have are ignored on load.
 */
public class StorageBlockEntity extends BaseContainerBlockEntity {
    private final int rows;
    private NonNullList<ItemStack> items;

    public StorageBlockEntity(BlockPos pos, BlockState state) {
        super(JonaCraftFurniture.STORAGE, pos, state);
        this.rows = state.getBlock() instanceof StorageBlock storage ? storage.rows() : 1;
        this.items = NonNullList.withSize(rows * 9, ItemStack.EMPTY);
    }

    @Override
    public int getContainerSize() {
        return rows * 9;
    }

    @Override
    protected Component getDefaultName() {
        return Component.translatable(getBlockState().getBlock().getDescriptionId());
    }

    @Override
    protected NonNullList<ItemStack> getItems() {
        return items;
    }

    @Override
    protected void setItems(NonNullList<ItemStack> replacement) {
        NonNullList<ItemStack> sized = NonNullList.withSize(rows * 9, ItemStack.EMPTY);
        for (int i = 0; i < sized.size() && i < replacement.size(); i++) {
            sized.set(i, replacement.get(i));
        }
        this.items = sized;
    }

    @Override
    protected AbstractContainerMenu createMenu(int id, Inventory inventory) {
        return rows == 3
                ? ChestMenu.threeRows(id, inventory, this)
                : new ChestMenu(MenuType.GENERIC_9x1, id, inventory, this, 1);
    }

    /** Not saved: true until the first server tick after this block entity was created or loaded. */
    private boolean connectionCheckPending = true;

    /** Returns true exactly once per loaded block entity (see {@link ShelfUnitBlock#getTicker}). */
    boolean needsConnectionCheck() {
        boolean pending = connectionCheckPending;
        connectionCheckPending = false;
        return pending;
    }

    /** Shelf units show their contents, so their nine slots are sent to clients; chests of drawers send nothing. */
    public boolean showsContents() {
        return rows == 1;
    }

    @Override
    public void setChanged() {
        super.setChanged();
        // Called when a slot changes (menu clicks, hoppers), not every tick. The chunk holder sends at most one
        // block entity packet per position and tick.
        if (showsContents() && level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return showsContents() ? ClientboundBlockEntityDataPacket.create(this) : null;
    }

    /** Only the item list (empty slots included, so a cleared shelf clears on the client too). */
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        if (showsContents()) {
            ContainerHelper.saveAllItems(tag, items, true, registries);
        }
        return tag;
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        this.items = NonNullList.withSize(rows * 9, ItemStack.EMPTY);
        ContainerHelper.loadAllItems(tag, items, registries);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ContainerHelper.saveAllItems(tag, items, registries);
    }
}
