package io.github.codingjona.jonacraft.building.flush;

import com.mojang.brigadier.CommandDispatcher;
import io.github.codingjona.jonacraft.building.JonaCraftBuilding;
import io.github.codingjona.jonacraft.building.logic.FlushRules;
import io.github.codingjona.jonacraft.building.logic.FlushRules.Family;
import io.github.codingjona.jonacraft.building.logic.FlushRules.Verdict;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import io.github.codingjona.jonacraft.building.LowSupport;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Flush floor coverings. One code path for placement (Fabric {@code UseBlockCallback}) and the debug command:
 * {@link #eligibility}, {@link #cover}, {@link #uncover}.
 */
public final class FlushFloor {
    public static final TagKey<Block> NEVER_COVER = TagKey.create(Registries.BLOCK, id("never_cover"));
    /** Allow tag: blocks that fail a soft rule (random ticks, falling, not occluding) but may be covered. */
    public static final TagKey<Block> ALWAYS_COVER = TagKey.create(Registries.BLOCK, id("always_cover"));
    public static final CoveredBlock COVERED_BLOCK = Registry.register(BuiltInRegistries.BLOCK, id("covered_block"),
            new CoveredBlock(CoveredBlock.defaultProperties()));
    /** See-through twin for originals that do not occlude (glass). */
    public static final CoveredBlock COVERED_CLEAR = Registry.register(BuiltInRegistries.BLOCK,
            id("covered_block_clear"), new CoveredBlock.Clear(CoveredBlock.clearProperties()));
    public static final BlockEntityType<CoveredBlockEntity> COVERED_BLOCK_ENTITY = Registry.register(
            BuiltInRegistries.BLOCK_ENTITY_TYPE, id("covered_block"),
            BlockEntityType.Builder.of(CoveredBlockEntity::new, COVERED_BLOCK, COVERED_CLEAR).build(null));

    public static volatile FlushRules.Config config = FlushRules.Config.DEFAULTS;

    private FlushFloor() {
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(JonaCraftBuilding.MOD_ID, path);
    }

    public static void register() {
        UseBlockCallback.EVENT.register(FlushFloor::onUseBlock);
        ServerTickEvents.END_SERVER_TICK.register(server -> CoveredBlockEntity.runPending());
        CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> command(dispatcher));
    }

    /** Covering family of a block, {@code null} when it is not a floor covering. */
    public static Family familyOf(Block block) {
        ResourceLocation key = BuiltInRegistries.BLOCK.getKey(block);
        return FlushRules.family(key.getNamespace(), key.getPath(),
                block.defaultBlockState().is(BlockTags.WOOL_CARPETS));
    }

    private static boolean occludes(Level level, BlockPos pos, BlockState s) {
        return s.canOcclude() && s.isSolidRender(level, pos);
    }

    public static Verdict eligibility(Level level, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        return FlushRules.decide(s.isAir(), s.getBlock() instanceof CoveredBlock, s.hasBlockEntity(),
                s.isCollisionShapeFullBlock(level, pos), occludes(level, pos, s),
                s.is(NEVER_COVER), s.is(ALWAYS_COVER), s.getBlock() instanceof FallingBlock, s.isRandomlyTicking(),
                s.getDestroySpeed(level, pos) < 0, s.is(BlockTags.DRAGON_IMMUNE) || s.is(BlockTags.WITHER_IMMUNE),
                s.getBlock().getExplosionResistance());
    }

    /** Result of a cover attempt; {@code verdict} explains an ineligible target. */
    public enum Outcome {
        COVERED, DISABLED, NOT_A_COVERING, INELIGIBLE
    }

    /** Replaces the full block at {@code pos} with a covered block. Server side only. */
    public static Outcome cover(Level level, BlockPos pos, BlockState covering) {
        Family family = familyOf(covering.getBlock());
        if (family == null) {
            return Outcome.NOT_A_COVERING;
        }
        if (!config.allows(family)) {
            return Outcome.DISABLED;
        }
        if (eligibility(level, pos) != Verdict.OK) {
            return Outcome.INELIGIBLE;
        }
        BlockState original = level.getBlockState(pos);
        CoveredBlock.Kind kind = switch (family) {
            case CARPET -> CoveredBlock.Kind.CARPET;
            case MOSS -> CoveredBlock.Kind.MOSS;
            case PANEL -> CoveredBlock.Kind.PANEL;
        };
        CoveredBlock block = occludes(level, pos, original) ? COVERED_BLOCK : COVERED_CLEAR;
        level.setBlock(pos, block.defaultBlockState().setValue(CoveredBlock.KIND, kind)
                .setValue(CoveredBlock.LIGHT, Math.max(0, Math.min(15, original.getLightEmission()))), Block.UPDATE_ALL);
        if (level.getBlockEntity(pos) instanceof CoveredBlockEntity be) {
            be.set(original, covering);
        }
        SoundType sound = covering.getSoundType();
        level.playSound(null, pos, sound.getPlaceSound(), SoundSource.BLOCKS, (sound.getVolume() + 1) / 2,
                sound.getPitch() * 0.8f);
        return Outcome.COVERED;
    }

    /** Restores the original block; drops the covering on top when {@code drop}. Returns the covering or null. */
    public static BlockState uncover(Level level, BlockPos pos, boolean drop) {
        if (!(level.getBlockEntity(pos) instanceof CoveredBlockEntity be)) {
            return null;
        }
        BlockState original = be.original();
        BlockState covering = be.covering();
        level.setBlock(pos, original, Block.UPDATE_ALL);
        // A peeled falling block checks its support again (FallingBlock.onPlace schedules the tick; stated explicitly
        // so the behaviour does not depend on that implementation detail).
        if (original.getBlock() instanceof FallingBlock) {
            level.scheduleTick(pos, original.getBlock(), 2);
        }
        if (drop) {
            Block.popResourceFromFace(level, pos, Direction.UP, new ItemStack(covering.getBlock()));
        }
        SoundType sound = covering.getSoundType();
        level.playSound(null, pos, sound.getBreakSound(), SoundSource.BLOCKS, (sound.getVolume() + 1) / 2,
                sound.getPitch() * 0.8f);
        return covering;
    }

    /**
     * Right-click with a covering on the TOP face of an eligible block. Both sides compute the same decision from
     * synced data (tags, block states) and the local config; the client only answers SUCCESS (no prediction), the
     * server changes the world. Sneaking always gives vanilla placement.
     */
    private static InteractionResult onUseBlock(Player player, Level level, net.minecraft.world.InteractionHand hand,
            net.minecraft.world.phys.BlockHitResult hit) {
        if (player.isSpectator() || player.isSecondaryUseActive() || hit.getDirection() != Direction.UP) {
            return InteractionResult.PASS;
        }
        ItemStack stack = player.getItemInHand(hand);
        if (!(stack.getItem() instanceof BlockItem item)) {
            return InteractionResult.PASS;
        }
        Family family = familyOf(item.getBlock());
        if (family == null || !config.allows(family)) {
            return InteractionResult.PASS;
        }
        BlockPos pos = hit.getBlockPos();
        if (!player.mayUseItemAt(pos, Direction.UP, stack) || !level.mayInteract(player, pos)
                || eligibility(level, pos) != Verdict.OK) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (cover(level, pos, item.getBlock().defaultBlockState()) == Outcome.COVERED
                && !player.getAbilities().instabuild) {
            stack.shrink(1);
        }
        return InteractionResult.SUCCESS;
    }

    private static void command(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("jonacraft_building")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("cover")
                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .then(Commands.argument("covering", ResourceLocationArgument.id())
                                        .executes(ctx -> {
                                            BlockPos pos = BlockPosArgument.getLoadedBlockPos(ctx, "pos");
                                            ResourceLocation coveringId = ResourceLocationArgument.getId(ctx,
                                                    "covering");
                                            Level level = ctx.getSource().getLevel();
                                            Block covering = BuiltInRegistries.BLOCK.getOptional(coveringId)
                                                    .orElse(null);
                                            BlockState before = level.getBlockState(pos);
                                            Verdict verdict = eligibility(level, pos);
                                            Outcome outcome = covering == null ? Outcome.NOT_A_COVERING
                                                    : cover(level, pos, covering.defaultBlockState());
                                            String msg = "[jonacraft_building] cover " + pos.toShortString() + " "
                                                    + BuiltInRegistries.BLOCK.getKey(before.getBlock()) + " with "
                                                    + coveringId + ": " + outcome + " (" + verdict + ")";
                                            if (outcome == Outcome.COVERED) {
                                                ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                                                return 1;
                                            }
                                            ctx.getSource().sendFailure(Component.literal(msg));
                                            return 0;
                                        }))))
                .then(Commands.literal("info")
                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .executes(ctx -> {
                                    BlockPos pos = BlockPosArgument.getLoadedBlockPos(ctx, "pos");
                                    Level level = ctx.getSource().getLevel();
                                    BlockState s = level.getBlockState(pos);
                                    String stored = level.getBlockEntity(pos) instanceof CoveredBlockEntity be
                                            ? " original=" + BuiltInRegistries.BLOCK.getKey(be.original().getBlock())
                                                    + " covering=" + BuiltInRegistries.BLOCK.getKey(
                                                            be.covering().getBlock())
                                            : "";
                                    String msg = "[jonacraft_building] info " + pos.toShortString() + " "
                                            + BuiltInRegistries.BLOCK.getKey(s.getBlock()) + stored
                                            + " eligibility=" + eligibility(level, pos)
                                            + " zombieSpawnOnTop=" + s.isValidSpawn(level, pos, EntityType.ZOMBIE)
                                            + " blastResistance=" + s.getBlock().getExplosionResistance()
                                            + " light=" + s.getLightEmission();
                                    ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                                    return 1;
                                })))
                .then(Commands.literal("seat")
                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .executes(ctx -> {
                                    BlockPos pos = BlockPosArgument.getLoadedBlockPos(ctx, "pos");
                                    Level level = ctx.getSource().getLevel();
                                    BlockState s = level.getBlockState(pos);
                                    long before = LowSupport.analyses();
                                    double first = LowSupport.seatOffset(s, level, pos);
                                    long mid = LowSupport.analyses();
                                    double again = 0;
                                    for (int i = 0; i < 1000; i++) {
                                        again = LowSupport.seatOffset(s, level, pos);
                                    }
                                    long after = LowSupport.analyses();
                                    String msg = "[jonacraft_building] seat " + pos.toShortString() + " "
                                            + BuiltInRegistries.BLOCK.getKey(s.getBlock()) + " offset=" + first
                                            + " analyses(first)=" + (mid - before) + " analyses(next 1000)="
                                            + (after - mid) + " repeat=" + again;
                                    ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                                    return 1;
                                })))
                .then(Commands.literal("uncover")
                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .executes(ctx -> {
                                    BlockPos pos = BlockPosArgument.getLoadedBlockPos(ctx, "pos");
                                    Level level = ctx.getSource().getLevel();
                                    BlockState covering = uncover(level, pos, true);
                                    String msg = "[jonacraft_building] uncover " + pos.toShortString() + ": "
                                            + (covering == null ? "NOT_COVERED"
                                                    : "restored " + BuiltInRegistries.BLOCK.getKey(
                                                            level.getBlockState(pos).getBlock()) + ", dropped "
                                                            + BuiltInRegistries.BLOCK.getKey(covering.getBlock()));
                                    if (covering != null) {
                                        ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                                        return 1;
                                    }
                                    ctx.getSource().sendFailure(Component.literal(msg));
                                    return 0;
                                }))));
    }
}
