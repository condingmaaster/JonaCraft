package io.github.codingjona.jonacraft.industry;

import io.github.codingjona.jonacraft.industry.logic.IndustryIds;
import io.github.codingjona.jonacraft.industry.logic.TransportRules;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The one item a chute holds and when it may move next. Server side only; nothing is synced (the item
 * inside the funnel is not drawn).
 *
 * <p>Work per tick: one comparison while it waits. When it is due it reads exactly one position: the
 * target below to push its item, or (empty) the block above to take one item. With nothing to do it sleeps
 * {@link TransportRules#CHUTE_IDLE} ticks, or until a neighbour changes, an item arrives or a dropped item
 * lands in it. One move per {@link TransportRules#CHUTE_INTERVAL} ticks at most.
 *
 * <p>As a container for vanilla hoppers and droppers it has one slot that takes one item while empty, from
 * any side but the bottom; nothing can be pulled out of it (it lets its item fall by itself). Not a
 * redstone component: no comparator output.
 */
public final class ChuteBlockEntity extends BlockEntity implements WorldlyContainer, ItemTransfer.Receiver {
    private static final String ITEM_KEY = "Item";
    private static final int[] SLOTS = {0};
    private static final int[] NO_SLOTS = {};

    private ItemStack held = ItemStack.EMPTY;
    /** Game tick of the next attempt; 0 = as soon as possible. Not saved: a loaded chute looks at once. */
    private long next;
    private long lastMove = Long.MIN_VALUE / 2;

    public ChuteBlockEntity(BlockPos pos, BlockState state) {
        super(JonaCraftIndustry.CHUTE_ENTITY, pos, state);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, ChuteBlockEntity chute) {
        long now = level.getGameTime();
        if (now < chute.next) return;
        if (!IndustryConfig.features().enabled(IndustryIds.FEATURE_CHUTE)) {
            chute.next = now + TransportRules.CHUTE_IDLE;
            return;
        }
        if (!chute.held.isEmpty()) {
            if (!chute.push(level, pos, state)) {
                chute.next = now + TransportRules.CHUTE_RETRY;
                return;
            }
            chute.moved(now);
            if (!chute.held.isEmpty()) return;   // something put in more than one item: one per interval
        }
        // Empty now: take the next item from above, which then waits one interval before it falls on.
        // Only an item the target below would take right now: a container with mixed items never gives the chute
        // one that its target refuses (a full input slot, say), which would block everything behind it.
        BlockPos below = target(pos, state);
        ItemStack taken = ItemTransfer.extract(level, pos.above(), Direction.DOWN, false,
                one -> ItemTransfer.insert(level, below, Direction.UP, one, true));
        if (!taken.isEmpty()) {
            chute.held = taken;
            chute.moved(now);
            chute.setChanged();
        } else if (chute.next <= now) {
            chute.next = now + TransportRules.CHUTE_IDLE;
        }
    }

    /** Where the item goes: below, or one down and one towards the spout. */
    public static BlockPos target(BlockPos pos, BlockState state) {
        Direction facing = state.hasProperty(ChuteBlock.FACING) ? state.getValue(ChuteBlock.FACING) : Direction.DOWN;
        int[] offset = TransportRules.chuteTarget(facing.getStepX(), facing.getStepZ());
        return pos.offset(offset[0], offset[1], offset[2]);
    }

    private boolean push(Level level, BlockPos pos, BlockState state) {
        BlockPos target = target(pos, state);
        ItemStack one = held.copyWithCount(1);
        // The item falls in from above: it enters the target through its top face.
        if (!ItemTransfer.insert(level, target, Direction.UP, one, true)) return false;
        if (!ItemTransfer.insert(level, target, Direction.UP, one, false)) return false;
        held.shrink(1);
        if (held.isEmpty()) held = ItemStack.EMPTY;
        setChanged();
        // One drop sound where the item leaves a run of chutes, not at every chute it passes.
        if (!(level.getBlockEntity(target) instanceof ChuteBlockEntity)) {
            level.playSound(null, pos, JonaCraftIndustry.CHUTE_SOUND, SoundSource.BLOCKS, 0.35f,
                    0.92f + level.random.nextFloat() * 0.16f);
        }
        return true;
    }

    private void moved(long now) {
        lastMove = now;
        next = now + TransportRules.CHUTE_INTERVAL;
    }

    /** A neighbour changed: look again soon, but never sooner than one interval after the last move. */
    void wake() {
        if (level == null) return;
        long now = level.getGameTime();
        next = Math.max(lastMove + TransportRules.CHUTE_INTERVAL, Math.min(next, now + 1));
    }

    /** Takes one item from a dropped item resting in the basin. */
    void catchItem(ItemEntity entity) {
        if (level == null || !held.isEmpty() || entity.isRemoved()
                || !IndustryConfig.features().enabled(IndustryIds.FEATURE_CHUTE)) return;
        long now = level.getGameTime();
        if (now < lastMove + TransportRules.CHUTE_INTERVAL) return;
        ItemStack stack = entity.getItem();
        if (stack.isEmpty()) return;
        held = stack.copyWithCount(1);
        ItemStack rest = stack.copyWithCount(stack.getCount() - 1);
        if (rest.isEmpty()) entity.discard();
        else entity.setItem(rest);
        moved(now);
        setChanged();
    }

    /** Empties the chute (when it is broken); returns what it held. */
    ItemStack takeAll() {
        ItemStack out = held;
        held = ItemStack.EMPTY;
        return out;
    }

    public ItemStack held() { return held; }

    // ----- Receiver: from another chute or a belt -----

    @Override public boolean receive(ItemStack one, Direction face, boolean simulate) {
        if (one.isEmpty() || !held.isEmpty() || face == Direction.DOWN
                || !IndustryConfig.features().enabled(IndustryIds.FEATURE_CHUTE)) return false;
        if (simulate) return true;
        held = one.copyWithCount(1);
        if (level != null) moved(level.getGameTime());
        setChanged();
        return true;
    }

    // ----- WorldlyContainer: vanilla hoppers and droppers may drop one item in -----

    @Override public int[] getSlotsForFace(Direction side) { return side == Direction.DOWN ? NO_SLOTS : SLOTS; }
    @Override public boolean canPlaceItemThroughFace(int slot, ItemStack stack, Direction side) {
        return side != Direction.DOWN && canPlaceItem(slot, stack);
    }
    @Override public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction side) { return false; }
    @Override public boolean canPlaceItem(int slot, ItemStack stack) {
        return slot == 0 && held.isEmpty() && IndustryConfig.features().enabled(IndustryIds.FEATURE_CHUTE);
    }
    @Override public int getContainerSize() { return 1; }
    @Override public int getMaxStackSize() { return 1; }
    @Override public boolean isEmpty() { return held.isEmpty(); }
    @Override public ItemStack getItem(int slot) { return slot == 0 ? held : ItemStack.EMPTY; }
    @Override public ItemStack removeItem(int slot, int amount) {
        if (slot != 0 || amount <= 0 || held.isEmpty()) return ItemStack.EMPTY;
        ItemStack taken = held.split(amount);
        if (held.isEmpty()) held = ItemStack.EMPTY;
        setChanged();
        return taken;
    }
    @Override public ItemStack removeItemNoUpdate(int slot) {
        if (slot != 0) return ItemStack.EMPTY;
        ItemStack out = held;
        held = ItemStack.EMPTY;
        return out;
    }
    /** Stores whatever a caller puts in (all of it, never voided); the chute lets it fall one item at a time. */
    @Override public void setItem(int slot, ItemStack stack) {
        if (slot != 0) return;
        held = stack.isEmpty() ? ItemStack.EMPTY : stack;
        if (level != null && !held.isEmpty()) moved(level.getGameTime());
        setChanged();
    }
    @Override public boolean stillValid(Player player) { return false; }
    /** Never clears silently: the item stays until it falls on or the chute is broken. */
    @Override public void clearContent() { }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (!held.isEmpty()) tag.put(ITEM_KEY, held.save(registries));
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        held = tag.contains(ITEM_KEY) ? ItemStack.parse(registries, tag.getCompound(ITEM_KEY)).orElse(ItemStack.EMPTY)
                : ItemStack.EMPTY;
        next = 0;
    }
}
