package io.github.codingjona.jonacraft.visuals.client;

import io.github.codingjona.jonacraft.visuals.logic.PassThroughRule;
import io.github.codingjona.jonacraft.visuals.logic.VisualsConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.SugarCaneBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Optional;

/**
 * Crosshair pick through non-solid plants. Called with the result of
 * {@code GameRenderer.pick(Entity, double, double, float)}: when vanilla targeted a pass-through
 * plant, the view ray is followed through every further plant cell up to the entity interaction
 * range, and an attackable entity found in front of the first blocking block becomes the target.
 * Everything else returns the vanilla result unchanged. A failure switches the feature off for the
 * session instead of crashing a frame.
 */
public final class PassThroughPlants {
    private static final Logger LOGGER = LoggerFactory.getLogger("jonacraft_visuals");

    public static final TagKey<Block> TAG = TagKey.create(Registries.BLOCK,
            ResourceLocation.fromNamespaceAndPath("jonacraft_visuals", "pass_through_plants"));

    private static volatile VisualsConfig config = VisualsConfig.DISABLED;
    private static boolean failed;
    private static boolean logged;

    private PassThroughPlants() {}

    static void configure(VisualsConfig loaded) {
        config = loaded == null ? VisualsConfig.DISABLED : loaded;
    }

    public static HitResult afterPick(Entity camera, double entityRange, float partialTick, HitResult vanilla) {
        if (failed || !config.passThroughPlantsActive()) return vanilla;
        if (!(vanilla instanceof BlockHitResult first) || first.getType() != HitResult.Type.BLOCK || camera == null) return vanilla;
        try {
            return redirect(camera, entityRange, partialTick, first, vanilla);
        } catch (RuntimeException e) {
            failed = true;
            LOGGER.warn("Pass-through plants disabled for this session", e);
            return vanilla;
        }
    }

    private static HitResult redirect(Entity camera, double entityRange, float partialTick, BlockHitResult first, HitResult vanilla) {
        Level level = camera.level();
        Vec3 eye = camera.getEyePosition(partialTick);
        Vec3 view = camera.getViewVector(partialTick);
        Vec3 reachEnd = eye.add(view.x * entityRange, view.y * entityRange, view.z * entityRange);
        boolean tagAvailable = tagAvailable();

        BlockHitResult current = first;
        BlockState firstPlant = null;
        double blocking = Double.POSITIVE_INFINITY;
        for (int i = 0; i < PassThroughRule.MAX_PLANTS; i++) {
            BlockPos pos = current.getBlockPos();
            double distance = current.getLocation().distanceTo(eye);
            if (distance >= entityRange) {
                // Plant (or block) beyond entity reach: nothing behind it can be hit anyway.
                blocking = distance;
                break;
            }
            BlockState state = level.getBlockState(pos);
            if (!isPassThrough(level, pos, state, tagAvailable)) {
                blocking = distance;
                break;
            }
            if (firstPlant == null) firstPlant = state;
            double exit = PassThroughRule.cellExit(eye.x, eye.y, eye.z, view.x, view.y, view.z, pos.getX(), pos.getY(), pos.getZ());
            double next = exit + PassThroughRule.CELL_EPSILON;
            if (!(next < entityRange)) break;
            Vec3 start = eye.add(view.x * next, view.y * next, view.z * next);
            BlockHitResult hit = level.clip(new ClipContext(start, reachEnd, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, camera));
            if (hit.getType() == HitResult.Type.MISS) break;
            current = hit;
            if (i == PassThroughRule.MAX_PLANTS - 1) {
                // Bound reached with more blocks ahead: treat the next one as blocking.
                blocking = hit.getLocation().distanceTo(eye);
            }
        }
        if (firstPlant == null) return vanilla;

        double search = PassThroughRule.searchDistance(blocking, entityRange);
        if (search <= 0.0) return vanilla;
        Vec3 searchEnd = eye.add(view.x * search, view.y * search, view.z * search);
        AABB box = camera.getBoundingBox().expandTowards(view.scale(search)).inflate(1.0, 1.0, 1.0);
        // Same predicate as vanilla's pick (not spectator, pickable) plus attackable. ProjectileUtil
        // applies vanilla's own-vehicle/passenger rule.
        EntityHitResult entityHit = ProjectileUtil.getEntityHitResult(camera, eye, searchEnd, box,
                entity -> !entity.isSpectator() && entity.isPickable() && entity.isAttackable(), search * search);
        if (entityHit == null) return vanilla;
        if (!PassThroughRule.acceptEntity(entityHit.getLocation().distanceTo(eye), blocking, entityRange)) return vanilla;
        if (!logged) {
            logged = true;
            LOGGER.info("JonaCraft Visuals: pass-through plant {} -> targeting {} behind it (tag {})",
                    BuiltInRegistries.BLOCK.getKey(firstPlant.getBlock()),
                    BuiltInRegistries.ENTITY_TYPE.getKey(entityHit.getEntity().getType()),
                    tagAvailable ? "jonacraft_visuals:pass_through_plants" : "unavailable, vanilla plant fallback");
        }
        return entityHit;
    }

    /** Tag present with at least one entry (synced from the server; absent without this mod's data). */
    private static boolean tagAvailable() {
        try {
            Optional<HolderSet.Named<Block>> tag = BuiltInRegistries.BLOCK.getTag(TAG);
            return tag.isPresent() && tag.get().size() > 0;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static boolean isPassThrough(Level level, BlockPos pos, BlockState state, boolean tagAvailable) {
        boolean collision = !state.getCollisionShape(level, pos).isEmpty();
        boolean inTag = !collision && tagAvailable && state.is(TAG);
        boolean fallback = !collision && !tagAvailable && isVanillaSmallPlant(state);
        return PassThroughRule.passable(collision, tagAvailable, inTag, fallback);
    }

    /** Fallback without the tag: bush-type plants (grass, ferns, flowers, saplings, crops, ...) and sugar cane. */
    private static boolean isVanillaSmallPlant(BlockState state) {
        Block block = state.getBlock();
        return block instanceof BushBlock
                || block instanceof SugarCaneBlock
                || state.is(BlockTags.SMALL_FLOWERS)
                || state.is(BlockTags.TALL_FLOWERS)
                || state.is(BlockTags.SAPLINGS)
                || state.is(BlockTags.CROPS);
    }
}
