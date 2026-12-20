package io.github.codingjona.jonacraft.building.client;

import io.github.codingjona.jonacraft.building.flush.CoveredBlockEntity;
import io.github.codingjona.jonacraft.building.logic.FlushRules;
import java.util.Collection;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.blockview.v2.FabricBlockView;
import net.fabricmc.fabric.api.renderer.v1.RendererAccess;
import net.fabricmc.fabric.api.renderer.v1.material.BlendMode;
import net.fabricmc.fabric.api.renderer.v1.material.RenderMaterial;
import net.fabricmc.fabric.api.renderer.v1.mesh.MutableQuadView;
import net.fabricmc.fabric.api.renderer.v1.model.FabricBakedModel;
import net.fabricmc.fabric.api.renderer.v1.render.RenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.Material;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ModelState;
import net.minecraft.client.resources.model.UnbakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Chunk-meshed model of the covered block (Fabric Renderer API). While the section is meshed it reads the block
 * entity's render data (original state, covering state, thickness t) and emits
 * <ul>
 *   <li>the original block's own model through a quad transform that drops its top face and clips every side quad
 *       to the height 1 − t, re-interpolating the texture coordinates (the side texture is cut, not squashed);</li>
 *   <li>the covering's own model moved up by 1 − t, without its bottom face, top face culled against the block
 *       above like a normal full block.</li>
 * </ul>
 * No block-entity renderer, no per-frame cost: the result is part of the static chunk mesh.
 */
final class CoveredModel implements UnbakedModel, BakedModel, FabricBakedModel {
    private static final float EPS = 1.0E-4f;
    private TextureAtlasSprite particle;

    // ------------------------------------------------------------------ unbaked
    @Override
    public Collection<ResourceLocation> getDependencies() {
        return List.of();
    }

    @Override
    public void resolveParents(Function<ResourceLocation, UnbakedModel> resolver) {
    }

    @Override
    public BakedModel bake(ModelBaker baker, Function<Material, TextureAtlasSprite> sprites, ModelState state) {
        particle = sprites.apply(new Material(TextureAtlas.LOCATION_BLOCKS,
                ResourceLocation.withDefaultNamespace("block/stone")));
        return this;
    }

    // ------------------------------------------------------------------ Fabric renderer
    @Override
    public boolean isVanillaAdapter() {
        return false;
    }

    @Override
    public void emitBlockQuads(BlockAndTintGetter level, BlockState state, BlockPos pos,
            Supplier<RandomSource> random, RenderContext context) {
        CoveredBlockEntity.Data data = ((FabricBlockView) level).getBlockEntityRenderData(pos)
                instanceof CoveredBlockEntity.Data d ? d
                : new CoveredBlockEntity.Data(CoveredBlockEntity.FALLBACK_ORIGINAL,
                        CoveredBlockEntity.FALLBACK_COVERING, 1 / 16.0);
        float h = (float) (1.0 - data.thickness());
        var shaper = Minecraft.getInstance().getBlockRenderer();

        // Indigo/Sodium draw every quad in the render layer of the COVERED block's own state unless the quad's material
        // says otherwise, so each part carries the layer of the block it really is (glass: translucent, ...).
        BlendMode originalMode = blendModeOf(data.original());
        BlendMode coveringMode = blendModeOf(data.covering());
        context.pushTransform(quad -> clipOriginal(quad, h) && withBlendMode(quad, originalMode));
        context.bakedModelConsumer().accept(shaper.getBlockModel(data.original()), data.original());
        context.popTransform();

        context.pushTransform(quad -> liftCovering(quad, h) && withBlendMode(quad, coveringMode));
        context.bakedModelConsumer().accept(shaper.getBlockModel(data.covering()), data.covering());
        context.popTransform();
    }

    /** Fabric blend mode matching the chunk render layer of a block state (solid, cutout, cutout mipped, translucent). */
    static BlendMode blendModeOf(BlockState state) {
        return BlendMode.fromRenderLayer(ItemBlockRenderTypes.getChunkRenderType(state));
    }

    /** Keeps the quad's material and sets only its blend mode; the quad is kept (returns true). */
    private static boolean withBlendMode(MutableQuadView quad, BlendMode mode) {
        RenderMaterial material = quad.material();
        if (mode != BlendMode.DEFAULT && material.blendMode() != mode) {
            // A launcher without a renderer implementation: keep the plain quad rather than fail.
            var renderer = RendererAccess.INSTANCE.getRenderer();
            if (renderer != null) {
                quad.material(renderer.materialFinder().copyFrom(material).blendMode(mode).find());
            }
        }
        return true;
    }

    static boolean clipOriginal(MutableQuadView q, float h) {
        Direction face = q.nominalFace();
        if (face == Direction.UP) {
            return false; // hidden under the covering
        }
        if (face == Direction.DOWN) {
            return true;
        }
        boolean above = false;
        float minX = 1, maxX = 0, minZ = 1, maxZ = 0;
        for (int i = 0; i < 4; i++) {
            above |= q.y(i) > h + EPS;
            minX = Math.min(minX, q.x(i));
            maxX = Math.max(maxX, q.x(i));
            minZ = Math.min(minZ, q.z(i));
            maxZ = Math.max(maxZ, q.z(i));
        }
        if (!above) {
            return true;
        }
        boolean useX = maxX - minX >= maxZ - minZ;
        float[] s = new float[4];
        float[] y = new float[4];
        float[] u = new float[4];
        float[] v = new float[4];
        boolean allAbove = true;
        for (int i = 0; i < 4; i++) {
            s[i] = useX ? q.x(i) : q.z(i);
            y[i] = q.y(i);
            u[i] = q.u(i);
            v[i] = q.v(i);
            allAbove &= y[i] > h - EPS;
        }
        if (allAbove) {
            return false; // a horizontal detail entirely inside the covering layer
        }
        float[] cu = FlushRules.affineFit(s, y, u);
        float[] cv = FlushRules.affineFit(s, y, v);
        for (int i = 0; i < 4; i++) {
            if (y[i] > h) {
                q.pos(i, q.x(i), h, q.z(i));
                if (cu != null && cv != null) {
                    q.uv(i, cu[0] * s[i] + cu[1] * h + cu[2], cv[0] * s[i] + cv[1] * h + cv[2]);
                }
            }
        }
        return true;
    }

    static boolean liftCovering(MutableQuadView q, float h) {
        Direction face = q.nominalFace();
        if (face == Direction.DOWN) {
            return false; // rests on the clipped original, never visible
        }
        boolean atTop = true;
        for (int i = 0; i < 4; i++) {
            float y = q.y(i) + h;
            atTop &= y > 1 - EPS;
            q.pos(i, q.x(i), y, q.z(i));
        }
        if (face == Direction.UP && atTop) {
            q.cullFace(Direction.UP);
        }
        return true;
    }

    // ------------------------------------------------------------------ vanilla fallback (unused with Indigo/Sodium)
    @Override
    public List<BakedQuad> getQuads(BlockState state, Direction side, RandomSource random) {
        return List.of();
    }

    @Override
    public boolean useAmbientOcclusion() {
        return true;
    }

    @Override
    public boolean isGui3d() {
        return true;
    }

    @Override
    public boolean usesBlockLight() {
        return true;
    }

    @Override
    public boolean isCustomRenderer() {
        return false;
    }

    @Override
    public TextureAtlasSprite getParticleIcon() {
        return particle;
    }

    @Override
    public ItemTransforms getTransforms() {
        return ItemTransforms.NO_TRANSFORMS;
    }

    @Override
    public ItemOverrides getOverrides() {
        return ItemOverrides.EMPTY;
    }
}
