package io.github.codingjona.jonacraft.automation;

import io.github.codingjona.jonacraft.automation.logic.Script;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Container;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Runs the controller's script every {@link #PERIOD} ticks and keeps its variables, outputs and last report. */
public final class ControllerBlockEntity extends BlockEntity {
    public static final int PERIOD = 10;
    /** Items one run may move in total, whatever the script asks for. */
    public static final int MOVE_BUDGET = 128;
    private static final int MAX_SLOTS = 54;

    private String source = "";
    private Script script;
    private final Map<String, Long> memory = new HashMap<>();
    private final int[] outputs = new int[6];
    private String error = "";
    private List<String> log = List.of();
    private int steps;

    public ControllerBlockEntity(BlockPos pos, BlockState state) {
        super(JonaCraftAutomation.CONTROLLER_ENTITY, pos, state);
    }

    int output(Direction side) { return outputs[side.ordinal()]; }

    /** Compiles and stores a new script; returns the problem, or null when it was accepted. */
    public String program(String text) {
        try {
            script = Script.compile(text);
        } catch (Script.ScriptException e) {
            return e.getMessage();
        }
        source = text;
        memory.clear();
        error = "";
        log = List.of();
        steps = 0;
        setChanged();
        return null;
    }

    public List<Component> describe() {
        List<Component> lines = new ArrayList<>();
        if (script == null) {
            lines.add(Component.translatable("message.jonacraft_automation.empty"));
            return lines;
        }
        lines.add(Component.translatable("message.jonacraft_automation.status", steps, Script.MAX_STEPS));
        if (!error.isEmpty()) lines.add(Component.translatable("message.jonacraft_automation.error", error));
        for (String line : log) lines.add(Component.literal("> " + line));
        return lines;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, ControllerBlockEntity controller) {
        if (Math.floorMod(level.getGameTime() + pos.asLong() * 31L, (long) PERIOD) != 0) return;
        controller.runOnce(level, pos);
    }

    void runOnce(Level level, BlockPos pos) {
        if (script == null) return;
        int[] before = outputs.clone();
        Script.Result result = script.run(new LevelHost(level, pos), memory);
        steps = result.steps();
        error = result.error() == null ? "" : result.error();
        log = result.log();
        if (!java.util.Arrays.equals(before, outputs)) {
            setChanged();
            level.updateNeighborsAt(pos, getBlockState().getBlock());
            for (Direction direction : Direction.values()) {
                level.updateNeighborsAt(pos.relative(direction), getBlockState().getBlock());
            }
        }
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putString("Script", source);
        CompoundTag vars = new CompoundTag();
        memory.forEach((name, value) -> vars.putLong(name, value));
        tag.put("Vars", vars);
        tag.putIntArray("Out", outputs);
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        source = tag.getString("Script");
        script = null;
        if (!source.isEmpty()) {
            try {
                script = Script.compile(source);
            } catch (Script.ScriptException e) {
                source = "";
            }
        }
        memory.clear();
        CompoundTag vars = tag.getCompound("Vars");
        for (String name : vars.getAllKeys()) {
            if (memory.size() < Script.MAX_PERSISTENT && name.startsWith("$") && name.length() <= 24) {
                memory.put(name, Math.max(-Script.LIMIT, Math.min(Script.LIMIT, vars.getLong(name))));
            }
        }
        int[] saved = tag.getIntArray("Out");
        for (int i = 0; i < outputs.length; i++) outputs[i] = i < saved.length ? Math.max(0, Math.min(15, saved[i])) : 0;
    }

    /** What a script can reach: this block's redstone sides and the containers next to it. */
    private final class LevelHost implements Script.Host {
        private final Level level;
        private final BlockPos pos;
        private int moved;

        LevelHost(Level level, BlockPos pos) {
            this.level = level;
            this.pos = pos;
        }

        private Direction side(String name) { return Direction.byName(name); }

        private Container container(String direction) {
            BlockPos at = pos.relative(side(direction));
            return level.isLoaded(at) ? HopperBlockEntity.getContainerAt(level, at) : null;
        }

        @Override public int input(String direction) {
            Direction d = side(direction);
            BlockPos at = pos.relative(d);
            return level.isLoaded(at) ? level.getSignal(at, d) : 0;
        }

        @Override public void output(String direction, int value) { outputs[side(direction).ordinal()] = value; }

        @Override public int count(String direction, String item) {
            Container container = container(direction);
            if (container == null) return 0;
            int total = 0;
            for (int slot = 0; slot < Math.min(MAX_SLOTS, container.getContainerSize()); slot++) {
                ItemStack stack = container.getItem(slot);
                if (!stack.isEmpty() && BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals(item)) total += stack.getCount();
            }
            return total;
        }

        @Override public int move(String from, String to, String item, int amount) {
            Container source = container(from);
            Container target = container(to);
            if (source == null || target == null || source == target) return 0;
            int done = 0;
            for (int slot = 0; slot < Math.min(MAX_SLOTS, source.getContainerSize()) && done < amount && moved < MOVE_BUDGET; slot++) {
                ItemStack stack = source.getItem(slot);
                if (stack.isEmpty() || !BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals(item)) continue;
                int take = Math.min(Math.min(amount - done, MOVE_BUDGET - moved), stack.getCount());
                ItemStack part = stack.copyWithCount(take);
                ItemStack rest = HopperBlockEntity.addItem(null, target, part, side(to).getOpposite());
                int placed = take - rest.getCount();
                if (placed > 0) {
                    stack.shrink(placed);
                    source.setChanged();
                    target.setChanged();
                    done += placed;
                    moved += placed;
                }
            }
            return done;
        }

        @Override public long dayTime() { return level.getDayTime(); }

        @Override public boolean raining() { return level.isRaining(); }
    }
}
