package io.github.codingjona.jonacraft.building.client;

import io.github.codingjona.jonacraft.building.flush.CoveredBlockEntity;
import io.github.codingjona.jonacraft.building.flush.FlushFloor;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.blockview.v2.FabricBlockView;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.rendering.v1.ColorProviderRegistry;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** Client side of the flush floor: the chunk-meshed covered-block model and tint delegation. */
public final class JonaCraftBuildingClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        // Every state of the covered block uses the same dynamic model; no blockstate/model JSON is loaded for it.
        ModelLoadingPlugin.register(plugin -> {
            for (Block block : List.of(FlushFloor.COVERED_BLOCK, FlushFloor.COVERED_CLEAR)) {
                plugin.registerBlockStateResolver(block, context -> {
                    CoveredModel model = new CoveredModel();
                    for (BlockState state : context.block().getStateDefinition().getPossibleStates()) {
                        context.setModel(state, model);
                    }
                });
            }
        });
        // Tinted quads of the original (e.g. a tinted stone variant from a resource pack) use the original's colour.
        ColorProviderRegistry.BLOCK.register((state, level, pos, tintIndex) -> {
            if (level == null || pos == null
                    || !(((FabricBlockView) level).getBlockEntityRenderData(pos) instanceof CoveredBlockEntity.Data d)) {
                return -1;
            }
            return Minecraft.getInstance().getBlockColors().getColor(d.original(), level, pos, tintIndex);
        }, FlushFloor.COVERED_BLOCK, FlushFloor.COVERED_CLEAR);
    }
}
