package io.github.codingjona.jonacraft.visuals.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import io.github.codingjona.jonacraft.visuals.logic.VisualsConfig;
import io.github.codingjona.jonacraft.visuals.logic.VisualsMath;
import io.github.codingjona.jonacraft.visuals.logic.VisualsMath.FireTransform;
import io.github.codingjona.jonacraft.visuals.logic.VisualsMath.HeldTransform;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Render-thread glue between the mixins and the pure logic. Every hook is wrapped: an unexpected
 * failure switches that one feature back to vanilla for the session instead of crashing a frame.
 */
public final class VisualsHooks {
    private static final Logger LOGGER = LoggerFactory.getLogger("jonacraft_visuals");

    /** Vanilla until the client entrypoint has read the config. */
    private static volatile VisualsConfig config = VisualsConfig.DISABLED;
    private static final Map<Item, Boolean> LISTED = new IdentityHashMap<>();
    private static boolean heldFailed;
    private static boolean fireFailed;
    /** True between a modified renderFire HEAD and its RETURN (pose pushed, shader colour changed). */
    private static boolean fireOpen;
    /** Items whose first transformed frame has been logged (render thread only). */
    private static final Set<Item> LOGGED_HELD = Collections.newSetFromMap(new IdentityHashMap<>());
    private static boolean fireLogged;

    private VisualsHooks() {}

    static void configure(VisualsConfig loaded) {
        config = loaded == null ? VisualsConfig.DISABLED : loaded;
        PassThroughPlants.configure(loaded);
    }

    /** Called right before the first-person item of one hand is drawn; the caller pops the pose afterwards. */
    public static void beforeFirstPersonItem(AbstractClientPlayer player, InteractionHand hand, ItemStack stack, PoseStack poseStack) {
        VisualsConfig current = config;
        if (heldFailed || !current.heldItemsActive()) return;
        try {
            if (!isListed(current, stack.getItem())) return;
            boolean blocking = player.isUsingItem()
                    && player.getUsedItemHand() == hand
                    && stack.getUseAnimation() == UseAnim.BLOCK;
            HeldTransform transform = VisualsMath.held(current, true, blocking);
            if (transform.isIdentity()) return;
            poseStack.translate(0.0f, transform.offsetY(), 0.0f);
            poseStack.scale(transform.scale(), transform.scale(), transform.scale());
            if (LOGGED_HELD.add(stack.getItem())) {
                LOGGER.info("JonaCraft Visuals: first-person item transform applied to {} ({} hand, scale {}, offset {}, blocking {})",
                        BuiltInRegistries.ITEM.getKey(stack.getItem()), hand == InteractionHand.MAIN_HAND ? "main" : "off",
                        transform.scale(), transform.offsetY(), blocking);
            }
        } catch (RuntimeException e) {
            heldFailed = true;
            LOGGER.warn("First-person item tweak disabled for this session", e);
        }
    }

    private static boolean isListed(VisualsConfig current, Item item) {
        Boolean cached = LISTED.get(item);
        if (cached == null) {
            cached = current.heldItemIds().contains(BuiltInRegistries.ITEM.getKey(item).toString());
            LISTED.put(item, cached);
        }
        return cached;
    }

    /** @return true when the vanilla fire overlay must not be drawn at all this frame. */
    public static boolean beforeFire(Minecraft minecraft, PoseStack poseStack) {
        closeFire(poseStack, false);
        VisualsConfig current = config;
        if (fireFailed || !current.fireOverlayActive()) return false;
        try {
            boolean resistant = minecraft.player != null && minecraft.player.hasEffect(MobEffects.FIRE_RESISTANCE);
            FireTransform transform = VisualsMath.fire(current, resistant);
            if (!transform.render()) {
                if (!fireLogged) {
                    fireLogged = true;
                    LOGGER.info("JonaCraft Visuals: fire overlay hidden (fire resistance {})", resistant);
                }
                return true;
            }
            if (transform.isVanilla()) return false;
            poseStack.pushPose();
            poseStack.translate(0.0f, transform.offsetY(), 0.0f);
            RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, transform.opacity());
            fireOpen = true;
            if (!fireLogged) {
                fireLogged = true;
                LOGGER.info("JonaCraft Visuals: fire overlay transformed (shift {} view units, opacity factor {}, fire resistance {})",
                        transform.offsetY(), transform.opacity(), resistant);
            }
        } catch (RuntimeException e) {
            fireFailed = true;
            LOGGER.warn("Fire overlay tweak disabled for this session", e);
        }
        return false;
    }

    public static void afterFire(PoseStack poseStack) {
        closeFire(poseStack, true);
    }

    /**
     * Restores the shader colour and, on the regular path, the pose. If another mod cancelled
     * renderFire after our HEAD hook, RETURN never ran: the next HEAD only resets the colour then,
     * because the PoseStack of that earlier frame is gone (GameRenderer creates a new one per frame).
     */
    private static void closeFire(PoseStack poseStack, boolean popPose) {
        if (!fireOpen) return;
        fireOpen = false;
        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
        if (popPose) poseStack.popPose();
    }
}
