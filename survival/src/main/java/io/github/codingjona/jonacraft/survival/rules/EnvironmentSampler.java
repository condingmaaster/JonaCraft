package io.github.codingjona.jonacraft.survival.rules;

import io.github.codingjona.jonacraft.survival.logic.PlayerSurvival;
import io.github.codingjona.jonacraft.survival.logic.SurvivalConfig;
import io.github.codingjona.jonacraft.survival.logic.SurvivalStep;
import io.github.codingjona.jonacraft.survival.logic.TemperatureModel;
import io.github.codingjona.jonacraft.survival.mixin.BiomeAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * Reads the temperature inputs from the world at one position. Cost per call (per player per sample): one biome
 * lookup (vanilla caches the temperature), two sky-light reads, one heightmap read for rain, two fluid reads and
 * four armour slots. The heat scan reads at most {@link #SCAN_READS} block states and runs only when it can matter
 * (cold without it, or sitting) and at most every {@link #HEAT_SCAN_TICKS} ticks; it skips unloaded chunks and never
 * loads one.
 */
public final class EnvironmentSampler {
    private EnvironmentSampler() {}

    public static final int SCAN_RADIUS_XZ = 3;
    public static final int SCAN_RADIUS_Y = 2;
    /** 7 x 5 x 7. */
    public static final int SCAN_READS = (2 * SCAN_RADIUS_XZ + 1) * (2 * SCAN_RADIUS_Y + 1) * (2 * SCAN_RADIUS_XZ + 1);
    public static final int HEAT_SCAN_TICKS = 40;

    /** Inputs plus facts the inspect command prints. */
    public record Sample(TemperatureModel.Inputs inputs, boolean nearCampfire, int blockReads, boolean scanned) {}

    /** Heat scan result: strongest heat level and whether a lit campfire is in range (rest). */
    public record Heat(int level, boolean campfire, int reads) {}

    /**
     * Samples at {@code feet}. With a state, the wet timer and the cached heat scan are updated; {@code player}
     * (may be null for a probe) contributes armour and Fire Resistance.
     */
    public static Sample sample(ServerLevel level, BlockPos feet, Player player, PlayerSurvival state,
                                SurvivalConfig cfg, int ticks, boolean sitting, boolean forceScan) {
        BlockPos head = feet.above();
        Holder<Biome> biome = level.getBiome(feet);
        float temperature = ((BiomeAccessor) (Object) biome.value()).jonacraftSurvival$temperature(feet)
                + SeasonBridge.temperatureOffset(level);
        boolean sky = level.canSeeSky(head);
        boolean night = level.isNight();
        boolean rain = level.isRainingAt(head);
        boolean snow = level.isRaining() && sky && biome.value().getPrecipitationAt(head) == Biome.Precipitation.SNOW
                && level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, head)
                .getY() <= head.getY();
        boolean heavy = snow || (rain && level.isThundering());
        boolean inWater = level.getFluidState(feet).is(FluidTags.WATER) || level.getFluidState(head).is(FluidTags.WATER);
        boolean exposed = rain || inWater;
        boolean wet = state != null ? SurvivalStep.updateWet(state, exposed, ticks) : exposed;
        int leather = 0;
        int metal = 0;
        boolean fireRes = false;
        if (player != null) {
            for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
                    EquipmentSlot.FEET}) {
                ItemStack worn = player.getItemBySlot(slot);
                if (worn.is(SurvivalTags.WARM_CLOTHING)) {
                    leather++;
                } else if (worn.is(SurvivalTags.HOT_CLOTHING)) {
                    metal++;
                }
            }
            fireRes = player.hasEffect(MobEffects.FIRE_RESISTANCE);
        }
        boolean active = !cfg.overworldOnly() || level.dimension() == Level.OVERWORLD;
        TemperatureModel.Inputs noHeat = new TemperatureModel.Inputs(temperature, feet.getY(), sky, night, rain, heavy,
                wet, inWater, 0, leather, metal, fireRes, active);
        int reads = 0;
        int heat;
        boolean campfire;
        boolean scanned = false;
        boolean wanted = sitting || (active && TemperatureModel.heatMatters(noHeat, cfg));
        if (state == null) {
            Heat h = wanted || forceScan ? scanHeat(level, feet) : new Heat(0, false, 0);
            heat = h.level();
            campfire = h.campfire();
            reads = h.reads();
            scanned = wanted || forceScan;
        } else {
            state.heatAge += ticks;
            if ((wanted && state.heatAge >= HEAT_SCAN_TICKS) || forceScan) {
                Heat h = scanHeat(level, feet);
                state.heat = h.level() | (h.campfire() ? 0x100 : 0);
                state.heatAge = 0;
                reads = h.reads();
                scanned = true;
            } else if (!wanted) {
                state.heat = 0; // nothing to warm; the next cold sample scans again
                state.heatAge = HEAT_SCAN_TICKS;
            }
            heat = state.heat & 0xFF;
            campfire = (state.heat & 0x100) != 0;
        }
        TemperatureModel.Inputs inputs = new TemperatureModel.Inputs(temperature, feet.getY(), sky, night, rain, heavy,
                wet, inWater, heat, leather, metal, fireRes, active);
        return new Sample(inputs, campfire, reads, scanned);
    }

    /** At most {@link #SCAN_READS} block reads in already loaded chunks; stops early at the strongest source. */
    public static Heat scanHeat(ServerLevel level, BlockPos center) {
        BlockPos min = center.offset(-SCAN_RADIUS_XZ, -SCAN_RADIUS_Y, -SCAN_RADIUS_XZ);
        BlockPos max = center.offset(SCAN_RADIUS_XZ, SCAN_RADIUS_Y, SCAN_RADIUS_XZ);
        // Never load chunks: the box spans at most 2x2 chunks, all must already be loaded.
        for (int cx = min.getX() >> 4; cx <= max.getX() >> 4; cx++) {
            for (int cz = min.getZ() >> 4; cz <= max.getZ() >> 4; cz++) {
                if (!level.getChunkSource().hasChunk(cx, cz)) {
                    return new Heat(0, false, 0);
                }
            }
        }
        int best = 0;
        boolean campfire = false;
        int reads = 0;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int dy = -SCAN_RADIUS_Y; dy <= SCAN_RADIUS_Y; dy++) {
            for (int dx = -SCAN_RADIUS_XZ; dx <= SCAN_RADIUS_XZ; dx++) {
                for (int dz = -SCAN_RADIUS_XZ; dz <= SCAN_RADIUS_XZ; dz++) {
                    m.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                    BlockState s = level.getBlockState(m);
                    reads++;
                    if (s.isAir() || !lit(s)) {
                        continue;
                    }
                    if (s.is(SurvivalTags.CAMPFIRES)) {
                        campfire = true;
                    }
                    if (s.is(SurvivalTags.HEAT_STRONG)) {
                        best = TemperatureModel.HEAT_STRONG;
                    } else if (s.is(SurvivalTags.HEAT_WEAK)) {
                        best = Math.max(best, TemperatureModel.HEAT_WEAK);
                    }
                    if (best == TemperatureModel.HEAT_STRONG && campfire) {
                        return new Heat(best, true, reads);
                    }
                }
            }
        }
        return new Heat(best, campfire, reads);
    }

    /** Blocks with a LIT property count only while lit (campfires, furnaces); others (fire, lava) always. */
    static boolean lit(BlockState s) {
        return !s.hasProperty(BlockStateProperties.LIT) || s.getValue(BlockStateProperties.LIT);
    }
}
