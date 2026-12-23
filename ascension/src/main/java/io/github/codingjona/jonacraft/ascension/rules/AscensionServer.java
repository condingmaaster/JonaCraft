package io.github.codingjona.jonacraft.ascension.rules;

import io.github.codingjona.jonacraft.ascension.JonaCraftAscension;
import io.github.codingjona.jonacraft.ascension.logic.PlayerSkills;
import io.github.codingjona.jonacraft.ascension.logic.Skill;
import io.github.codingjona.jonacraft.ascension.logic.SkillCurve;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityCombatEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/** Experience from play, the permanent bonuses that follow from the levels, and the {@code /jonacraft skills} command. */
public final class AscensionServer {
    private AscensionServer() {}

    private static final int ENDURANCE_PERIOD = 200;
    private static final java.util.Map<java.util.UUID, Integer> lastSprint = new java.util.HashMap<>();

    /** Gives endurance experience for the distance sprinted since the last look (statistic in centimetres). */
    public static void trackEndurance(ServerPlayer player) {
        if (inCreativeMode(player) || player.isSpectator()) return;
        int now = player.getStats().getValue(net.minecraft.stats.Stats.CUSTOM.get(net.minecraft.stats.Stats.SPRINT_ONE_CM));
        Integer before = lastSprint.put(player.getUUID(), now);
        if (before == null) return;                         // first look after joining: only remember
        int xp = SkillCurve.enduranceXp((long) now - before);
        // Fractions below one point are not lost: the next look measures from the same start again.
        if (xp > 0) award(player, Skill.ENDURANCE, xp);
        else lastSprint.put(player.getUUID(), before);
    }

    public static void register() {
        AscensionData.register();
        PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> {
            if (player instanceof ServerPlayer p && level instanceof ServerLevel serverLevel && !inCreativeMode(p)) {
                onBlockBroken(serverLevel, p, pos, state, blockEntity);
            }
        });
        ServerEntityCombatEvents.AFTER_KILLED_OTHER_ENTITY.register((level, entity, killed) -> {
            if (entity instanceof ServerPlayer p && !inCreativeMode(p) && killed instanceof Enemy) {
                award(p, Skill.COMBAT, SkillCurve.combatXp(killed.getMaxHealth()));
            }
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTickCount() % ENDURANCE_PERIOD != 0) return;
            for (ServerPlayer player : server.getPlayerList().getPlayers()) trackEndurance(player);
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> lastSprint.remove(handler.getPlayer().getUUID()));
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> applyBonuses(handler.getPlayer()));
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                dispatcher.register(Commands.literal("jonacraft").then(Commands.literal("skills").executes(context -> {
                    ServerPlayer player = context.getSource().getPlayerOrException();
                    for (Component line : describe(AscensionData.of(player))) {
                        context.getSource().sendSuccess(() -> line, false);
                    }
                    return 1;
                }))));
    }

    /** The game mode itself, not {@code isCreative()}, which test doubles and other mods may override. */
    private static boolean inCreativeMode(ServerPlayer player) {
        return player.gameMode.getGameModeForPlayer() == net.minecraft.world.level.GameType.CREATIVE;
    }

    private static void onBlockBroken(ServerLevel level, ServerPlayer player, net.minecraft.core.BlockPos pos,
                                      BlockState state, net.minecraft.world.level.block.entity.BlockEntity blockEntity) {
        if (state.getBlock() instanceof CropBlock crop) {
            if (!crop.isMaxAge(state)) return;
            award(player, Skill.FARMING, SkillCurve.FARM_XP);
            double chance = SkillCurve.extraCropChance(AscensionData.of(player).level(Skill.FARMING));
            if (chance > 0 && level.random.nextDouble() < chance) {
                List<ItemStack> drops = Block.getDrops(state, level, pos, blockEntity, player, player.getMainHandItem());
                ItemStack best = ItemStack.EMPTY;
                for (ItemStack drop : drops) if (drop.getCount() > best.getCount()) best = drop;
                if (!best.isEmpty()) Block.popResource(level, pos, best.copyWithCount(1));
            }
            return;
        }
        award(player, Skill.GATHERING, SkillCurve.gatherXp(state.getDestroySpeed(level, pos)));
    }

    /** Adds experience and, on a level-up, refreshes the bonuses and tells the player. */
    public static void award(ServerPlayer player, Skill skill, int amount) {
        PlayerSkills skills = AscensionData.of(player);
        if (!skills.add(skill, amount)) return;
        applyBonuses(player);
        player.displayClientMessage(Component.translatable("message.jonacraft_ascension.level_up",
                Component.translatable("skill.jonacraft_ascension." + skill.id()), skills.level(skill)), true);
        player.level().playSound(null, player.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.5f, 1.2f);
    }

    /** Sets the two attribute bonuses from the current levels (replaces the earlier modifier of the same id). */
    public static void applyBonuses(ServerPlayer player) {
        PlayerSkills skills = AscensionData.of(player);
        setBonus(player, Attributes.BLOCK_BREAK_SPEED, Skill.GATHERING,
                SkillCurve.breakSpeedBonus(skills.level(Skill.GATHERING)));
        setBonus(player, Attributes.ATTACK_DAMAGE, Skill.COMBAT, SkillCurve.damageBonus(skills.level(Skill.COMBAT)));
        setBonus(player, Attributes.MOVEMENT_SPEED, Skill.ENDURANCE, SkillCurve.speedBonus(skills.level(Skill.ENDURANCE)));
    }

    private static void setBonus(ServerPlayer player, Holder<Attribute> attribute, Skill skill, double bonus) {
        AttributeInstance instance = player.getAttribute(attribute);
        if (instance == null) return;
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(JonaCraftAscension.MOD_ID, skill.id());
        if (bonus <= 0) {
            instance.removeModifier(id);
        } else {
            instance.addOrReplacePermanentModifier(new AttributeModifier(id, bonus, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
    }

    public static List<Component> describe(PlayerSkills skills) {
        List<Component> lines = new java.util.ArrayList<>();
        for (Skill skill : Skill.values()) {
            int xp = skills.xp(skill);
            lines.add(Component.translatable("message.jonacraft_ascension.skill_line",
                    Component.translatable("skill.jonacraft_ascension." + skill.id()), skills.level(skill), xp,
                    SkillCurve.xpToNext(xp)));
        }
        return lines;
    }
}
