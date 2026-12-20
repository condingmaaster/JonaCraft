package io.github.codingjona.jonacraft.survival.client;

import io.github.codingjona.jonacraft.survival.HookCheck;
import io.github.codingjona.jonacraft.survival.JonaCraftSurvival;
import io.github.codingjona.jonacraft.survival.logic.MealMemory;
import io.github.codingjona.jonacraft.survival.logic.SurvivalConfig;
import io.github.codingjona.jonacraft.survival.logic.ThirstRules;
import io.github.codingjona.jonacraft.survival.logic.WaterQuality;
import io.github.codingjona.jonacraft.survival.net.SurvivalPayloads;
import io.github.codingjona.jonacraft.survival.rules.Drinking;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** Client entrypoint: state payload, the stand-in HUD, tooltips and the hand-drinking request. */
public final class JonaCraftSurvivalClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        SurvivalConfig cfg = JonaCraftSurvival.loadConfig();
        if (!cfg.enabled()) {
            return; // master switch: no receiver, no HUD, no tooltip
        }
        // Judge all mixin hooks once the client is up (switches affected mechanics off, one log line per missing hook).
        ClientLifecycleEvents.CLIENT_STARTED.register(client -> HookCheck.verify(true));
        SurvivalHud.showThirst = cfg.hudThirst();
        SurvivalHud.showTemperature = cfg.hudTemperature();
        SurvivalHud.showStatus = cfg.hudStatus();
        ClientPlayNetworking.registerGlobalReceiver(SurvivalPayloads.State.TYPE, (payload, context) -> {
            ClientSurvivalState.accept(payload);
            Drinking.clientThirstActive = ClientSurvivalState.has(SurvivalPayloads.THIRST_ON);
            Drinking.clientThirstFull = payload.thirst() >= (int) ThirstRules.MAX;
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            ClientSurvivalState.reset();
            Drinking.clientThirstActive = false;
            Drinking.clientThirstFull = false;
        });
        HudRenderCallback.EVENT.register((graphics, delta) -> SurvivalHud.render(graphics));
        ItemTooltipCallback.EVENT.register((stack, context, type, lines) -> {
            if (!ClientSurvivalState.active) {
                return;
            }
            if (ClientSurvivalState.has(SurvivalPayloads.THIRST_ON) && Drinking.isWaterBottle(stack)) {
                WaterQuality q = Drinking.bottleQuality(stack);
                if (q != WaterQuality.FRESH) {
                    lines.add(Component.translatable("tooltip.jonacraft_survival.water." + q.id())
                            .withStyle(ChatFormatting.GOLD));
                }
            }
            if (ClientSurvivalState.has(SurvivalPayloads.VARIETY_ON) && stack.has(DataComponents.FOOD)) {
                String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
                int k = 0;
                for (String m : ClientSurvivalState.meals) {
                    if (m.equals(id)) {
                        k++;
                    }
                }
                if (k > 0) {
                    // The server's floor and step travel in the upper bits of the flags.
                    int flags = ClientSurvivalState.flags;
                    int percent = Math.round(100 * MealMemory.multiplier(k, (flags >>> 8) & 0xFF,
                            (flags >>> 16) & 0xFF));
                    lines.add(Component.translatable("tooltip.jonacraft_survival.tired_of", percent)
                            .withStyle(ChatFormatting.GRAY));
                }
            }
        });
        JonaCraftSurvival.LOG.info("[jonacraft_survival] client: stand-in HUD thirst={} temperature={} status={}",
                cfg.hudThirst(), cfg.hudTemperature(), cfg.hudStatus());
    }

    /**
     * Called from the use-key handler before vanilla: sneaking, empty main hand, crosshair not on an entity, and the
     * nearest thing along the look ray (fluids included) is water. Then one request goes to the server, which checks
     * everything again. Returns true when vanilla's use should be skipped.
     */
    public static boolean tryDrink(Minecraft mc) {
        if (!Drinking.clientThirstActive || mc.player == null || mc.level == null || mc.player.isSpectator()
                || mc.player.isCreative() || !mc.player.isShiftKeyDown() || !mc.player.getMainHandItem().isEmpty()
                // An item in the off hand keeps its own use: shield, torch, bucket, food, fishing rod.
                || !mc.player.getOffhandItem().isEmpty()
                || (mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.ENTITY)
                || !ClientPlayNetworking.canSend(SurvivalPayloads.DrinkRequest.TYPE)) {
            return false;
        }
        HitResult hit = mc.player.pick(mc.player.blockInteractionRange(), 1f, true);
        if (!(hit instanceof BlockHitResult block) || hit.getType() != HitResult.Type.BLOCK
                || !mc.level.getFluidState(block.getBlockPos()).is(FluidTags.WATER)) {
            return false;
        }
        // A block the crosshair is on keeps its own use (a waterlogged chest or trapdoor) unless open
        // water lies clearly in front of it.
        if (mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.BLOCK) {
            var eye = mc.player.getEyePosition(1f);
            if (hit.getLocation().distanceToSqr(eye) + 0.01 >= mc.hitResult.getLocation().distanceToSqr(eye)) {
                return false;
            }
        }
        ClientPlayNetworking.send(SurvivalPayloads.DrinkRequest.INSTANCE);
        mc.player.swing(InteractionHand.MAIN_HAND);
        return true;
    }
}
