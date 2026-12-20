package io.github.codingjona.jonacraft.building;

import io.github.codingjona.jonacraft.building.logic.BuildingConfig;
import io.github.codingjona.jonacraft.building.logic.SeatCache;
import io.github.codingjona.jonacraft.building.logic.SupportMath;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.BaseTorchBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.SkullBlock;
import net.minecraft.world.level.block.SupportType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Minecraft-side glue of the low-support rule. All entry points return the vanilla answer when the rule is off. */
public final class LowSupport {
    public static final TagKey<Block> OBJECTS = tag("low_support_objects");
    public static final TagKey<Block> NEVER = tag("never_support");
    static volatile BuildingConfig config = BuildingConfig.DEFAULTS;

    private LowSupport() {
    }

    private static TagKey<Block> tag(String path) {
        return TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(JonaCraftBuilding.MOD_ID, path));
    }

    public static BuildingConfig config() {
        return config;
    }

    static String kind(Block block) {
        if (block instanceof LanternBlock) {
            return "lantern";
        }
        if (block instanceof BaseTorchBlock) {
            return "torch";
        }
        if (block instanceof CandleBlock) {
            return "candle";
        }
        if (block instanceof FlowerPotBlock) {
            return "flower_pot";
        }
        if (block instanceof SkullBlock) {
            return "head";
        }
        return "other";
    }

    /**
     * Cheap class pre-filter for the hot shape and offset paths, which run for every block in the world: only the
     * block classes this module can seat reach the tag lookup. Blocks added to the tag by a datapack still get the
     * relaxed support rule through their own survival check, but are only seated if they are one of these classes.
     */
    public static boolean mayBeSeated(Block block) {
        return block instanceof LanternBlock || block instanceof BaseTorchBlock || block instanceof CandleBlock
                || block instanceof FlowerPotBlock || block instanceof SkullBlock;
    }

    /**
     * Seat offset of the flame/smoke particles of the torch or candle whose {@code animateTick} is running right now.
     * Set at the head of {@code animateTick} (client render thread only, synchronous) and read by the particle hooks.
     */
    public static double flameDy;

    /** Called at the head of torch/candle {@code animateTick}; cheap class check first. */
    public static void beginFlames(BlockState state, BlockGetter level, BlockPos pos) {
        flameDy = mayBeSeated(state.getBlock()) ? seatOffset(state, level, pos) : 0;
    }

    /** Whether the rule may apply to this object state at all (tag, config, standing lanterns only). */
    public static boolean applies(BlockState object) {
        BuildingConfig c = config;
        if (!c.enabled() || !object.is(OBJECTS)) {
            return false;
        }
        if (object.hasProperty(LanternBlock.HANGING) && object.getValue(LanternBlock.HANGING)) {
            return false;
        }
        return c.allows(kind(object.getBlock()));
    }

    /** Analysis of the block below {@code pos}; {@code null} when it never supports by this rule. */
    private static SupportMath.Result analyse(BlockState object, BlockGetter level, BlockPos pos) {
        BlockPos belowPos = pos.below();
        BlockState below = level.getBlockState(belowPos);
        // Objects never support objects (also keeps the shape lookup below free of recursion).
        if (below.isAir() || below.is(OBJECTS) || below.is(NEVER)) {
            return null;
        }
        VoxelShape surface = below.getShape(level, belowPos);
        if (surface.isEmpty()) {
            return null;
        }
        List<AABB> parts = surface.toAabbs();
        double[][] boxes = new double[parts.size()][];
        for (int i = 0; i < boxes.length; i++) {
            AABB b = parts.get(i);
            boxes[i] = new double[] {b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ};
        }
        AABB own = object.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).bounds();
        return SupportMath.analyse(boxes, new double[] {own.minX, own.minZ, own.maxX, own.maxZ});
    }

    /** Extra survival answer used only after vanilla said no. */
    public static boolean survivesOnLowSupport(BlockState object, BlockGetter level, BlockPos pos) {
        if (!applies(object)) {
            return false;
        }
        SupportMath.Result r = analyse(object, level, pos);
        return r != null && r.supported(config.minTopCoverage());
    }

    /**
     * Downward seat offset (≤ 0) for an object standing on a low surface, 0 whenever vanilla already supports the
     * object at the block boundary or the rule does not hold.
     */
    public static double seatOffset(BlockState object, BlockGetter level, BlockPos pos) {
        if (!config.seating() || !applies(object)) {
            return 0;
        }
        BlockPos belowPos = pos.below();
        BlockState below = level.getBlockState(belowPos);
        if (!SeatCache.cacheable(below.hasBlockEntity(), below.hasOffsetFunction())) {
            return computeSeatOffset(object, level, pos, below);
        }
        double cached = SEATS.lookup(object, below);
        if (!Double.isNaN(cached)) {
            return cached;
        }
        return SEATS.store(object, below, computeSeatOffset(object, level, pos, below));
    }

    /**
     * Seat offsets per (object state, support state). The result depends only on those two states, the config and
     * the tags, as long as the support's outline does not depend on its position ({@link SeatCache#cacheable}).
     * Cleared when the config is set and on every tag reload (server start, /reload, client tag sync).
     */
    static final SeatCache<BlockState> SEATS = new SeatCache<>(4096);

    public static void clearCache() {
        SEATS.clear();
    }

    /** Number of uncached support analyses so far (test/debug hook). */
    public static long analyses() {
        return SEATS.computations();
    }

    private static double computeSeatOffset(BlockState object, BlockGetter level, BlockPos pos, BlockState below) {
        BlockPos belowPos = pos.below();
        if (below.is(OBJECTS) || below.isFaceSturdy(level, belowPos, Direction.UP, SupportType.CENTER)) {
            return 0;
        }
        SupportMath.Result r = analyse(object, level, pos);
        return r != null && r.supported(config.minTopCoverage()) ? r.seatOffset() : 0;
    }
}
