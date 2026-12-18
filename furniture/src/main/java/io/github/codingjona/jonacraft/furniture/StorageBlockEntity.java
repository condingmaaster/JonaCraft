package io.github.codingjona.jonacraft.furniture;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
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
