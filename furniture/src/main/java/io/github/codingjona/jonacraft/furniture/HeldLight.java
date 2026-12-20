package io.github.codingjona.jonacraft.furniture;

import io.github.codingjona.jonacraft.furniture.logic.FurnitureConfig;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Server-side light for a player carrying a lit lamp, without any other mod: one invisible
 * {@link HeldLampLightBlock} per player at the eye position (feet when the eyes are not in air), moved only after the
 * player is 2 or more blocks away from it and at most every {@code interval} ticks (10; 20 with the performance
 * profile). Only air is replaced, never anything else, and nothing is placed in water. The block removes itself when
 * nobody tracks it any more (see its tick); disconnecting removes it at once.
 */
public final class HeldLight {
    /** A light further than this from its carrier at a check is no longer wanted (more than the 2-block move rule). */
    static final double WANTED_RADIUS = 5.0;
    static final int MOVE_DISTANCE_SQ = 4;

    /** {@code replaced}: the air variant the light block took the place of (air, cave air or void air). */
    private record Entry(Player player, ResourceKey<Level> dimension, BlockPos pos, long checked, BlockState replaced) {
    }

    private static final Map<UUID, Entry> TRACKED = new HashMap<>();
    static Block LIGHT;
    /** Resolved once per server start and by the debug command. */
    static int interval = FurnitureConfig.LIGHT_INTERVAL;
    static boolean active;

    private HeldLight() {
    }

    static void init() {
        active = JonaCraftFurniture.config().serverLightActive(FabricLoader.getInstance().isModLoaded(
                FurnitureConfig.DYNAMIC_LIGHTS_MOD));
        ServerLifecycleEvents.SERVER_STARTED.register(server -> refreshProfile());
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            TRACKED.clear();
        });
        ServerTickEvents.END_SERVER_TICK.register(HeldLight::tick);
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> disconnect(handler.getPlayer().getUUID()));
    }

    static void refreshProfile() {
        Object profile = FabricLoader.getInstance().getObjectShare().get(FurnitureConfig.PROFILE_SHARE_KEY);
        interval = FurnitureConfig.lightInterval(profile instanceof String s ? s : null);
    }

    private static void tick(MinecraftServer server) {
        if (!active && TRACKED.isEmpty()) {
            return;
        }
        long now = server.overworld().getGameTime();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            update(player, now);
        }
    }

    static boolean holdsLit(Player player) {
        return holdsLit(player.getMainHandItem()) || holdsLit(player.getOffhandItem());
    }

    private static boolean holdsLit(ItemStack stack) {
        return !stack.isEmpty() && stack.getItem() instanceof OilLampItem && LampComponents.get(stack).lit();
    }

    /** One tick for one player: cheap unless the player carries a lit lamp or has a light. */
    static void update(Player player, long now) {
        UUID id = player.getUUID();
        Entry entry = TRACKED.get(id);
        boolean carries = active && OilLampItem.enabled() && player.isAlive() && !player.isSpectator()
                && player.level() instanceof ServerLevel && holdsLit(player);
        if (!carries) {
            if (entry != null) {
                removeEntry(player.getServer(), id, entry);
            }
            return;
        }
        ServerLevel level = (ServerLevel) player.level();
        if (entry != null && !entry.dimension.equals(level.dimension())) {
            removeEntry(level.getServer(), id, entry);
            entry = null;
        }
        if (entry != null && now - entry.checked < interval && now >= entry.checked) {
            return;
        }
        // Where it is now: still ours?
        BlockPos current = entry == null ? null : entry.pos;
        if (current != null && !(level.hasChunkAt(current) && level.getBlockState(current).is(LIGHT))) {
            current = null;
        }
        BlockPos target = target(level, player, current);
        if (target == null) {
            if (entry != null) {
                removeEntry(level.getServer(), id, entry);
            }
            return;
        }
        if (current != null && current.distSqr(target) < MOVE_DISTANCE_SQ) {
            TRACKED.put(id, new Entry(player, level.dimension(), current, now, entry.replaced));
            return;
        }
        BlockState replaced = level.getBlockState(target);
        if (!replaced.isAir() || replaced.is(LIGHT)) {
            replaced = Blocks.AIR.defaultBlockState();
        }
        level.setBlock(target, LIGHT.defaultBlockState(), Block.UPDATE_CLIENTS);
        if (current != null && !current.equals(target)) {
            removeBlock(level, current, entry.replaced);
        }
        TRACKED.put(id, new Entry(player, level.dimension(), target, now, replaced));
    }

    /** Eye block when it is air (or the current light), else the feet block when that is; never anything else. */
    private static BlockPos target(ServerLevel level, Player player, BlockPos current) {
        Vec3 eye = player.getEyePosition();
        BlockPos eyePos = BlockPos.containing(eye);
        if (usable(level, eyePos, current)) {
            return eyePos;
        }
        BlockPos feet = player.blockPosition();
        return usable(level, feet, current) ? feet : null;
    }

    private static boolean usable(ServerLevel level, BlockPos pos, BlockPos current) {
        if (!level.hasChunkAt(pos) || !level.isInWorldBounds(pos)) {
            return false;
        }
        BlockState state = level.getBlockState(pos);
        return state.isAir() || (pos.equals(current) && state.is(LIGHT));
    }

    /** Puts back what the light replaced: the same air variant (cave air stays cave air). */
    static void removeBlock(ServerLevel level, BlockPos pos, BlockState replaced) {
        if (level.hasChunkAt(pos) && level.getBlockState(pos).is(LIGHT)) {
            level.setBlock(pos, replaced == null || !replaced.isAir() ? Blocks.AIR.defaultBlockState() : replaced,
                    Block.UPDATE_CLIENTS);
        }
    }

    private static void removeEntry(MinecraftServer server, UUID id, Entry entry) {
        TRACKED.remove(id);
        ServerLevel level = server == null ? null : server.getLevel(entry.dimension);
        if (level != null) {
            removeBlock(level, entry.pos, entry.replaced);
        }
    }

    /** Disconnect (or a debug stand-in for it): the light goes at once. */
    static void disconnect(UUID id) {
        Entry entry = TRACKED.get(id);
        if (entry != null) {
            removeEntry(entry.player.getServer(), id, entry);
        }
    }

    /** The air variant the tracked light at this place replaced; plain air for a light nobody tracks. */
    static BlockState replacedAt(ServerLevel level, BlockPos pos) {
        for (Entry entry : new ArrayList<>(TRACKED.values())) {
            if (entry.pos.equals(pos) && entry.dimension.equals(level.dimension())) {
                return entry.replaced;
            }
        }
        return Blocks.AIR.defaultBlockState();
    }

    /** Whether a light block at this place still belongs to a carrier of a lit lamp who is near it. */
    static boolean isWanted(ServerLevel level, BlockPos pos) {
        Vec3 center = Vec3.atCenterOf(pos);
        for (Entry entry : new ArrayList<>(TRACKED.values())) {
            if (entry.pos.equals(pos) && entry.dimension.equals(level.dimension()) && entry.player.isAlive()
                    && entry.player.position().distanceToSqr(center) <= WANTED_RADIUS * WANTED_RADIUS
                    && holdsLit(entry.player)) {
                return true;
            }
        }
        return false;
    }

    /** Number of lights currently tracked (debug). */
    static List<BlockPos> tracked() {
        List<BlockPos> list = new ArrayList<>();
        TRACKED.values().forEach(e -> list.add(e.pos));
        return list;
    }
}
