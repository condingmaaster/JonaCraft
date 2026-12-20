package io.github.codingjona.jonacraft.industry;

import io.github.codingjona.jonacraft.industry.logic.IndustryIds;
import io.github.codingjona.jonacraft.industry.logic.PowerGauge;
import io.github.codingjona.jonacraft.industry.logic.RotationIntake;
import io.github.codingjona.jonacraft.industry.logic.SpinMotion;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * What one power gauge shows. It is a {@link RotationReceiver} like a shaft, so the sources' once-a-second
 * evaluation hands it the power on the line and the number of machines that line reaches; the gauge never
 * walks the network itself. The server tick is O(1): it reads its leases and tells clients only when the
 * reading changed. The reading is written to the tag only because that tag is the client update (and for
 * {@code /data get}); a loaded value is clamped and replaced on the next tick.
 */
public final class PowerGaugeBlockEntity extends BlockEntity implements RotationReceiver {
    private static final String POWER_KEY = "Power";
    private static final String SOURCES_KEY = "Sources";
    private static final String MACHINES_KEY = "Machines";
    private static final String BELTS_KEY = "Belts";
    private static final String UNMET_NEED_KEY = "UnmetNeed";
    private static final String UNMET_GETS_KEY = "UnmetGets";
    private static final String ENABLED_KEY = "Enabled";
    private static final String GEAR_KEY = "Gear";
    private static final String UNMET_GEAR_KEY = "UnmetGear";
    private static final String JAM_KEY = "Jam";
    private static final String LIMIT_KEY = "Limit";

    private final RotationIntake intake = new RotationIntake();
    /** Client side: the turning axle through the gauge and the eased needle; advanced by the renderer only. */
    private final SpinMotion motion = new SpinMotion();
    private final PowerGauge.Needle needle = new PowerGauge.Needle();
    private PowerGauge.Reading reading = new PowerGauge.Reading(0, 0, 0);
    private boolean enabled = true;

    public PowerGaugeBlockEntity(BlockPos pos, BlockState state) {
        super(JonaCraftIndustry.POWER_GAUGE_ENTITY, pos, state);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, PowerGaugeBlockEntity gauge) {
        PowerGauge.Reading now = PowerGauge.Reading.of(gauge.intake, level.getGameTime());
        boolean on = IndustryConfig.features().enabled(IndustryIds.FEATURE_GAUGE);
        if (now.equals(gauge.reading) && on == gauge.enabled) return;
        gauge.reading = now;
        gauge.enabled = on;
        level.sendBlockUpdated(pos, state, state, Block.UPDATE_CLIENTS);
    }

    @Override public RotationIntake rotationIntake() { return intake; }

    public PowerGauge.Reading reading() { return reading; }

    /** False when the gauge is switched off in the config: it still passes rotation on but shows nothing. */
    public boolean enabled() { return enabled; }

    public SpinMotion motion() { return motion; }

    public PowerGauge.Needle needle() { return needle; }

    /**
     * The action-bar text: power, rotation units per machine-tick, turns per minute, sources and machines.
     * Behind a gear it also names the force and the gear stage; a line with gears that contradict each other
     * or a gear past the limit says so at the end.
     */
    MutableComponent readingText() {
        if (!enabled) return Component.translatable("message." + JonaCraftIndustry.MOD_ID + ".power_gauge.disabled");
        String key = "message." + JonaCraftIndustry.MOD_ID + ".power_gauge.reading" + (reading.gear() != 0 ? ".gear" : "");
        MutableComponent text = reading.gear() != 0
                ? Component.translatable(key, reading.power(), reading.force(), reading.gear(), reading.rotationUnits(),
                        reading.rpm(), reading.sources(), reading.machines(), reading.share(), reading.belts(), reading.beltCharge())
                : Component.translatable(key, reading.power(), reading.rotationUnits(), reading.rpm(), reading.sources(),
                        reading.machines(), reading.share(), reading.belts(), reading.beltCharge());
        // One more line when a machine on the line is below its minimum: which need is not met.
        if (reading.unmet()) {
            text.append(" | ").append(reading.unmetGear() != 0
                    ? Component.translatable("message." + JonaCraftIndustry.MOD_ID + ".power_gauge.unmet.gear",
                            reading.unmetNeed(), reading.unmetGets(), reading.unmetGear())
                    : Component.translatable("message." + JonaCraftIndustry.MOD_ID + ".power_gauge.unmet",
                            reading.unmetNeed(), reading.unmetGets()));
        }
        if (reading.jam()) text.append(" | ").append(Component.translatable("status." + JonaCraftIndustry.MOD_ID + ".gear_conflict.hint"));
        if (reading.limit()) text.append(" | ").append(Component.translatable("status." + JonaCraftIndustry.MOD_ID + ".gear_limit"));
        return text;
    }

    @Override public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveCustomOnly(registries);
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt(POWER_KEY, reading.power());
        tag.putInt(SOURCES_KEY, reading.sources());
        tag.putInt(MACHINES_KEY, reading.machines());
        tag.putInt(BELTS_KEY, reading.belts());
        tag.putInt(UNMET_NEED_KEY, reading.unmetNeed());
        tag.putInt(UNMET_GETS_KEY, reading.unmetGets());
        tag.putBoolean(ENABLED_KEY, enabled);
        tag.putInt(GEAR_KEY, reading.gear());
        tag.putInt(UNMET_GEAR_KEY, reading.unmetGear());
        tag.putBoolean(JAM_KEY, reading.jam());
        tag.putBoolean(LIMIT_KEY, reading.limit());
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        // The record clamps every value to its bounds.
        reading = new PowerGauge.Reading(tag.getInt(POWER_KEY), tag.getInt(SOURCES_KEY), tag.getInt(MACHINES_KEY),
                tag.getInt(BELTS_KEY), tag.getInt(UNMET_NEED_KEY), tag.getInt(UNMET_GETS_KEY), tag.getInt(GEAR_KEY),
                tag.getInt(UNMET_GEAR_KEY), tag.getBoolean(JAM_KEY), tag.getBoolean(LIMIT_KEY));
        enabled = !tag.contains(ENABLED_KEY) || tag.getBoolean(ENABLED_KEY);
        motion.setPower(reading.power(), reading.gear());
        needle.setPower(enabled ? reading.force() : 0);
    }
}
