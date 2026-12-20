package io.github.codingjona.jonacraft.building.flush;

import com.mojang.serialization.MapCodec;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;

/**
 * A full block whose top is a floor covering: original block lowered by the covering's thickness plus the covering,
 * one block high in total. Full cube collision, occlusion and top face (default block properties), so everything can
 * be placed on it; redstone conductor like a full block. Break speed and drops come from the stored original block;
 * sound and map colour from the covering kind (what you walk on). Not pushable (block entity + {@code BLOCK}).
 */
public class CoveredBlock extends BaseEntityBlock {
    public static final MapCodec<CoveredBlock> CODEC = simpleCodec(CoveredBlock::new);
    public static final EnumProperty<Kind> KIND = EnumProperty.create("kind", Kind.class);
    /** Light level of the original (glowstone, sea lantern, ...), copied at covering time so the floor keeps glowing. */
    public static final IntegerProperty LIGHT = IntegerProperty.create("light", 0, 15);

    /** Covering kind kept in the block state so sound and map colour need no block-entity lookup. */
    public enum Kind implements StringRepresentable {
        CARPET(SoundType.WOOL, MapColor.WOOL),
        MOSS(SoundType.MOSS_CARPET, MapColor.COLOR_GREEN),
        PANEL(SoundType.WOOD, MapColor.WOOD);

        final SoundType sound;
        final MapColor color;

        Kind(SoundType sound, MapColor color) {
            this.sound = sound;
            this.color = color;
        }

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public CoveredBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(KIND, Kind.CARPET).setValue(LIGHT, 0));
    }

    public static Properties defaultProperties() {
        return Properties.of()
                .strength(1.5f, 6.0f)
                .mapColor(state -> state.getValue(KIND).color)
                .pushReaction(PushReaction.BLOCK)
                .lightLevel(state -> state.getValue(LIGHT))
                // Like a vanilla carpet (whose collision blocks the spawn box): no mobs spawn on a covered floor.
                .isValidSpawn((state, level, pos, type) -> false)
                .noLootTable();
    }

    /**
     * Properties of the see-through twin ({@link Clear}) used when the original does not occlude (glass): neighbours
     * draw their faces towards it, light and skylight pass, it is no redstone conductor and does not suffocate.
     */
    public static Properties clearProperties() {
        return defaultProperties()
                .noOcclusion()
                .isRedstoneConductor((state, level, pos) -> false)
                .isSuffocating((state, level, pos) -> false)
                .isViewBlocking((state, level, pos) -> false);
    }

    /** Twin of the covered block for non-occluding originals; same behaviour, glass-like occlusion and light. */
    public static class Clear extends CoveredBlock {
        public static final MapCodec<Clear> CODEC = simpleCodec(Clear::new);

        public Clear(Properties properties) {
            super(properties);
        }

        @Override
        protected MapCodec<? extends BaseEntityBlock> codec() {
            return CODEC;
        }

        @Override
        protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
            return true;
        }

        @Override
        protected float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) {
            return 1.0f;
        }
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(KIND, LIGHT);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CoveredBlockEntity(pos, state);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public SoundType getSoundType(BlockState state) {
        return state.getValue(KIND).sound;
    }

    /** Mining speed of the original block (tool tier, efficiency, haste) – also decides the correct tool. */
    @Override
    protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
        return original(level, pos).getDestroyProgress(player, level, pos);
    }

    /**
     * Breaking (player, {@code setblock ... destroy}, explosion): the covering always drops; the original block drops
     * its own loot table with the same tool context, but only if the tool is right for it — vanilla gates that in
     * {@code hasCorrectToolForDrops} on the broken state, which here is the covered block.
     */
    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        List<ItemStack> drops = new ArrayList<>();
        if (params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof CoveredBlockEntity covered) {
            BlockState original = covered.original();
            ItemStack tool = params.getOptionalParameter(LootContextParams.TOOL);
            // Players need the right tool for the original (vanilla gates this on the broken state, which here is the
            // covered block); explosions and /setblock ... destroy drop like vanilla does for the original.
            boolean byPlayer = params.getOptionalParameter(LootContextParams.THIS_ENTITY) instanceof Player;
            boolean toolOk = !byPlayer || !original.requiresCorrectToolForDrops()
                    || (tool != null && tool.isCorrectToolForDrops(original));
            drops.add(new ItemStack(covered.covering().getBlock()));
            if (toolOk) {
                drops.addAll(original.getDrops(params));
            }
        }
        return drops;
    }

    /**
     * Break particles and sound: vanilla's level event 2001 ({@code Block.spawnDestroyParticles}) with the ORIGINAL
     * state's id, so the client spawns the original block's particles ({@code ParticleEngine.destroy} picks the sprite
     * from that state's model). The model of the covered block itself has no position to know the original.
     */
    @Override
    protected void spawnDestroyParticles(Level level, Player player, BlockPos pos, BlockState state) {
        level.levelEvent(player, 2001, pos, Block.getId(original(level, pos)));
    }

    /**
     * Experience of the original (ores) for a player break with the right tool. {@code spawnAfterBreak} has no block
     * entity, but {@code playerDestroy} still receives it; the original's {@code spawnAfterBreak} applies its own
     * silk-touch check ({@code DropExperienceBlock.tryDropExperience}).
     */
    @Override
    public void playerDestroy(Level level, Player player, BlockPos pos, BlockState state, BlockEntity blockEntity,
            ItemStack tool) {
        super.playerDestroy(level, player, pos, state, blockEntity, tool);
        if (level instanceof ServerLevel server && blockEntity instanceof CoveredBlockEntity covered) {
            BlockState original = covered.original();
            if (!original.requiresCorrectToolForDrops() || tool.isCorrectToolForDrops(original)) {
                original.spawnAfterBreak(server, pos, tool, true);
            }
        }
    }

    /** Sneak + right-click with an empty hand peels the covering off and restores the original block. */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
            BlockHitResult hit) {
        if (!player.isSecondaryUseActive() || !player.mayBuild()) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide) {
            FlushFloor.uncover(level, pos, !player.getAbilities().instabuild);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        return new ItemStack(original(level, pos).getBlock());
    }

    static BlockState original(BlockGetter level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof CoveredBlockEntity covered
                ? covered.original() : CoveredBlockEntity.FALLBACK_ORIGINAL;
    }
}
