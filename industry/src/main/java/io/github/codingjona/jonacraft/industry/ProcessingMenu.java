package io.github.codingjona.jonacraft.industry;

import io.github.codingjona.jonacraft.industry.logic.MachineStatus;
import io.github.codingjona.jonacraft.industry.logic.MillSlots;
import io.github.codingjona.jonacraft.industry.logic.MillState;
import io.github.codingjona.jonacraft.industry.logic.StatusFacts;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * Menu of every processing machine (hand mill, saw bench, screw press): input slot, take-only output and
 * by-product slots, for a machine that uses vessels (the press) a vessel slot where the others have their
 * crank button, the player inventory and the synced numbers ({@link MillSlots#DATA_COUNT}). Common code; the
 * screen lives in the client package. Slot positions are shared with the texture.
 */
public final class ProcessingMenu extends AbstractContainerMenu {
    public static final int INPUT_X = 44;
    public static final int OUTPUT_X = 116;
    public static final int EXTRA_X = 152;
    public static final int MILL_SLOT_Y = 26;
    /** Vessel slot of the press, in the place the other machines use for the crank button. */
    public static final int VESSEL_X = 44;
    public static final int VESSEL_Y = 48;
    /** Button id sent by the screen's crank button. */
    public static final int BUTTON_CRANK = 0;

    /** Menu slot index of the vessel slot when the machine has one (after input, output, by-product). */
    private static final int MENU_VESSEL = 3;

    private final int inventoryStart;
    private final int hotbarStart;
    private final int slotEnd;

    private final Machine machine;
    private final Container mill;
    private final ContainerData data;
    private final Runnable crank;

    /**
     * Client side: placeholder storage that the server fills through the normal menu sync. It answers
     * "may this go into the input" from the recipes the server synchronised, so clicks are not mispredicted.
     */
    public ProcessingMenu(Machine machine, int containerId, Inventory inventory) {
        this(machine, containerId, inventory, new SimpleContainer(MillSlots.SIZE) {
            @Override public boolean canPlaceItem(int slot, ItemStack stack) {
                if (slot == MillSlots.VESSEL) return machine.acceptsVessel(inventory.player.level(), stack);
                return slot == MillSlots.INPUT && machine.accepts(inventory.player.level(), stack);
            }
        }, new SimpleContainerData(MillSlots.DATA_COUNT), () -> { });
    }

    /** Server side: {@code mill} is the block entity's view of its state, {@code crank} one crank interaction. */
    public ProcessingMenu(Machine machine, int containerId, Inventory inventory, Container mill, ContainerData data,
                          Runnable crank) {
        super(machine.menuType(), containerId);
        this.machine = machine;
        checkContainerSize(mill, MillSlots.SIZE);
        checkContainerDataCount(data, MillSlots.DATA_COUNT);
        this.mill = mill;
        this.data = data;
        this.crank = crank;

        addSlot(new Slot(mill, MillSlots.INPUT, INPUT_X, MILL_SLOT_Y) {
            @Override public boolean mayPlace(ItemStack stack) { return container.canPlaceItem(MillSlots.INPUT, stack); }
            @Override public int getMaxStackSize() { return MillState.MAX_STACK; }
        });
        addSlot(new TakeOnlySlot(mill, MillSlots.OUTPUT, OUTPUT_X, MILL_SLOT_Y));
        addSlot(new TakeOnlySlot(mill, MillSlots.EXTRA, EXTRA_X, MILL_SLOT_Y));
        if (machine.usesVessels()) {
            addSlot(new Slot(mill, MillSlots.VESSEL, VESSEL_X, VESSEL_Y) {
                @Override public boolean mayPlace(ItemStack stack) { return container.canPlaceItem(MillSlots.VESSEL, stack); }
                @Override public int getMaxStackSize() { return MillState.MAX_STACK; }
            });
        }
        inventoryStart = slots.size();
        hotbarStart = inventoryStart + 27;
        slotEnd = hotbarStart + 9;
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 9; column++) {
                addSlot(new Slot(inventory, column + row * 9 + 9, 8 + column * 18, 84 + row * 18));
            }
        }
        for (int column = 0; column < 9; column++) {
            addSlot(new Slot(inventory, column, 8 + column * 18, 142));
        }
        addDataSlots(data);
    }

    private static final class TakeOnlySlot extends Slot {
        TakeOnlySlot(Container container, int slot, int x, int y) { super(container, slot, x, y); }
        @Override public boolean mayPlace(ItemStack stack) { return false; }
        @Override public int getMaxStackSize() { return MillState.MAX_STACK; }
    }

    public Machine machine() { return machine; }

    public int progress() { return data.get(MillSlots.DATA_PROGRESS); }
    public int workRequired() { return data.get(MillSlots.DATA_WORK); }
    public int rotation() { return data.get(MillSlots.DATA_ROTATION); }
    public int maxRotation() { return data.get(MillSlots.DATA_MAX_ROTATION); }
    /** Power arriving through shafts, in power units per tick; 0 when only cranked. */
    public int power() { return data.get(MillSlots.DATA_POWER); }
    /** Work steps per tick while shaft-driven; 0 when only cranked. */
    public int speed() { return data.get(MillSlots.DATA_SPEED); }
    /** Why the machine is (not) working, as decided on the server. */
    public MachineStatus status() { return MachineStatus.byIndex(data.get(MillSlots.DATA_STATUS)); }
    /** Power below which the machine does not turn; 0 for machines that take any power. */
    public int minPower() { return data.get(MillSlots.DATA_MIN_POWER); }
    /** The numbers behind the status text, as synced from the server. */
    public StatusFacts facts() {
        return new StatusFacts(data.get(MillSlots.DATA_FORCE), minPower(), data.get(MillSlots.DATA_SUPPLY),
                data.get(MillSlots.DATA_MACHINES), data.get(MillSlots.DATA_BELTS), data.get(MillSlots.DATA_HAVE),
                data.get(MillSlots.DATA_NEED_INPUT), data.get(MillSlots.DATA_BELT_COST), data.get(MillSlots.DATA_GEAR), power());
    }
    /** Whether the screen shows a vessel slot instead of the crank button. */
    public boolean hasVesselSlot() { return machine.usesVessels(); }

    @Override public boolean clickMenuButton(Player player, int id) {
        if (id != BUTTON_CRANK || !machine.crankable()) return false;
        crank.run();
        return true;
    }

    /**
     * Shift-click: mill slots go to the player inventory (hotbar first); a millable stack goes to the input
     * slot, a vessel to the vessel slot; anything else moves between main inventory and hotbar. The take-only
     * slots are never a target.
     */
    @Override public ItemStack quickMoveStack(Player player, int index) {
        if (index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack original = stack.copy();
        if (index < inventoryStart) {
            if (!moveItemStackTo(stack, inventoryStart, slotEnd, true)) return ItemStack.EMPTY;
        } else if (slots.get(MillSlots.INPUT).mayPlace(stack)) {
            if (!moveItemStackTo(stack, MillSlots.INPUT, MillSlots.INPUT + 1, false)) return ItemStack.EMPTY;
        } else if (hasVesselSlot() && slots.get(MENU_VESSEL).mayPlace(stack)) {
            if (!moveItemStackTo(stack, MENU_VESSEL, MENU_VESSEL + 1, false)) return ItemStack.EMPTY;
        } else if (index < hotbarStart) {
            if (!moveItemStackTo(stack, hotbarStart, slotEnd, false)) return ItemStack.EMPTY;
        } else if (!moveItemStackTo(stack, inventoryStart, hotbarStart, false)) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        if (stack.getCount() == original.getCount()) return ItemStack.EMPTY;
        slot.onTake(player, stack);
        return original;
    }

    @Override public boolean stillValid(Player player) { return mill.stillValid(player); }
}
