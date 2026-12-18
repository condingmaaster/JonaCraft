package io.github.codingjona.jonacraft.industry;

import io.github.codingjona.jonacraft.core.JonaCraftCore;
import io.github.codingjona.jonacraft.industry.logic.MillMotion;
import io.github.codingjona.jonacraft.industry.logic.MillSlots;
import io.github.codingjona.jonacraft.industry.logic.MillState;
import io.github.codingjona.jonacraft.industry.logic.RotationIntake;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.Containers;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Server-authoritative holder of one {@link MillState}. All mutation happens on the server thread.
 * The menu sees the two stacks through {@link MillContainer}, a view that stores nothing itself.
 *
 * <p>Clients receive the saved values through the block entity update packet, but only when the motion
 * changes meaningfully: a crank, work starting or stopping, the stored rotation running out, or an external
 * data change. In between, the client predicts the rotor with {@link MillMotion}; nothing is sent per tick.
 */
public final class HandMillBlockEntity extends BlockEntity implements MenuProvider, RotationReceiver {
    private static final String[] STRING_KEYS = {"inputId", "outputId"};
    private static final String[] NUMBER_KEYS = {"schema", "inputCount", "outputCount", "rotation", "progress"};
    /** Derived, synced flag: the next tick with rotation will do work. Written for the client; the server recomputes it. */
    private static final String WORKING_KEY = "Working";
    /** Synced flag: a shaft is delivering rotation, so the client must not predict a run-out. */
    private static final String DRIVEN_KEY = "Driven";
    /** Shortest pause between two grinding sounds of one mill, in ticks. */
    private static final int GRIND_SOUND_INTERVAL = 30;

    private MillState state = new MillState();
    /** Client-side prediction of the rotor; advanced by the renderer only, never on the server. */
    private final MillMotion motion = new MillMotion();
    /** Last values sent to clients: rotation is stored / the next tick will do work. */
    private boolean turning;
    private boolean working;
    private boolean driven;
    private boolean sentDriven;
    /** Leases granted by rotation sources; not saved, sources renew them every second. */
    private final RotationIntake intake = new RotationIntake();
    private long lastGrindSound = Long.MIN_VALUE / 2;
    private final MillContainer container = new MillContainer();
    private final ContainerData menuData = new ContainerData() {
        @Override public int get(int index) { return MillSlots.data(state, index, JonaCraftIndustry.MILL_RECIPES); }
        @Override public void set(int index, int value) { /* read-only: nothing may write mill values */ }
        @Override public int getCount() { return MillSlots.DATA_COUNT; }
    };

    public HandMillBlockEntity(BlockPos pos, BlockState blockState) {
        super(JonaCraftIndustry.HAND_MILL_ENTITY, pos, blockState);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState blockState, HandMillBlockEntity mill) {
        // O(1) per tick; returns immediately while no rotation is stored.
        boolean worked = mill.working;
        long gameTime = level.getGameTime();
        int delivered = mill.intake.draw(gameTime);
        boolean drivenNow = mill.intake.lastRate() > 0;
        boolean changed = delivered > 0 && mill.state.addRotation(delivered) > 0;
        if (mill.state.tick(JonaCraftIndustry.MILL_RECIPES)) {
            mill.setChanged();
            // A quiet grind while work progresses, rate-limited and never right after a crank sound.
            if (worked && gameTime - mill.lastGrindSound >= GRIND_SOUND_INTERVAL) {
                mill.lastGrindSound = gameTime;
                level.playSound(null, pos, SoundEvents.GRINDSTONE_USE, SoundSource.BLOCKS, 0.2f, 0.55f);
            }
        } else if (changed) {
            mill.setChanged();
        } else if (!mill.turning && !mill.working && !mill.driven && !drivenNow) {
            return;
        }
        mill.driven = drivenNow;
        mill.syncMotion(false);
    }

    /** Sends the block entity to clients when the motion flags changed, or always when {@code force} is set. */
    private void syncMotion(boolean force) {
        boolean nowTurning = state.rotation() > 0 || driven;
        boolean nowWorking = nowTurning && state.canWork(JonaCraftIndustry.MILL_RECIPES);
        if (!force && nowTurning == turning && nowWorking == working && driven == sentDriven) return;
        sentDriven = driven;
        turning = nowTurning;
        working = nowWorking;
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override public RotationIntake rotationIntake() { return intake; }

    /** The rotor's predicted motion; meaningful on the client only. */
    public MillMotion motion() { return motion; }

    @Override public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveCustomOnly(registries);
    }

    /** Only plain stacks (no custom components) of items with a recipe: the mill stores ids and counts only. */
    public static boolean isMillable(ItemStack stack) {
        return !stack.isEmpty() && stack.getComponentsPatch().isEmpty()
                && JonaCraftIndustry.MILL_RECIPES.find(idOf(stack.getItem())).isPresent();
    }

    void insertFrom(Player player, ItemStack held) {
        if (!isMillable(held)) return;
        int accepted = state.insert(idOf(held.getItem()), held.getCount(), JonaCraftIndustry.MILL_RECIPES);
        if (accepted > 0) {
            held.shrink(accepted);
            setChanged();
            player.displayClientMessage(status(), true);
        } else {
            player.displayClientMessage(Component.translatable("message.jonacraft_industry.hand_mill.input_blocked"), true);
        }
    }

    /** Crank by using the block: shows the status and how to open the screen in the action bar. */
    void crank(Player player) {
        crank();
        player.displayClientMessage(status().append(" - ")
                .append(Component.translatable("message.jonacraft_industry.hand_mill.open_hint")), true);
    }

    /** One crank interaction, from the block or from the screen's crank button. */
    void crank() {
        if (state.crank()) {
            setChanged();
            if (level != null) {
                level.playSound(null, worldPosition, SoundEvents.GRINDSTONE_USE, SoundSource.BLOCKS, 0.4f, 0.8f);
                lastGrindSound = level.getGameTime();
            }
            syncMotion(true);
        }
    }

    @Override public Component getDisplayName() {
        return Component.translatable("container.jonacraft_industry.hand_mill");
    }

    @Override public AbstractContainerMenu createMenu(int containerId, Inventory inventory, Player player) {
        return new HandMillMenu(containerId, inventory, container, menuData, this::crank);
    }

    /** Drops both slots exactly once; the state is emptied before the block entity is removed. */
    void dropContents() {
        if (level == null || level.isClientSide) return;
        container.forget();
        drop(state.takeOutput());
        drop(state.takeInput());
        setChanged();
    }

    private void drop(MillState.Stack taken) {
        Item item = taken.isEmpty() ? null : itemOf(taken.id());
        if (item == null || level == null) return;
        int remaining = taken.count();
        while (remaining > 0) {
            ItemStack stack = new ItemStack(item, Math.min(remaining, item.getDefaultMaxStackSize()));
            remaining -= stack.getCount();
            Containers.dropItemStack(level, worldPosition.getX() + 0.5, worldPosition.getY() + 0.5,
                    worldPosition.getZ() + 0.5, stack);
        }
    }

    private MutableComponent status() {
        return Component.translatable("message.jonacraft_industry.hand_mill.status",
                state.inputCount(), state.outputCount(), state.progressPercent(JonaCraftIndustry.MILL_RECIPES),
                state.rotation(), MillState.MAX_ROTATION);
    }

    private static String idOf(Item item) { return BuiltInRegistries.ITEM.getKey(item).toString(); }

    private static Item itemOf(String id) {
        ResourceLocation location = ResourceLocation.tryParse(id);
        return location == null ? null : BuiltInRegistries.ITEM.getOptional(location).orElse(null);
    }

    private static MillState.Stack describe(ItemStack stack) {
        return stack.isEmpty() ? MillState.Stack.EMPTY : new MillState.Stack(idOf(stack.getItem()), stack.getCount());
    }

    private static ItemStack toItemStack(MillState.Stack stack) {
        Item item = stack.isEmpty() ? null : itemOf(stack.id());
        return item == null ? ItemStack.EMPTY : new ItemStack(item, stack.count());
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        CompoundTag mill = new CompoundTag();
        for (Map.Entry<String, Object> entry : state.save().entrySet()) {
            if (entry.getValue() instanceof String text) mill.putString(entry.getKey(), text);
            else if (entry.getValue() instanceof Integer number) mill.putInt(entry.getKey(), number);
        }
        tag.put("Mill", mill);
        tag.putBoolean(WORKING_KEY, working);
        tag.putBoolean(DRIVEN_KEY, driven);
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        Map<String, Object> data = new LinkedHashMap<>();
        if (tag.contains("Mill", Tag.TAG_COMPOUND)) {
            CompoundTag mill = tag.getCompound("Mill");
            for (String key : STRING_KEYS) {
                if (mill.contains(key, Tag.TAG_STRING)) data.put(key, mill.getString(key));
            }
            for (String key : NUMBER_KEYS) {
                if (mill.contains(key, Tag.TAG_ANY_NUMERIC)) data.put(key, mill.getDouble(key));
            }
        }
        // Sanitizes ranges and drops ids that are malformed or no longer registered.
        state = MillState.load(data, JonaCraftIndustry.MILL_RECIPES, id -> itemOf(id) != null);
        container.forget();
        // The flag is trusted only as far as it is possible; the server corrects it on its next tick.
        boolean wasDriven = tag.getBoolean(DRIVEN_KEY);
        turning = state.rotation() > 0 || wasDriven;
        working = turning && tag.getBoolean(WORKING_KEY);
        // Only the client believes the flag; the server finds out from its leases on the next tick.
        motion.setDriven(level != null && level.isClientSide && wasDriven);
        if (level != null && level.isClientSide) motion.syncAt(level.getGameTime(), state.rotation(), working);
        else motion.sync(state.rotation(), working);
    }

    /**
     * Container view of the mill for the menu. It owns no items: every read builds a stack from
     * {@link MillState} and every write is converted by {@link MillSlots} into a validated state change.
     *
     * <p>Vanilla menu code either calls {@code setItem}/{@code removeItem} or edits the stack returned by
     * {@code getItem} in place and then calls {@code setChanged}. For the second style the view remembers the
     * stack it handed out ({@code mirror}) and what that stack showed ({@code seen}); the difference is applied
     * to the state at the next call. Items that cannot be stored are dropped at the block, never deleted.
     */
    private final class MillContainer implements Container {
        private final ItemStack[] mirror = new ItemStack[MillSlots.SIZE];
        private final MillState.Stack[] seen = {MillState.Stack.EMPTY, MillState.Stack.EMPTY};

        /** Discards handed-out stacks without applying them; used when the state was replaced or emptied. */
        void forget() {
            for (int slot = 0; slot < MillSlots.SIZE; slot++) clear(slot);
        }

        private void clear(int slot) {
            mirror[slot] = null;
            seen[slot] = MillState.Stack.EMPTY;
        }

        private boolean valid(int slot) { return slot >= 0 && slot < MillSlots.SIZE; }

        /** Applies "the slot should now hold {@code wanted}" relative to what the caller last saw. */
        private void apply(int slot, ItemStack wanted) {
            MillSlots.Result result = MillSlots.replace(state, slot, seen[slot], describe(wanted),
                    wanted.getComponentsPatch().isEmpty(), JonaCraftIndustry.MILL_RECIPES);
            clear(slot);
            if (!result.rejected().isEmpty() && level != null && !level.isClientSide) {
                // The copy keeps the components of a refused stack.
                Containers.dropItemStack(level, worldPosition.getX() + 0.5, worldPosition.getY() + 1.0,
                        worldPosition.getZ() + 0.5, wanted.copyWithCount(result.rejected().count()));
            }
            if (result.missing() > 0) {
                JonaCraftCore.LOGGER.warn("Hand mill at {} could not cover {} removed item(s) in slot {}",
                        worldPosition, result.missing(), slot);
            }
            HandMillBlockEntity.this.setChanged();
        }

        /** Applies an in-place edit of a handed-out stack, if there was one. */
        private void reconcile(int slot) {
            ItemStack handedOut = mirror[slot];
            if (handedOut == null) return;
            if (!describe(handedOut).equals(seen[slot])) {
                apply(slot, handedOut);
            } else if (!handedOut.isEmpty() && !handedOut.getComponentsPatch().isEmpty()) {
                clear(slot); // same item and count but edited components: show the plain stack again
            }
        }

        @Override public int getContainerSize() { return MillSlots.SIZE; }

        @Override public boolean isEmpty() { return state.inputCount() <= 0 && state.outputCount() <= 0; }

        @Override public ItemStack getItem(int slot) {
            if (!valid(slot)) return ItemStack.EMPTY;
            reconcile(slot);
            MillState.Stack now = MillSlots.view(state, slot);
            if (mirror[slot] == null || !now.equals(seen[slot])) {
                mirror[slot] = toItemStack(now);
                seen[slot] = describe(mirror[slot]);
            }
            return mirror[slot];
        }

        @Override public ItemStack removeItem(int slot, int amount) {
            if (!valid(slot) || amount <= 0) return ItemStack.EMPTY;
            reconcile(slot);
            MillState.Stack current = MillSlots.view(state, slot);
            if (current.isEmpty() || itemOf(current.id()) == null) return ItemStack.EMPTY;
            ItemStack removed = toItemStack(MillSlots.remove(state, slot, amount));
            clear(slot);
            HandMillBlockEntity.this.setChanged();
            return removed;
        }

        @Override public ItemStack removeItemNoUpdate(int slot) { return removeItem(slot, MillState.MAX_STACK); }

        @Override public void setItem(int slot, ItemStack stack) {
            if (valid(slot)) apply(slot, stack);
        }

        @Override public int getMaxStackSize() { return MillState.MAX_STACK; }

        @Override public void setChanged() {
            for (int slot = 0; slot < MillSlots.SIZE; slot++) reconcile(slot);
            HandMillBlockEntity.this.setChanged();
        }

        @Override public boolean stillValid(Player player) {
            return Container.stillValidBlockEntity(HandMillBlockEntity.this, player);
        }

        @Override public boolean canPlaceItem(int slot, ItemStack stack) {
            return slot == MillSlots.INPUT && isMillable(stack);
        }

        /** Deliberately keeps the contents: this view never deletes items; breaking the block drops them. */
        @Override public void clearContent() { }
    }
}
