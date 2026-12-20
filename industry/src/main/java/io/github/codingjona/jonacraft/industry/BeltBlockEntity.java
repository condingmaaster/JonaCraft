package io.github.codingjona.jonacraft.industry;

import io.github.codingjona.jonacraft.industry.logic.BeltShape;
import io.github.codingjona.jonacraft.industry.logic.BeltTrack;
import io.github.codingjona.jonacraft.industry.logic.IndustryIds;
import io.github.codingjona.jonacraft.industry.logic.MachineStatus;
import io.github.codingjona.jonacraft.industry.logic.RotationIntake;
import io.github.codingjona.jonacraft.industry.logic.RotationNetwork;
import io.github.codingjona.jonacraft.industry.logic.TransportRules;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.Containers;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/**
 * Items on one belt segment: up to {@link BeltTrack#MAX_ITEMS} single items riding on the track, plus one
 * intake slot that vanilla hoppers and droppers fill (it is moved onto the middle of the track as soon as
 * there is room). Everything here is a real inventory: it is saved, dropped when the belt breaks and never
 * deleted.
 *
 * <p>Server tick: an empty belt only reads its lease. A loaded belt advances at most four positions and,
 * once its front item is at the edge, offers it to the one block in front (simulate, then commit, then
 * remove here); a refusal is retried every {@link TransportRules#BELT_RETRY} ticks. Clients get a block
 * update only when an item arrives or leaves or the speed changes; in between they move the items
 * themselves with the same {@link BeltTrack} rules.
 */
public final class BeltBlockEntity extends BlockEntity implements RotationReceiver, WorldlyContainer, ItemTransfer.Receiver {
    private static final String ITEMS_KEY = "Items";
    private static final String POSITION_KEY = "Pos";
    private static final String STACK_KEY = "Item";
    private static final String INTAKE_KEY = "Intake";
    private static final String SPEED_KEY = "Speed";
    private static final String POWER_KEY = "Power";
    private static final String STATUS_KEY = "Status";
    private static final String BLOCKED_KEY = "Blocked";
    private static final String SPILL_KEY = "Spill";
    private static final String CARRY_KEY = "Carry";
    private static final int[] SLOTS = {0};
    private static final int[] NO_SLOTS = {};

    private final RotationIntake rotation = new RotationIntake();
    private final BeltTrack<ItemStack> track = new BeltTrack<>();
    private ItemStack intake = ItemStack.EMPTY;
    /** Items that could not be restored onto the track from a damaged save; dropped at the block next tick. */
    private final List<ItemStack> spill = new ArrayList<>();
    private int speed;
    /** Whether this belt carries mobs and players: the server's switch, synced to clients with the belt. */
    private boolean carries = true;
    private boolean blocked;
    private long retryAt;
    private boolean dirty;
    /** Why the line stands still, as the last rotation evaluation said, valid until {@link #noticeUntil}. */
    private RotationNetwork.BeltLine notice = RotationNetwork.BeltLine.RUNNING;
    private int noticeNeed;
    private int noticeSupply;
    private long noticeUntil;

    public BeltBlockEntity(BlockPos pos, BlockState state) {
        super(JonaCraftIndustry.BELT_ENTITY, pos, state);
    }

    private static boolean enabled() { return IndustryConfig.features().enabled(IndustryIds.FEATURE_BELT); }

    public static void serverTick(Level level, BlockPos pos, BlockState state, BeltBlockEntity belt) {
        long now = level.getGameTime();
        if (!belt.spill.isEmpty()) {
            for (ItemStack stack : belt.spill) belt.drop(stack);
            belt.spill.clear();
            belt.setChanged();
        }
        int power = enabled() ? belt.rotation.rate(now) : 0;
        int newSpeed = BeltTrack.speedFor(power);
        if (newSpeed != belt.speed) {
            belt.speed = newSpeed;
            belt.dirty = true;
        }
        if (belt.track.isEmpty() && belt.intake.isEmpty()) {
            belt.blocked = false;
            belt.flush(level, pos, state);
            return;
        }
        if (!belt.intake.isEmpty() && belt.track.canInsert(BeltTrack.MIDDLE)) {
            belt.track.insert(belt.intake.split(1), BeltTrack.MIDDLE);
            if (belt.intake.isEmpty()) belt.intake = ItemStack.EMPTY;
            belt.dirty = true;
            belt.setChanged();
        }
        if (belt.speed > 0) {
            // Positions are saved: mark the chunk unsaved when items moved (no comparator or neighbour update).
            if (belt.track.step(belt.speed)) level.blockEntityChanged(pos);
            if (belt.track.front() != null && now >= belt.retryAt) belt.deliver(level, pos, state, now);
        }
        belt.flush(level, pos, state);
    }

    public static void clientTick(Level level, BlockPos pos, BlockState state, BeltBlockEntity belt) {
        belt.spill.clear();   // only the server drops anything
        if (belt.speed > 0) {
            belt.track.step(belt.speed);
            runningSound(level, pos, belt.speed);
        }
    }

    /** Client: the tick of the last belt loop start, and how many loops started in it (the voice cap). */
    private static long soundTick = -1;
    private static int soundVoices;

    /** Whether a point is within a range of the listener; set by the client (camera position), silent elsewhere. */
    public interface Listener { boolean near(double x, double y, double z, double range); }

    /** Set once by the client entry point; client classes stay out of this common class. */
    public static volatile Listener listener = (x, y, z, range) -> false;

    /**
     * Client only: every few belts of a running line restart the seamless belt loop once per loop period,
     * all on the same tick, at most {@link TransportRules#BELT_SOUND_VOICES} per client. Played locally, so
     * nothing goes over the network.
     */
    private static void runningSound(Level level, BlockPos pos, int speed) {
        long now = level.getGameTime();
        if (now % TransportRules.beltSoundPeriod(speed) != 0 || !TransportRules.beltEmits(pos.getX(), pos.getZ())) return;
        if (soundTick != now) {
            soundTick = now;
            soundVoices = 0;
        }
        if (soundVoices >= TransportRules.BELT_SOUND_VOICES) return;
        double x = pos.getX() + 0.5, y = pos.getY() + 0.4, z = pos.getZ() + 0.5;
        if (!listener.near(x, y, z, TransportRules.BELT_SOUND_RANGE)) return;
        soundVoices++;
        level.playLocalSound(x, y, z, JonaCraftIndustry.BELT_SOUND, SoundSource.BLOCKS, 0.45f,
                TransportRules.beltPitch(speed), false);
    }

    /** Hands the front item to the block in front: simulate, commit there, then remove here. */
    private void deliver(Level level, BlockPos pos, BlockState state, long now) {
        Direction facing = state.getValue(BeltBlock.FACING);
        BlockPos target = BeltBlock.frontTarget(level, pos, state);
        Direction face = facing.getOpposite();
        // The front item first; when the target refuses it, the first item of the head of the segment behind it
        // that the target takes (a machine that needs two kinds of items, one of them full). An item further
        // back never overtakes; the others keep their order.
        int index = target == null ? -1 : TransportRules.handOnIndex(track.itemsFrontFirst(),
                item -> ItemTransfer.insert(level, target, face, item, true), track.headCount());
        if (index >= 0 && ItemTransfer.insert(level, target, face, track.itemAt(index), false)) {
            track.removeAt(index);
            blocked = false;
            dirty = true;
            setChanged();
        } else {
            if (!blocked) dirty = true;
            blocked = true;
            retryAt = now + TransportRules.BELT_RETRY;
        }
    }

    private void flush(Level level, BlockPos pos, BlockState state) {
        if (!dirty) return;
        dirty = false;
        level.sendBlockUpdated(pos, state, state, Block.UPDATE_CLIENTS);
    }

    /** A neighbour changed (maybe the target got room): try the front item again at once. */
    void wake() { retryAt = 0; }

    private void drop(ItemStack stack) {
        if (level == null || stack.isEmpty()) return;
        Containers.dropItemStack(level, worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5, stack);
    }

    /** Drops every item the belt holds (it is being removed). */
    void dropAll() {
        for (ItemStack stack : track.clear()) drop(stack);
        drop(intake);
        intake = ItemStack.EMPTY;
        for (ItemStack stack : spill) drop(stack);
        spill.clear();
    }

    @Override public RotationIntake rotationIntake() { return rotation; }

    public BeltTrack<ItemStack> track() { return track; }
    public int speed() { return speed; }
    /** Server: the config switch; client: what the server sent. */
    public boolean carries() {
        return level != null && !level.isClientSide ? IndustryConfig.features().beltCarry() && enabled() : carries;
    }

    /**
     * The rotation evaluation's word about the whole belt line (server side, renewed with every evaluation).
     * The line stands still as one when the supply cannot give every belt a unit or the line is too long.
     */
    void lineNotice(RotationNetwork.BeltLine line, int need, int supply, long until) {
        notice = line;
        noticeNeed = need;
        noticeSupply = supply;
        noticeUntil = until;
    }

    private RotationNetwork.BeltLine liveNotice() {
        return level != null && level.getGameTime() < noticeUntil ? notice : RotationNetwork.BeltLine.RUNNING;
    }

    public MachineStatus status() { return status(false); }

    /**
     * {@code lookAround}: an unpowered belt that has no word from an evaluation also checks the connected
     * belts for a line cut off as too long (only when a player reads the status, not when saving).
     */
    public MachineStatus status(boolean lookAround) {
        if (!enabled()) return MachineStatus.DISABLED;
        if (track.isEmpty() && intake.isEmpty()) return MachineStatus.NO_INPUT;
        if (speed <= 0) {
            return switch (liveNotice()) {
                case TOO_SLOW -> MachineStatus.TOO_SLOW;
                case TOO_LONG -> MachineStatus.LINE_TOO_LONG;
                case GEAR_CONFLICT -> MachineStatus.GEAR_CONFLICT;
                case RUNNING -> lookAround && beyondLongLine() ? MachineStatus.LINE_TOO_LONG : MachineStatus.NO_ROTATION;
            };
        }
        if (blocked) return MachineStatus.OUTPUT_FULL;
        return MachineStatus.RUNNING;
    }

    /**
     * A belt the evaluation never reached: is it part of a line that was cut off for being too long? Looks
     * along the connected belts (bounded by {@link RotationNetwork#MAX_BELTS} positions) for one that was told
     * so. Only asked for an unpowered, loaded belt when its status is read, never per tick.
     */
    private boolean beyondLongLine() {
        if (level == null || level.isClientSide) return false;
        java.util.ArrayDeque<BlockPos> open = new java.util.ArrayDeque<>();
        java.util.HashSet<BlockPos> seen = new java.util.HashSet<>();
        open.add(worldPosition);
        seen.add(worldPosition);
        while (!open.isEmpty() && seen.size() <= RotationNetwork.MAX_BELTS) {
            BlockPos at = open.poll();
            if (!level.isLoaded(at) || !(level.getBlockState(at).getBlock() instanceof BeltBlock)) continue;
            BeltShape.Belt here = BeltBlock.belt(level.getBlockState(at));
            RotationNetwork.Part part = BeltShape.part(here.shape(), here.fx(), here.fz());
            // The same joins as the rotation walk: the four sides, one level up and down along slopes.
            for (Direction side : Direction.Plane.HORIZONTAL) {
                for (int dy = -1; dy <= 1; dy++) {
                    BlockPos next = at.relative(side).above(dy);
                    if (seen.contains(next) || !level.isLoaded(next)) continue;
                    BlockState nextState = level.getBlockState(next);
                    if (!(nextState.getBlock() instanceof BeltBlock)) continue;
                    BeltShape.Belt there = BeltBlock.belt(nextState);
                    if (!RotationNetwork.beltsJoin(part, BeltShape.part(there.shape(), there.fx(), there.fz()),
                            side.getStepX(), dy, side.getStepZ())) continue;
                    if (!(level.getBlockEntity(next) instanceof BeltBlockEntity other)) continue;
                    if (other.liveNotice() == RotationNetwork.BeltLine.TOO_LONG) return true;
                    seen.add(next);
                    open.add(next);
                }
            }
        }
        return false;
    }

    /** "Belt: 3 item(s) - Output full" for the action bar. */
    MutableComponent statusText() {
        int items = track.size() + intake.getCount();
        MachineStatus status = status(true);
        MutableComponent reason = switch (status) {
            case TOO_SLOW -> Component.translatable("status.jonacraft_industry.belt_too_slow", noticeNeed, noticeSupply);
            case LINE_TOO_LONG -> Component.translatable("status.jonacraft_industry.line_too_long", RotationNetwork.MAX_BELTS);
            default -> ProcessingBlockEntity.reason(status, io.github.codingjona.jonacraft.industry.logic.StatusFacts.NONE, Component.empty(), false);
        };
        return Component.translatable("message.jonacraft_industry.belt.status", items, reason);
    }

    // ----- Receiver: from a chute, another belt or a machine line -----

    /**
     * One item arriving through {@code face}: from the back it starts at the back edge, from the top or a
     * side in the middle (a corner, or a chute above); never from the front or from below.
     */
    @Override public boolean receive(ItemStack one, Direction face, boolean simulate) {
        if (one.isEmpty() || face == Direction.DOWN || !enabled()) return false;
        Direction facing = getBlockState().getValue(BeltBlock.FACING);
        if (face == facing) return false;
        // A curve's track starts at the edge its feeder is on; everywhere else a side means "fell onto the middle".
        int position = face == facing.getOpposite() || face == BeltBlock.feederSide(getBlockState()) ? BeltTrack.BACK : BeltTrack.MIDDLE;
        if (!track.canInsert(position)) return false;
        if (simulate) return true;
        track.insert(one.copyWithCount(1), position);
        dirty = true;
        setChanged();
        if (level != null && !level.isClientSide) flush(level, worldPosition, getBlockState());
        return true;
    }

    // ----- WorldlyContainer: the intake slot for vanilla hoppers and droppers -----

    @Override public int[] getSlotsForFace(Direction side) {
        if (side == Direction.DOWN) return NO_SLOTS;
        return side == getBlockState().getValue(BeltBlock.FACING) ? NO_SLOTS : SLOTS;
    }
    @Override public boolean canPlaceItemThroughFace(int slot, ItemStack stack, Direction side) {
        return getSlotsForFace(side).length > 0 && canPlaceItem(slot, stack);
    }
    @Override public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction side) { return false; }
    @Override public boolean canPlaceItem(int slot, ItemStack stack) { return slot == 0 && intake.isEmpty() && enabled(); }
    @Override public int getContainerSize() { return 1; }
    @Override public int getMaxStackSize() { return 1; }
    @Override public boolean isEmpty() { return intake.isEmpty() && track.isEmpty(); }
    @Override public ItemStack getItem(int slot) { return slot == 0 ? intake : ItemStack.EMPTY; }
    @Override public ItemStack removeItem(int slot, int amount) {
        if (slot != 0 || amount <= 0 || intake.isEmpty()) return ItemStack.EMPTY;
        ItemStack taken = intake.split(amount);
        if (intake.isEmpty()) intake = ItemStack.EMPTY;
        setChanged();
        return taken;
    }
    @Override public ItemStack removeItemNoUpdate(int slot) {
        if (slot != 0) return ItemStack.EMPTY;
        ItemStack out = intake;
        intake = ItemStack.EMPTY;
        return out;
    }
    /** Keeps all of whatever a caller puts in (never voided); it goes onto the track one item at a time. */
    @Override public void setItem(int slot, ItemStack stack) {
        if (slot != 0) return;
        intake = stack.isEmpty() ? ItemStack.EMPTY : stack;
        setChanged();
    }
    @Override public boolean stillValid(Player player) { return false; }
    /** Never clears silently; breaking the belt drops everything. */
    @Override public void clearContent() { }

    // ----- Saving and client sync -----

    @Override public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }

    @Override public CompoundTag getUpdateTag(HolderLookup.Provider registries) { return saveCustomOnly(registries); }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ListTag items = new ListTag();
        for (BeltTrack.Entry<ItemStack> entry : track.entries()) {
            CompoundTag item = new CompoundTag();
            item.putInt(POSITION_KEY, entry.position());
            item.put(STACK_KEY, entry.item().save(registries));
            items.add(item);
        }
        tag.put(ITEMS_KEY, items);
        if (!intake.isEmpty()) tag.put(INTAKE_KEY, intake.save(registries));
        tag.putInt(SPEED_KEY, speed);
        tag.putBoolean(BLOCKED_KEY, blocked);
        // Not dropped yet (saved before the next tick): kept in the save so it is dropped after loading.
        if (!spill.isEmpty()) {
            ListTag kept = new ListTag();
            for (ItemStack stack : spill) kept.add(stack.save(registries));
            tag.put(SPILL_KEY, kept);
        }
        if (level != null && !level.isClientSide) {
            tag.putBoolean(CARRY_KEY, carries());
            tag.putInt(POWER_KEY, rotation.lastRate());
            tag.putString(STATUS_KEY, status(false).key());
        }
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        track.clear();
        spill.clear();
        ListTag spilled = tag.getList(SPILL_KEY, Tag.TAG_COMPOUND);
        for (int i = 0; i < spilled.size(); i++) {
            ItemStack.parse(registries, spilled.getCompound(i)).filter(stack -> !stack.isEmpty()).ifPresent(spill::add);
        }
        ListTag items = tag.getList(ITEMS_KEY, Tag.TAG_COMPOUND);
        for (int i = 0; i < items.size(); i++) {
            CompoundTag item = items.getCompound(i);
            ItemStack stack = ItemStack.parse(registries, item.getCompound(STACK_KEY)).orElse(ItemStack.EMPTY);
            if (stack.isEmpty()) continue;
            // One item per track entry; anything beyond that, or anything the track cannot take, is kept and dropped.
            ItemStack one = stack.split(1);
            if (!track.restore(one, item.getInt(POSITION_KEY))) spill.add(one);
            if (!stack.isEmpty()) spill.add(stack);
        }
        intake = tag.contains(INTAKE_KEY) ? ItemStack.parse(registries, tag.getCompound(INTAKE_KEY)).orElse(ItemStack.EMPTY)
                : ItemStack.EMPTY;
        speed = Math.max(0, Math.min(BeltTrack.FAST, tag.getInt(SPEED_KEY)));
        blocked = tag.getBoolean(BLOCKED_KEY);
        carries = !tag.contains(CARRY_KEY) || tag.getBoolean(CARRY_KEY);
    }
}
