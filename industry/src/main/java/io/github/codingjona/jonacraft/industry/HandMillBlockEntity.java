package io.github.codingjona.jonacraft.industry;

import io.github.codingjona.jonacraft.industry.logic.MillState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.LinkedHashMap;
import java.util.Map;

/** Server-authoritative holder of one {@link MillState}. All mutation happens on the server thread. */
public final class HandMillBlockEntity extends BlockEntity {
    private static final String[] STRING_KEYS = {"inputId", "outputId"};
    private static final String[] NUMBER_KEYS = {"schema", "inputCount", "outputCount", "rotation", "progress"};

    private MillState state = new MillState();

    public HandMillBlockEntity(BlockPos pos, BlockState blockState) {
        super(JonaCraftIndustry.HAND_MILL_ENTITY, pos, blockState);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState blockState, HandMillBlockEntity mill) {
        // O(1) per tick; returns immediately while no rotation is stored.
        if (mill.state.tick(JonaCraftIndustry.MILL_RECIPES)) mill.setChanged();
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
            sendStatus(player);
        } else {
            player.displayClientMessage(Component.translatable("message.jonacraft_industry.hand_mill.input_blocked"), true);
        }
    }

    void crank(Player player) {
        if (state.crank()) {
            setChanged();
            if (level != null) {
                level.playSound(null, worldPosition, SoundEvents.GRINDSTONE_USE, SoundSource.BLOCKS, 0.4f, 0.8f);
            }
        }
        sendStatus(player);
    }

    void extractTo(Player player) {
        MillState.Stack taken = state.takeOutput();
        if (taken.isEmpty()) taken = state.takeInput();
        if (taken.isEmpty()) {
            player.displayClientMessage(Component.translatable("message.jonacraft_industry.hand_mill.empty"), true);
            return;
        }
        setChanged();
        Item item = itemOf(taken.id());
        int remaining = item == null ? 0 : taken.count();
        while (remaining > 0) {
            ItemStack stack = new ItemStack(item, Math.min(remaining, item.getDefaultMaxStackSize()));
            remaining -= stack.getCount();
            // Adds to the inventory and drops whatever does not fit at the player's position.
            player.getInventory().placeItemBackInInventory(stack);
        }
    }

    /** Drops both slots exactly once; the state is emptied before the block entity is removed. */
    void dropContents() {
        if (level == null || level.isClientSide) return;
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

    private void sendStatus(Player player) {
        player.displayClientMessage(Component.translatable("message.jonacraft_industry.hand_mill.status",
                state.inputCount(), state.outputCount(), state.progressPercent(JonaCraftIndustry.MILL_RECIPES),
                state.rotation(), MillState.MAX_ROTATION), true);
    }

    private static String idOf(Item item) { return BuiltInRegistries.ITEM.getKey(item).toString(); }

    private static Item itemOf(String id) {
        ResourceLocation location = ResourceLocation.tryParse(id);
        return location == null ? null : BuiltInRegistries.ITEM.getOptional(location).orElse(null);
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        CompoundTag mill = new CompoundTag();
        for (Map.Entry<String, Object> entry : state.save().entrySet()) {
            if (entry.getValue() instanceof String text) mill.putString(entry.getKey(), text);
            else if (entry.getValue() instanceof Integer number) mill.putInt(entry.getKey(), number);
        }
        tag.put("Mill", mill);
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
    }
}
