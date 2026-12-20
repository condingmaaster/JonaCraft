package io.github.codingjona.jonacraft.building.flush;

import io.github.codingjona.jonacraft.building.JonaCraftBuilding;
import io.github.codingjona.jonacraft.building.logic.FlushRules;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * Holds the original full block and the covering of a {@link CoveredBlock}. Saved as {@code Original} and
 * {@code Covering} block-state compounds ({@code NbtUtils.writeBlockState}); unknown or invalid ids fall back to stone
 * and white carpet. The same data goes to the client in the update tag; a change re-meshes the chunk section.
 */
public class CoveredBlockEntity extends BlockEntity {
    public static final BlockState FALLBACK_ORIGINAL = Blocks.STONE.defaultBlockState();
    public static final BlockState FALLBACK_COVERING = Blocks.WHITE_CARPET.defaultBlockState();

    /** Immutable snapshot handed to the chunk mesher via Fabric's block-entity render data. */
    public record Data(BlockState original, BlockState covering, double thickness) {
    }

    private Data data = new Data(FALLBACK_ORIGINAL, FALLBACK_COVERING, 1 / 16.0);

    public CoveredBlockEntity(BlockPos pos, BlockState state) {
        super(FlushFloor.COVERED_BLOCK_ENTITY, pos, state);
    }

    public Data data() {
        return data;
    }

    public BlockState original() {
        return data.original;
    }

    public BlockState covering() {
        return data.covering;
    }

    /** Sets both states (server side), saves and syncs. */
    public void set(BlockState original, BlockState covering) {
        data = new Data(original, covering, thicknessOf(covering));
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_ALL);
        }
    }

    /** Covering thickness from its own shape; 1/16 when the shape is not a flat full layer. */
    public static double thicknessOf(BlockState covering) {
        List<AABB> parts = covering.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).toAabbs();
        double[][] boxes = new double[parts.size()][];
        for (int i = 0; i < boxes.length; i++) {
            AABB b = parts.get(i);
            boxes[i] = new double[] {b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ};
        }
        double t = FlushRules.thickness(boxes);
        return Double.isNaN(t) ? 1 / 16.0 : t;
    }

    /** Entities with a wrong light level, found while attaching to a level; worked off by the server tick. */
    private static final Queue<CoveredBlockEntity> PENDING = new ConcurrentLinkedQueue<>();

    /**
     * Covered blocks saved before the {@code light} property existed load with light 0. When the entity is attached
     * to a server level with a wrong light it is queued; {@link #runPending} corrects the state at the end of the
     * tick. Nothing here touches the chunk (it is still loading, and a block tick scheduled now would be dropped).
     */
    @Override
    public void clearRemoved() {
        super.clearRemoved();
        BlockState state = getBlockState();
        if (level instanceof ServerLevel && state.hasProperty(CoveredBlock.LIGHT)
                && FlushRules.correctedLight(state.getValue(CoveredBlock.LIGHT), data.original.getLightEmission()) >= 0) {
            PENDING.add(this);
        }
    }

    /** Server tick: corrects the queued entities. One that is not loaded yet stays queued; removed ones are dropped. */
    static void runPending() {
        int n = PENDING.size();
        for (int i = 0; i < n; i++) {
            CoveredBlockEntity be = PENDING.poll();
            if (be == null || be.isRemoved() || be.level == null) {
                continue;
            }
            if (!be.level.isLoaded(be.worldPosition)) {
                PENDING.add(be);
                continue;
            }
            be.correctLight();
        }
    }

    /** Applies {@link FlushRules#correctedLight}; returns true when the state was changed. */
    boolean correctLight() {
        if (isRemoved() || level == null || level.isClientSide || !level.isLoaded(worldPosition)) {
            return false;
        }
        BlockState state = level.getBlockState(worldPosition);
        if (!state.hasProperty(CoveredBlock.LIGHT) || level.getBlockEntity(worldPosition) != this) {
            return false;
        }
        int wanted = FlushRules.correctedLight(state.getValue(CoveredBlock.LIGHT), data.original.getLightEmission());
        if (wanted < 0) {
            return false;
        }
        level.setBlock(worldPosition, state.setValue(CoveredBlock.LIGHT, wanted), Block.UPDATE_CLIENTS);
        return true;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.put("Original", NbtUtils.writeBlockState(data.original));
        tag.put("Covering", NbtUtils.writeBlockState(data.covering));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        HolderGetter<Block> blocks = registries.lookupOrThrow(Registries.BLOCK);
        BlockState original = read(blocks, tag, "Original", FALLBACK_ORIGINAL);
        BlockState covering = read(blocks, tag, "Covering", FALLBACK_COVERING);
        if (original.hasBlockEntity() || original.getBlock() instanceof CoveredBlock) {
            original = FALLBACK_ORIGINAL;
        }
        if (FlushFloor.familyOf(covering.getBlock()) == null) {
            covering = FALLBACK_COVERING;
        }
        data = new Data(original, covering, thicknessOf(covering));
        if (level != null && level.isClientSide) {
            // New data from the server: rebuild the chunk mesh of this section.
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_IMMEDIATE);
        }
    }

    private static BlockState read(HolderGetter<Block> blocks, CompoundTag tag, String key, BlockState fallback) {
        if (!tag.contains(key, CompoundTag.TAG_COMPOUND)) {
            return fallback;
        }
        CompoundTag state = tag.getCompound(key);
        BlockState read = NbtUtils.readBlockState(blocks, state);
        // readBlockState answers air for an unknown id.
        if (read.isAir()) {
            JonaCraftBuilding.LOG.warn("[jonacraft_building] covered block: unknown {} '{}', using {}", key,
                    state.getString("Name"), BuiltInRegistries.BLOCK.getKey(fallback.getBlock()));
            return fallback;
        }
        return read;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    /** Fabric block-view API: snapshot read by the client model while meshing. */
    @Override
    public Object getRenderData() {
        return data;
    }
}
