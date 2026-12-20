package io.github.codingjona.jonacraft.industry;

import io.github.codingjona.jonacraft.core.JonaCraftCore;
import io.github.codingjona.jonacraft.industry.logic.DebrisRule;
import io.github.codingjona.jonacraft.industry.logic.GearStage;
import io.github.codingjona.jonacraft.industry.logic.MachineStatus;
import io.github.codingjona.jonacraft.industry.logic.MillMotion;
import io.github.codingjona.jonacraft.industry.logic.MillRecipes;
import io.github.codingjona.jonacraft.industry.logic.MillSlots;
import io.github.codingjona.jonacraft.industry.logic.MillState;
import io.github.codingjona.jonacraft.industry.logic.RotationIntake;
import io.github.codingjona.jonacraft.industry.logic.StatusFacts;
import io.github.codingjona.jonacraft.industry.logic.TurntableRule;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.Containers;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Block entity of every processing machine (see {@link Machine}): server-authoritative holder of one
 * {@link MillState}. All mutation happens on the server thread.
 *
 * <p>Items: the state stores ids and counts only. The block entity is a {@link WorldlyContainer} whose
 * slots are a <em>view</em> of the state that stores nothing itself, so the menu, vanilla hoppers and
 * Fabric's {@code ItemStorage.SIDED} (whose fallback wraps any container block entity) all go through the
 * same validated operations. Faces: the bottom gives out the output and by-product slots; every other
 * face takes millable items into the input slot and vessels (glass bottles for the press) into the vessel slot.
 *
 * <p>Power: cranking and shafts fill the same bounded rotation store. A shaft that delivers more than one
 * rotation unit per tick makes the mill take several work steps per tick, up to {@link MillState#MAX_SPEED}.
 * A machine with a power minimum ({@link Machine#minPower()}, the screw press) cannot be cranked and takes
 * nothing from a shaft that delivers less.
 *
 * <p>Status: {@link #machineStatus()} says, the same way for every machine, why it is or is not working
 * ({@link MachineStatus}); it is shown in the action bar and the screen and written as {@code Status} into
 * the block data for diagnosis.
 *
 * <p>Clients receive the saved values through the block entity update packet, but only when the motion
 * changes meaningfully: a crank, work starting or stopping, the stored rotation running out, a shaft
 * starting or stopping, or an external data change. In between, the client predicts the rotor with
 * {@link MillMotion}; nothing is sent per tick.
 */
public final class ProcessingBlockEntity extends BlockEntity implements MenuProvider, RotationReceiver, WorldlyContainer, ItemTransfer.Receiver {
    private static final String[] STRING_KEYS = {"inputId", "outputId", "extraId", "vesselId"};
    private static final String[] NUMBER_KEYS = {"schema", "inputCount", "outputCount", "extraCount", "vesselCount", "seed",
            "rolls", "rotation", "progress"};
    /** Derived, synced flag: the next tick with rotation will do work. Written for the client; the server recomputes it. */
    private static final String WORKING_KEY = "Working";
    /** Synced flag: a shaft is delivering rotation, so the client must not predict a run-out. */
    private static final String DRIVEN_KEY = "Driven";
    /** Synced turntable values (see {@link Turntable}): the switch, the view switch and the speed step while the mill turns. */
    private static final String TURNTABLE_KEY = "Turntable";
    /** Shortest pause between two grinding sounds of one mill, in ticks. */
    private static final int GRIND_SOUND_INTERVAL = 30;
    /** Items older data held beyond a legal stack, waiting to be dropped at the block. */
    private static final String SPILL_KEY = "Spill";
    private static final int MAX_SPILL = 6;
    private static final int[] INPUT_SLOTS = {MillSlots.INPUT, MillSlots.VESSEL};
    private static final int[] OUTPUT_SLOTS = {MillSlots.OUTPUT, MillSlots.EXTRA};

    private final Machine machine;
    private final List<MillState.Stack> spill = new ArrayList<>();
    private MillState state = new MillState();
    /** Client-side prediction of the rotor; advanced by the renderer only, never on the server. */
    private final MillMotion motion = new MillMotion();
    /** Last values sent to clients: the rotor turns / the next tick will do work / a shaft delivers. */
    private boolean turning;
    private boolean working;
    private boolean driven;
    private boolean sentDriven;
    /** Server: what the turntable does right now; client: what the server sent. Step 0 means it does not turn. */
    private int turnStep;
    private boolean turnOn = true;
    private boolean turnView;
    /** Game time of the last turntable block update; not saved. */
    private long lastTurnSync = Long.MIN_VALUE / 2;
    /** Turntable block updates sent since the block entity was created (diagnosis only; not saved). */
    private int turnSyncs;
    /** Leases granted by rotation sources; not saved, sources renew them every second. */
    private final RotationIntake intake = new RotationIntake();
    private long lastGrindSound = Long.MIN_VALUE / 2;
    /** Sawn logs since the last pile layer, and where the round-robin over the neighbours continues. Saved. */
    private int dustCount;
    private int dustCursor;
    private static final String DUST_KEY = "Dust";
    /** Client-side particle caches; built lazily, never on the server. */
    private static ParticleOptions sawdustParticle;
    private static ParticleOptions flourParticle;
    /** Drops of oil running from the press spout. */
    private static final ParticleOptions OIL_DRIP = ParticleTypes.FALLING_HONEY;
    private String particleInputId = "";
    private ParticleOptions particleInput;
    private final MillContainer container = new MillContainer();
    private final ContainerData menuData = new ContainerData() {
        @Override public int get(int index) {
            if (index == MillSlots.DATA_POWER) return intake.lastRate();
            if (index == MillSlots.DATA_SPEED) {
                int usable = MillState.acceptedPower(intake.lastForce(), machine.minPower());
                return usable > 0 ? GearStage.speedFor(intake.lastRate(), intake.lastStage()) : 0;
            }
            if (index == MillSlots.DATA_GEAR) return intake.lastStage();
            if (index == MillSlots.DATA_FORCE) return intake.lastForce();
            if (index == MillSlots.DATA_STATUS) return machineStatus().ordinal();
            if (index == MillSlots.DATA_MIN_POWER) return machine.minPower();
            if (index >= MillSlots.DATA_SUPPLY && index <= MillSlots.DATA_BELT_COST) {
                StatusFacts facts = menuFacts();
                return switch (index) {
                    case MillSlots.DATA_SUPPLY -> facts.supply();
                    case MillSlots.DATA_MACHINES -> facts.machines();
                    case MillSlots.DATA_BELTS -> facts.belts();
                    case MillSlots.DATA_HAVE -> facts.have();
                    case MillSlots.DATA_BELT_COST -> facts.beltCost();
                    default -> facts.needInput();
                };
            }
            return MillSlots.data(state, index, recipes());
        }
        @Override public void set(int index, int value) { /* read-only: nothing may write mill values */ }
        @Override public int getCount() { return MillSlots.DATA_COUNT; }
    };

    public ProcessingBlockEntity(Machine machine, BlockPos pos, BlockState blockState) {
        super(machine.entityType(), pos, blockState);
        this.machine = machine;
        state.setSeed(seedFor(pos));
    }

    /** By-product rolls are seeded by the position, so they are reproducible but differ from mill to mill. */
    private static int seedFor(BlockPos pos) {
        int seed = Long.hashCode(pos.asLong() * 0x9E3779B97F4A7C15L);
        return seed == 0 ? 1 : seed;
    }

    public Machine machine() { return machine; }

    /** The world's recipes of this machine; the built-in table before the block entity is in a world. */
    private MillRecipes recipes() { return machine.table(level); }

    public static void serverTick(Level level, BlockPos pos, BlockState blockState, ProcessingBlockEntity mill) {
        // O(1) per tick; returns immediately while nothing is stored and nothing arrives.
        if (!mill.spill.isEmpty()) {
            for (MillState.Stack stack : mill.spill) mill.drop(stack);
            mill.spill.clear();
            mill.markDirty();
        }
        if (!mill.machine.enabled()) {
            // Switched off in the config: keeps its items, does nothing, shows DISABLED, and tells clients
            // once that it stands still (no turning rotor, no drips).
            if (mill.driven || mill.turning || mill.working) {
                mill.driven = false;
                mill.sentDriven = false;
                mill.turning = false;
                mill.working = false;
                mill.turnStep = 0;
                level.sendBlockUpdated(pos, blockState, blockState, Block.UPDATE_CLIENTS);
            }
            return;
        }
        boolean worked = mill.working;
        long gameTime = level.getGameTime();
        int delivered = mill.intake.draw(gameTime);
        // Below the machine's minimum the shaft turns it not at all (the hand mill and saw bench have none). The
        // minimum is checked against the force (the power times the gears before it), the work rate follows the power.
        int power = MillState.acceptedPower(mill.intake.lastForce(), mill.machine.minPower());
        if (power == 0) delivered = 0;
        boolean drivenNow = power > 0;
        if (delivered == 0 && !drivenNow && !mill.turning && !mill.working && !mill.driven && mill.state.rotation() <= 0) {
            return;
        }
        MillRecipes recipes = mill.recipes();
        boolean changed = delivered > 0 && mill.state.addRotation(delivered) > 0;
        int inputBefore = mill.state.inputCount();
        if (mill.state.advance(recipes, drivenNow ? GearStage.speedFor(mill.intake.lastRate(), mill.intake.lastStage()) : 1)) {
            // Nothing is inserted during advance: the drop in input counts the completed operations.
            int completed = Math.max(0, inputBefore - mill.state.inputCount());
            if (completed > 0 && mill.machine == JonaCraftIndustry.SAW_BENCH_MACHINE) mill.shedDust(completed);
            changed = true;
            // A quiet grind while work progresses, rate-limited and never right after a crank sound.
            if (worked && gameTime - mill.lastGrindSound >= GRIND_SOUND_INTERVAL) {
                mill.lastGrindSound = gameTime;
                // A slight random pitch so repeated strokes do not sound mechanical, as vanilla does for blocks.
                level.playSound(null, pos, mill.machine.workSound(), SoundSource.BLOCKS, mill.machine.workVolume(),
                        mill.machine.workPitch() * (0.92f + 0.16f * level.random.nextFloat()));
            }
        }
        if (changed) mill.markDirty();
        mill.driven = drivenNow;
        mill.turntable(level, pos, drivenNow ? GearStage.speedFor(mill.intake.lastRate(), mill.intake.lastStage()) : 1);
        mill.syncMotion(false);
    }

    /**
     * The hand mill's turntable: while it turns (momentum, or a shaft delivering) what stands on top is carried
     * round, at the rate of its speed step ({@link TurntableRule}). The step and the two switches are synced
     * to clients, which carry the local player themselves (a player moves on the client).
     */
    private void turntable(Level level, BlockPos pos, int speedStep) {
        boolean on = machine == JonaCraftIndustry.HAND_MILL_MACHINE && IndustryConfig.features().turntable();
        boolean view = on && IndustryConfig.features().turntableView();
        int step = on && (state.rotation() > 0 || driven) ? speedStep : 0;
        if (step > 0) Turntable.carryAll(level, pos, step);
        // Clients only need the step that changes the turning speed (capped), and a fluctuating power must not
        // cost a block update per tick: changes between the two speeds are sent at most once per interval.
        int shown = TurntableRule.shownStep(step);
        long now = level.getGameTime();
        if (on != turnOn || view != turnView || TurntableRule.syncNow(shown, turnStep, now - lastTurnSync)) {
            turnStep = shown;
            turnOn = on;
            turnView = view;
            lastTurnSync = now;
            turnSyncs++;
            level.sendBlockUpdated(pos, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    /** Speed step of the turntable (0: not turning or switched off); on the client what the server sent. */
    public int turntableStep() { return turnOn ? turnStep : 0; }

    /** How many turntable block updates this mill sent since it was loaded (diagnosis for the debug command). */
    int turntableSyncs() { return turnSyncs; }

    /** Whether the carried player's camera turns as well ({@code turntable.rotate_player_view}); synced. */
    public boolean turntableView() { return turnView; }

    /**
     * Sawdust piles: every few sawn logs one layer on one of the eight horizontal neighbours (see
     * {@link DebrisRule}). At most eight block reads and one block write; neighbours in unloaded chunks
     * count as blocked, so no chunk is ever loaded for this.
     */
    private void shedDust(int completed) {
        DebrisRule.Settings settings = IndustryConfig.debris();
        if (!settings.accumulation() || level == null || level.isClientSide) return;
        dustCount = Math.min(DebrisRule.MAX_LOGS_PER_LAYER, dustCount + completed);
        if (dustCount < settings.logsPerLayer()) return;
        dustCount = 0;
        int[] neighbours = new int[DebrisRule.NEIGHBOURS];
        BlockState pile = JonaCraftIndustry.SAWDUST_PILE.defaultBlockState();
        for (int i = 0; i < DebrisRule.NEIGHBOURS; i++) {
            BlockPos at = worldPosition.offset(DebrisRule.OFFSETS[i][0], 0, DebrisRule.OFFSETS[i][1]);
            neighbours[i] = DebrisRule.BLOCKED;
            if (!level.hasChunkAt(at)) continue;
            BlockState there = level.getBlockState(at);
            if (there.is(JonaCraftIndustry.SAWDUST_PILE)) neighbours[i] = there.getValue(SnowLayerBlock.LAYERS);
            else if (there.isAir() && pile.canSurvive(level, at)) neighbours[i] = DebrisRule.FREE;
        }
        int chosen = DebrisRule.choose(neighbours, dustCursor, settings.maxLayers());
        if (chosen < 0) return;
        dustCursor = (chosen + 1) % DebrisRule.NEIGHBOURS;
        BlockPos at = worldPosition.offset(DebrisRule.OFFSETS[chosen][0], 0, DebrisRule.OFFSETS[chosen][1]);
        level.setBlock(at, pile.setValue(SnowLayerBlock.LAYERS, DebrisRule.grown(neighbours[chosen])), Block.UPDATE_ALL);
    }

    /**
     * Client only: a few debris particles while the synced Working flag is set. Vanilla's particle setting
     * applies inside {@code addParticle}; the particle option is cached and rebuilt only when the input changes.
     */
    public static void clientTick(Level level, BlockPos pos, BlockState blockState, ProcessingBlockEntity machine) {
        if (!machine.working) return;
        RandomSource random = level.random;
        // Performance profile: thin the particles out (render.particle_every; 1 = every roll as before).
        int every = IndustryConfig.clientDetail().particleEvery();
        if (every > 1 && random.nextInt(every) != 0) return;
        if (machine.machine == JonaCraftIndustry.SCREW_PRESS_MACHINE) {
            // A drop of oil now and then from the spout at the front of the basin.
            if (random.nextInt(6) != 0 || !blockState.hasProperty(ProcessingBlock.FACING)) return;
            Direction front = blockState.getValue(ProcessingBlock.FACING);
            level.addParticle(OIL_DRIP, pos.getX() + 0.5 + front.getStepX() * 0.5, pos.getY() + 0.18,
                    pos.getZ() + 0.5 + front.getStepZ() * 0.5, 0.0, 0.0, 0.0);
            return;
        }
        boolean saw = machine.machine == JonaCraftIndustry.SAW_BENCH_MACHINE;
        if (random.nextInt(saw ? 3 : 4) != 0) return;
        double x = pos.getX() + 0.5;
        double z = pos.getZ() + 0.5;
        if (saw) {
            // Chips and dust thrown off the blade just above the table, falling over the edge of the bench.
            if (sawdustParticle == null) sawdustParticle = new ItemParticleOption(ParticleTypes.ITEM, new ItemStack(JonaCraftIndustry.SAWDUST));
            ParticleOptions particle = random.nextInt(3) == 0 ? machine.inputParticle() : sawdustParticle;
            level.addParticle(particle == null ? sawdustParticle : particle,
                    x + (random.nextDouble() - 0.5) * 0.3, pos.getY() + 0.68, z + (random.nextDouble() - 0.5) * 0.3,
                    (random.nextDouble() - 0.5) * 0.12, 0.06 + random.nextDouble() * 0.05, (random.nextDouble() - 0.5) * 0.12);
        } else {
            // A small puff of whatever is being ground, out of the gap between the millstones.
            ParticleOptions particle = machine.inputParticle();
            if (particle == null) {
                if (flourParticle == null) flourParticle = new ItemParticleOption(ParticleTypes.ITEM, new ItemStack(JonaCraftIndustry.FLOUR));
                particle = flourParticle;
            }
            double angle = random.nextDouble() * Math.PI * 2.0;
            double cos = Math.cos(angle);
            double sin = Math.sin(angle);
            level.addParticle(particle, x + cos * 0.4, pos.getY() + 0.5, z + sin * 0.4,
                    cos * 0.04, 0.03 + random.nextDouble() * 0.03, sin * 0.04);
        }
    }

    /** Particle of the current input item, cached per input id; null without input. */
    private ParticleOptions inputParticle() {
        String id = state.inputId();
        if (id.isEmpty()) return null;
        if (!id.equals(particleInputId)) {
            Item item = itemOf(id);
            particleInputId = id;
            particleInput = item == null ? null : new ItemParticleOption(ParticleTypes.ITEM, new ItemStack(item));
        }
        return particleInput;
    }

    /** Sends the block entity to clients when the motion flags changed, or always when {@code force} is set. */
    private void syncMotion(boolean force) {
        boolean nowTurning = state.rotation() > 0 || driven;
        boolean nowWorking = nowTurning && state.canWork(recipes());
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

    private boolean accepts(ItemStack stack) {
        return !stack.isEmpty() && stack.getComponentsPatch().isEmpty()
                && recipes().find(idOf(stack.getItem())).isPresent();
    }

    private boolean acceptsVessel(ItemStack stack) {
        return machine.usesVessels() && !stack.isEmpty() && stack.getComponentsPatch().isEmpty()
                && recipes().isVessel(idOf(stack.getItem()));
    }

    /**
     * One item from a chute or belt: through any face but the bottom, into the input or (vessels) the
     * vessel slot, only while there is room for it. Never takes part of it and never drops anything.
     */
    @Override public boolean receive(ItemStack one, Direction face, boolean simulate) {
        if (one.isEmpty() || face == Direction.DOWN || !machine.enabled()) return false;
        boolean vessel = acceptsVessel(one);
        if (!vessel && !accepts(one)) return false;
        container.reconcileAll();
        String id = idOf(one.getItem());
        if (MillSlots.capacity(state, vessel ? MillSlots.VESSEL : MillSlots.INPUT, id, true, recipes()) < 1) return false;
        if (simulate) return true;
        int accepted = vessel ? state.insertVessel(id, 1, recipes()) : state.insert(id, 1, recipes());
        if (accepted < 1) return false;
        markDirty();
        return true;
    }

    /** Quick-insert of the held stack: into the input, or into the vessel slot for vessels. */
    void insertFrom(Player player, ItemStack held) {
        boolean vessel = acceptsVessel(held);
        if (!vessel && !accepts(held)) return;
        container.reconcileAll();
        int accepted = vessel ? state.insertVessel(idOf(held.getItem()), held.getCount(), recipes())
                : state.insert(idOf(held.getItem()), held.getCount(), recipes());
        if (accepted > 0) {
            held.shrink(accepted);
            markDirty();
            player.displayClientMessage(statusLine(), true);
        } else {
            player.displayClientMessage(Component.translatable(machine.key("message", "input_blocked")), true);
        }
    }

    /**
     * Crank by using the block: shows the status, why the machine is (not) working and how to open the
     * screen in the action bar. A machine that cannot be cranked only shows the status.
     */
    void crank(Player player) {
        crank();
        player.displayClientMessage(statusLine().append(" - ")
                .append(Component.translatable(machine.key("message", "open_hint"))), true);
    }

    /** The reason first, then the numbers: {@code <reason> | <in>, <out>, <progress>, momentum}. */
    MutableComponent statusLine() {
        return reason().append(" | ").append(status());
    }

    /** One crank interaction, from the block or from the screen's crank button; ignored where not crankable. */
    void crank() {
        if (!machine.crankable() || !machine.enabled()) return;
        if (state.crank()) {
            markDirty();
            if (level != null) {
                level.playSound(null, worldPosition, machine.crankSound(), SoundSource.BLOCKS, 0.4f, machine.crankPitch());
                lastGrindSound = level.getGameTime();
            }
            syncMotion(true);
        }
    }

    @Override public Component getDisplayName() {
        return Component.translatable(machine.key("container", ""));
    }

    @Override public AbstractContainerMenu createMenu(int containerId, Inventory inventory, Player player) {
        return new ProcessingMenu(machine, containerId, inventory, this, menuData, this::crank);
    }

    /** Drops all slots exactly once; the state is emptied before the block entity is removed. */
    void dropContents() {
        if (level == null || level.isClientSide) return;
        container.reconcileAll();
        container.forget();
        drop(state.takeOutput());
        drop(state.takeExtra(MillState.MAX_STACK));
        drop(state.takeInput());
        drop(state.takeVessel(MillState.MAX_STACK));
        for (MillState.Stack stack : spill) drop(stack);
        spill.clear();
        markDirty();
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
        return Component.translatable(machine.key("message", "status"),
                state.inputCount(), state.outputCount(), state.progressPercent(recipes()), state.rotation());
    }

    private StatusFacts cachedFacts = StatusFacts.NONE;
    private long cachedFactsAt = Long.MIN_VALUE;

    /** {@link #facts()} for the menu sync: each of its six fields asks, so it is worked out once per game tick. */
    private StatusFacts menuFacts() {
        long now = level == null ? Long.MIN_VALUE : level.getGameTime();
        if (now != cachedFactsAt || level == null) {
            cachedFacts = facts();
            cachedFactsAt = now;
        }
        return cachedFacts;
    }

    /** The numbers behind the status text; the line values come from the leases the sources granted. */
    StatusFacts facts() {
        if (level == null) return StatusFacts.NONE;
        return StatusFacts.of(intake, level.getGameTime(), state, recipes(), machine.minPower());
    }

    /**
     * Why the machine is or is not working, decided the same way for every machine. Server side it uses the
     * shaft power of the last tick.
     */
    public MachineStatus machineStatus() {
        if (!machine.enabled()) return MachineStatus.DISABLED;
        MachineStatus status = state.status(recipes(), intake.lastForce(), machine.minPower());
        // Gears that contradict each other: nothing arrives, and that is the reason to name (not "no rotation").
        if (status == MachineStatus.NO_ROTATION && level != null && intake.jammed(level.getGameTime())) {
            return MachineStatus.GEAR_CONFLICT;
        }
        return status;
    }

    /**
     * {@link #machineStatus()} as text; "too slow" names the power arriving and the power needed. A full
     * output with no chute below to take it away adds a hint how to carry it off.
     */
    MutableComponent reason() {
        Item input = itemOf(state.inputId());
        MutableComponent text = reason(machineStatus(), facts(), input == null ? Component.empty() : input.getDescription(), false);
        if (outputHint()) text.append(" - ").append(Component.translatable("status." + JonaCraftIndustry.MOD_ID + ".output_full.hint"));
        return text;
    }

    /** Output full and no chute below that could take it out (onto a belt or into a chest). */
    boolean outputHint() {
        return level != null && machineStatus() == MachineStatus.OUTPUT_FULL
                && !(level.getBlockEntity(worldPosition.below()) instanceof ChuteBlockEntity);
    }

    /**
     * The status as text. "Too slow" names what the machine gets against what it needs and the line behind it
     * ("Too slow: gets 1, needs 6 (line: 4 power, 3 belts, 1 machine)"); "needs more input" names the item and
     * the counts. {@code compact} gives the short forms for the screen's title row ("Gets 1, needs 6").
     */
    public static MutableComponent reason(MachineStatus status, StatusFacts facts, Component inputName, boolean compact) {
        String key = "status." + JonaCraftIndustry.MOD_ID + "." + status.key();
        if (status == MachineStatus.TOO_SLOW && facts.gear() != 0) {
            // Behind a gear the number that falls short is the force, so the text names it, with the power and stage behind it.
            if (compact) return Component.translatable(key + ".gear.short", facts.got(), facts.needs());
            return Component.translatable(key + ".gear", facts.got(), facts.needs(), facts.power(), facts.gear(),
                    facts.supply(), beltsText(facts), countText("machines", facts.machines()));
        }
        if (status == MachineStatus.TOO_SLOW) {
            if (compact) return Component.translatable(key + ".short", facts.got(), facts.needs());
            return Component.translatable(key, facts.got(), facts.needs(), facts.supply(),
                    beltsText(facts), countText("machines", facts.machines()));
        }
        if (status == MachineStatus.MORE_INPUT && facts.needInput() > 0) {
            if (compact) return Component.translatable(key + ".short", facts.needInput(), facts.have());
            return Component.translatable(key, facts.needInput(), inputName, facts.have());
        }
        // The full text says why and what to do; the short label ("Gear conflict") stays for the cramped title row.
        if (status == MachineStatus.GEAR_CONFLICT && !compact) return Component.translatable(key + ".hint");
        // "Needs more input" without a number to name (a stale facts record): the plain "no input" text.
        if (status == MachineStatus.MORE_INPUT) return Component.translatable("status." + JonaCraftIndustry.MOD_ID + "." + MachineStatus.NO_INPUT.key());
        return Component.translatable(key);
    }

    /** "no belts" / "1 belt using 1 power" / "20 belts using 2 power". */
    private static MutableComponent beltsText(StatusFacts facts) {
        String key = "status." + JonaCraftIndustry.MOD_ID + ".belts." + StatusFacts.beltsKey(facts.belts());
        return facts.belts() <= 0 ? Component.translatable(key) : Component.translatable(key, facts.belts(), facts.beltCost());
    }

    /** "3 belts" / "1 machine": the noun follows the count. */
    private static MutableComponent countText(String noun, int count) {
        return Component.translatable("status." + JonaCraftIndustry.MOD_ID + "." + noun + "." + StatusFacts.plural(count), count);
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

    /** Marks the chunk as changed without touching the container view. */
    private void markDirty() { super.setChanged(); }

    /**
     * Also the container's "contents changed" notification: callers that edited a handed-out stack in place
     * (hoppers, transfer API) announce it here, so the edits are applied to the state first.
     */
    @Override public void setChanged() {
        container.reconcileAll();
        super.setChanged();
    }

    @Override public void setLevel(Level newLevel) {
        super.setLevel(newLevel);
        // Loading happens before the world (and its recipes) is known; finish the sanitizing now.
        state.settle(recipes());
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        container.reconcileAll();
        CompoundTag mill = new CompoundTag();
        for (Map.Entry<String, Object> entry : state.save().entrySet()) {
            if (entry.getValue() instanceof String text) mill.putString(entry.getKey(), text);
            else if (entry.getValue() instanceof Integer number) mill.putInt(entry.getKey(), number);
        }
        tag.put("Mill", mill);
        tag.putBoolean(WORKING_KEY, working);
        if (dustCount > 0 || dustCursor > 0) {
            CompoundTag dust = new CompoundTag();
            dust.putInt("count", dustCount);
            dust.putInt("cursor", dustCursor);
            tag.put(DUST_KEY, dust);
        }
        tag.putBoolean(DRIVEN_KEY, driven);
        CompoundTag turntable = new CompoundTag();
        turntable.putBoolean("On", turnOn);
        turntable.putBoolean("View", turnView);
        turntable.putInt("Step", turnStep);
        tag.put(TURNTABLE_KEY, turntable);
        // Diagnostic only (shown by /data get, like a shaft's Power): the shaft power arriving and the
        // status it leads to; never loaded.
        tag.putInt("Power", intake.lastRate());
        tag.putInt("Force", intake.lastForce());
        tag.putInt("Gear", intake.lastStage());
        if (level != null) {
            tag.putString("Status", machineStatus().key());
            // Diagnostic only, for /data get (never loaded): the numbers the status text names. what the line supplies and who shares it.
            StatusFacts facts = facts();
            tag.putInt("Needs", facts.needs());
            tag.putInt("LineSupply", facts.supply());
            tag.putInt("LineMachines", facts.machines());
            tag.putInt("LineBelts", facts.belts());
            tag.putInt("LineBeltCost", facts.beltCost());
        }
        if (!spill.isEmpty()) {
            // Saved before it could be dropped: keep it for the next load.
            ListTag list = new ListTag();
            for (MillState.Stack stack : spill) {
                CompoundTag entry = new CompoundTag();
                entry.putString("id", stack.id());
                entry.putInt("count", stack.count());
                list.add(entry);
            }
            tag.put(SPILL_KEY, list);
        }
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
        // Sanitizes ranges and drops ids that are malformed or no longer registered. Data of schema 1
        // (no by-product slot, no seed) loads unchanged; the missing seed is derived from the position.
        // Without a world the recipes are unknown: progress is then only bounded here and settled in setLevel.
        // Counts are clamped to each item's own stack size; what older data held beyond that is set aside
        // and dropped at the block on the next tick, never deleted.
        state = MillState.load(data, level == null ? null : recipes(), id -> itemOf(id) != null, Machine::maxStack);
        spill.clear();
        spill.addAll(MillState.overflow(data, id -> itemOf(id) != null, Machine::maxStack));
        if (tag.contains(SPILL_KEY, Tag.TAG_LIST)) {
            ListTag saved = tag.getList(SPILL_KEY, Tag.TAG_COMPOUND);
            for (int i = 0; i < saved.size() && spill.size() < MAX_SPILL; i++) {
                String id = saved.getCompound(i).getString("id");
                int count = Math.max(0, Math.min(MillState.MAX_STACK, saved.getCompound(i).getInt("count")));
                if (count > 0 && MillState.isValidId(id) && itemOf(id) != null) spill.add(new MillState.Stack(id, count));
            }
        }
        if (state.seed() == 0) state.setSeed(seedFor(worldPosition));
        CompoundTag dust = tag.getCompound(DUST_KEY); // empty for older data: both values start at zero
        dustCount = DebrisRule.clamp(dust.getInt("count"), 0, DebrisRule.MAX_LOGS_PER_LAYER);
        dustCursor = Math.floorMod(dust.getInt("cursor"), DebrisRule.NEIGHBOURS);
        container.forget();
        // Synced values: the server recomputes them on its next tick; a client reads them as sent. Older data has none.
        CompoundTag turntable = tag.getCompound(TURNTABLE_KEY);
        turnOn = !turntable.contains("On") || turntable.getBoolean("On");
        turnView = turntable.getBoolean("View");
        turnStep = Math.max(0, Math.min(MillState.MAX_SPEED, turntable.getInt("Step")));
        boolean wasDriven = tag.getBoolean(DRIVEN_KEY);
        // The flags are trusted only as far as they are possible; the server corrects them on its next tick.
        turning = state.rotation() > 0 || wasDriven;
        working = turning && tag.getBoolean(WORKING_KEY);
        motion.setDriven(level != null && level.isClientSide && wasDriven);
        if (level != null && level.isClientSide) motion.syncAt(level.getGameTime(), state.rotation(), working);
        else motion.sync(state.rotation(), working);
    }

    // ------------------------------------------------------------------ container (menu, hoppers, transfer API)

    @Override public int[] getSlotsForFace(Direction side) { return side == Direction.DOWN ? OUTPUT_SLOTS : INPUT_SLOTS; }

    @Override public boolean canPlaceItemThroughFace(int slot, ItemStack stack, Direction side) {
        return MillSlots.canInsert(slot, side == Direction.DOWN) && canPlaceItem(slot, stack);
    }

    @Override public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction side) {
        return MillSlots.canExtract(slot, side == Direction.DOWN);
    }

    @Override public int getContainerSize() { return container.getContainerSize(); }
    @Override public boolean isEmpty() { return container.isEmpty(); }
    @Override public ItemStack getItem(int slot) { return container.getItem(slot); }
    @Override public ItemStack removeItem(int slot, int amount) { return container.removeItem(slot, amount); }
    @Override public ItemStack removeItemNoUpdate(int slot) { return container.removeItemNoUpdate(slot); }
    @Override public void setItem(int slot, ItemStack stack) { container.setItem(slot, stack); }
    /** The container-wide bound; each item is further limited to its own stack size by the state. */
    @Override public int getMaxStackSize() { return MillState.MAX_STACK; }
    @Override public boolean stillValid(Player player) { return Container.stillValidBlockEntity(this, player); }
    @Override public boolean canPlaceItem(int slot, ItemStack stack) {
        return slot == MillSlots.INPUT ? accepts(stack) : slot == MillSlots.VESSEL && acceptsVessel(stack);
    }
    /** Deliberately keeps the contents: this view never deletes items; breaking the block drops them. */
    @Override public void clearContent() { }

    /**
     * The slot view. It owns no items: every read builds a stack from {@link MillState} and every write is
     * converted by {@link MillSlots} into a validated state change.
     *
     * <p>Vanilla code either calls {@code setItem}/{@code removeItem} or edits the stack returned by
     * {@code getItem} in place and then calls {@code setChanged}. For the second style the view remembers the
     * stack it handed out ({@code mirror}) and what that stack showed ({@code seen}); the difference is applied
     * to the state at the next call. Like a vanilla container, {@code removeItem} splits from the handed-out
     * stack, so a caller that puts a taken item back by restoring the count (a hopper whose target was full)
     * is understood. Items that cannot be stored are dropped at the block, never deleted.
     */
    private final class MillContainer {
        private final ItemStack[] mirror = new ItemStack[MillSlots.SIZE];
        private final MillState.Stack[] seen = new MillState.Stack[MillSlots.SIZE];

        MillContainer() { forget(); }

        /** Discards handed-out stacks without applying them; used when the state was replaced or emptied. */
        void forget() {
            for (int slot = 0; slot < MillSlots.SIZE; slot++) clear(slot);
        }

        void reconcileAll() {
            for (int slot = 0; slot < MillSlots.SIZE; slot++) reconcile(slot);
        }

        private void clear(int slot) {
            mirror[slot] = null;
            seen[slot] = MillState.Stack.EMPTY;
        }

        private boolean valid(int slot) { return slot >= 0 && slot < MillSlots.SIZE; }

        /** Applies "the slot should now hold {@code wanted}" relative to what the caller last saw. */
        private void apply(int slot, ItemStack wanted) {
            MillState.Stack before = seen[slot];
            MillState.Stack after = describe(wanted);
            boolean plain = wanted.getComponentsPatch().isEmpty();
            clear(slot);
            int rejected;
            int missing = 0;
            boolean grows = !after.isEmpty() && (before.isEmpty() || before.id().equals(after.id()))
                    && after.count() > before.count();
            if (slot != MillSlots.INPUT && slot != MillSlots.VESSEL && plain && grows) {
                // Something taken from a take-only slot comes back.
                int returned = after.count() - before.count();
                rejected = returned - MillSlots.giveBack(state, slot, after.id(), returned, Machine.maxStack(after.id()));
            } else {
                MillSlots.Result result = MillSlots.replace(state, slot, before, after, plain, recipes());
                rejected = result.rejected().count();
                missing = result.missing();
            }
            if (rejected > 0 && level != null && !level.isClientSide) {
                // The copy keeps the components of a refused stack.
                Containers.dropItemStack(level, worldPosition.getX() + 0.5, worldPosition.getY() + 1.0,
                        worldPosition.getZ() + 0.5, wanted.copyWithCount(rejected));
            }
            if (missing > 0) {
                JonaCraftCore.LOGGER.warn("{} at {} could not cover {} removed item(s) in slot {}",
                        machine.name(), worldPosition, missing, slot);
            }
            markDirty();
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

        int getContainerSize() { return MillSlots.SIZE; }

        boolean isEmpty() {
            return state.inputCount() <= 0 && state.outputCount() <= 0 && state.extraCount() <= 0 && state.vesselCount() <= 0;
        }

        ItemStack getItem(int slot) {
            if (!valid(slot)) return ItemStack.EMPTY;
            reconcile(slot);
            MillState.Stack now = MillSlots.view(state, slot);
            if (mirror[slot] == null || !now.equals(seen[slot])) {
                mirror[slot] = toItemStack(now);
                seen[slot] = describe(mirror[slot]);
            }
            return mirror[slot];
        }

        ItemStack removeItem(int slot, int amount) {
            if (!valid(slot) || amount <= 0) return ItemStack.EMPTY;
            reconcile(slot);
            MillState.Stack current = MillSlots.view(state, slot);
            Item item = current.isEmpty() ? null : itemOf(current.id());
            if (item == null) return ItemStack.EMPTY;
            MillState.Stack taken = MillSlots.remove(state, slot, amount);
            // Keep the handed-out stack in step, exactly as a split from it would.
            ItemStack handedOut = mirror[slot];
            if (handedOut != null && handedOut.getCount() >= taken.count() && describe(handedOut).equals(current)) {
                handedOut.shrink(taken.count());
                seen[slot] = describe(handedOut);
            } else {
                clear(slot);
            }
            markDirty();
            return new ItemStack(item, taken.count());
        }

        ItemStack removeItemNoUpdate(int slot) { return removeItem(slot, MillState.MAX_STACK); }

        void setItem(int slot, ItemStack stack) {
            if (!valid(slot)) return;
            // An in-place edit of the handed-out stack followed by setItem with that same stack is one change.
            if (mirror[slot] != null && mirror[slot] != stack) reconcile(slot);
            apply(slot, stack);
        }
    }
}
