package io.github.codingjona.jonacraft.industry;

import io.github.codingjona.jonacraft.industry.logic.TransportRules;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.Container;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.WorldlyContainerHolder;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * One-item moves between a block and its neighbour, for the chute and the belt. Server thread only.
 *
 * <p>Every move is planned first ({@code simulate = true} answers without changing anything) and then
 * committed in the same tick; the caller removes the item from its own inventory only after the target
 * has committed, so an item is in exactly one inventory at any time. Only the one target position is
 * read: no entity search, no chunk loading (a target in an unloaded chunk counts as missing).
 */
public final class ItemTransfer {
    /** Blocks of this mod that take single items with exact capacity rules (belts, chutes, machines). */
    public interface Receiver {
        /**
         * Takes one item (count 1) arriving through {@code face} of this block; with {@code simulate} only
         * answers whether it would. Never takes part of it, never drops anything.
         */
        boolean receive(ItemStack one, Direction face, boolean simulate);
    }

    /** Offers one item to the block at {@code target}, entering through its {@code face}. */
    public static boolean insert(Level level, BlockPos target, Direction face, ItemStack one, boolean simulate) {
        if (one.isEmpty() || !level.isLoaded(target)) return false;
        BlockEntity entity = level.getBlockEntity(target);
        if (entity instanceof Receiver receiver) return receiver.receive(one, face, simulate);
        Container container = containerAt(level, target);
        if (container == null) return false;
        ContainerView view = new ContainerView(container, face, one, true);
        int index = TransportRules.insertSlot(view);
        if (index < 0) return false;
        int slot = view.slot(index);
        if (simulate) return true;
        ItemStack present = container.getItem(slot);
        if (present.isEmpty()) {
            container.setItem(slot, one.copyWithCount(1));
        } else {
            ItemStack grown = present.copyWithCount(present.getCount() + 1);
            container.setItem(slot, grown);
        }
        container.setChanged();
        return true;
    }

    /**
     * Takes one item out of the block at {@code source} through its {@code face} (vanilla hopper rules:
     * the container's face slots and its take check). Returns the item, or empty; with {@code simulate}
     * the container is not changed. Blocks of this mod that move items themselves give nothing.
     */
    public static ItemStack extract(Level level, BlockPos source, Direction face, boolean simulate) {
        return extract(level, source, face, simulate, one -> true);
    }

    /**
     * As {@link #extract(Level, BlockPos, Direction, boolean)}, but only an item {@code wanted} says yes to
     * (asked with one item of the slot): the first such slot, not simply the first one.
     */
    public static ItemStack extract(Level level, BlockPos source, Direction face, boolean simulate,
                                    java.util.function.Predicate<ItemStack> wanted) {
        if (!level.isLoaded(source)) return ItemStack.EMPTY;
        BlockEntity entity = level.getBlockEntity(source);
        if (entity instanceof ChuteBlockEntity || entity instanceof BeltBlockEntity) return ItemStack.EMPTY;
        Container container = containerAt(level, source);
        if (container == null) return ItemStack.EMPTY;
        ContainerView view = new ContainerView(container, face, ItemStack.EMPTY, false);
        int index = TransportRules.extractSlot(view, i -> wanted.test(container.getItem(view.slot(i)).copyWithCount(1)));
        if (index < 0) return ItemStack.EMPTY;
        int slot = view.slot(index);
        if (simulate) return container.getItem(slot).copyWithCount(1);
        ItemStack taken = container.removeItem(slot, 1);
        if (!taken.isEmpty()) container.setChanged();
        return taken;
    }

    /** The container at a position: double chests as one, composter-style holders, block entity containers. */
    public static Container containerAt(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof WorldlyContainerHolder holder) return holder.getContainer(state, level, pos);
        if (!state.hasBlockEntity()) return null;
        if (state.getBlock() instanceof ChestBlock chest) return ChestBlock.getContainer(chest, state, level, pos, true);
        return level.getBlockEntity(pos) instanceof Container container ? container : null;
    }

    /** {@link TransportRules.SlotView} over a vanilla container for one item through one face. */
    private static final class ContainerView implements TransportRules.SlotView {
        private final Container container;
        private final WorldlyContainer worldly;
        private final Direction face;
        private final ItemStack moving;
        private final int[] slots;
        private final boolean inserting;

        ContainerView(Container container, Direction face, ItemStack moving, boolean inserting) {
            this.container = container;
            this.worldly = container instanceof WorldlyContainer w ? w : null;
            this.face = face;
            this.moving = moving;
            this.inserting = inserting;
            if (worldly != null) {
                slots = worldly.getSlotsForFace(face);
            } else {
                slots = new int[container.getContainerSize()];
                for (int i = 0; i < slots.length; i++) slots[i] = i;
            }
        }

        @Override public int size() { return slots.length; }

        /** The container slot behind a view index. */
        int slot(int index) { return slots[index]; }

        @Override public boolean allowed(int index) {
            int slot = slots[index];
            if (slot < 0 || slot >= container.getContainerSize()) return false;
            if (inserting) {
                return container.canPlaceItem(slot, moving)
                        && (worldly == null || worldly.canPlaceItemThroughFace(slot, moving, face));
            }
            ItemStack present = container.getItem(slot);
            return !present.isEmpty() && (worldly == null || worldly.canTakeItemThroughFace(slot, present, face));
        }

        @Override public boolean empty(int index) { return container.getItem(slots[index]).isEmpty(); }

        @Override public boolean same(int index) {
            return ItemStack.isSameItemSameComponents(container.getItem(slots[index]), moving);
        }

        @Override public int count(int index) { return container.getItem(slots[index]).getCount(); }

        @Override public int limit(int index) {
            ItemStack reference = inserting ? moving : container.getItem(slots[index]);
            return reference.isEmpty() ? 0 : container.getMaxStackSize(reference);
        }
    }

    private ItemTransfer() {}
}
