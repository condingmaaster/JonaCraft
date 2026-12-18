package io.github.codingjona.jonacraft.furniture;

import io.github.codingjona.jonacraft.furniture.logic.ShelfGroups;
import java.util.List;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * A view over the nine slots of each shelf in a window, like vanilla's double chest view generalised to up to six
 * members. It holds no items itself: every slot reads and writes its member, so a member keeps its own contents
 * when it is broken. The view is only valid while every member is still the block entity at its position, so a
 * screen closes (and refuses clicks) as soon as one member is removed.
 */
public final class ShelfGroupContainer implements Container {
    private final StorageBlockEntity[] members;

    public ShelfGroupContainer(List<StorageBlockEntity> members) {
        this.members = members.toArray(StorageBlockEntity[]::new);
    }

    public int members() {
        return members.length;
    }

    @Override
    public int getContainerSize() {
        return members.length * ShelfGroups.SLOTS_PER_SHELF;
    }

    @Override
    public boolean isEmpty() {
        for (StorageBlockEntity member : members) {
            if (!member.isEmpty()) {
                return false;
            }
        }
        return true;
    }

    private StorageBlockEntity owner(int slot) {
        return members[ShelfGroups.member(slot)];
    }

    @Override
    public ItemStack getItem(int slot) {
        return owner(slot).getItem(ShelfGroups.local(slot));
    }

    @Override
    public ItemStack removeItem(int slot, int amount) {
        return owner(slot).removeItem(ShelfGroups.local(slot), amount);
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        return owner(slot).removeItemNoUpdate(ShelfGroups.local(slot));
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        owner(slot).setItem(ShelfGroups.local(slot), stack);
    }

    @Override
    public int getMaxStackSize() {
        return members[0].getMaxStackSize();
    }

    @Override
    public void setChanged() {
        for (StorageBlockEntity member : members) {
            member.setChanged();
        }
    }

    @Override
    public boolean stillValid(Player player) {
        for (StorageBlockEntity member : members) {
            if (member.isRemoved() || !member.stillValid(player)) {
                return false;
            }
        }
        return true;
    }

    @Override
    public void startOpen(Player player) {
        for (StorageBlockEntity member : members) {
            member.startOpen(player);
        }
    }

    @Override
    public void stopOpen(Player player) {
        for (StorageBlockEntity member : members) {
            member.stopOpen(player);
        }
    }

    @Override
    public void clearContent() {
        for (StorageBlockEntity member : members) {
            member.clearContent();
        }
    }
}
