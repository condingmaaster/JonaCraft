package io.github.codingjona.jonacraft.wildlife.entity;

import io.github.codingjona.jonacraft.wildlife.TrustBook;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import com.mojang.serialization.Codec;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.player.Player;

/**
 * Trust of wild wolves and deer towards players. Feeding a wild wolf its meat (it is not tamed by it: bones still
 * tame as in vanilla) or a deer its fruit raises the trust of that player, hurting either one wipes it out. The
 * perception code asks {@link #radiusFactor} to shrink the distance at which the animal flees from that player.
 */
public final class TrustHooks {
    private static AttachmentType<TrustBook> type;

    private TrustHooks() {}

    public static void register() {
        type = AttachmentRegistry.<TrustBook>create(ResourceLocation.fromNamespaceAndPath("jonacraft_wildlife", "trust"),
                b -> b.persistent(CompoundTag.CODEC.xmap(TrustBook::fromTag, TrustBook::toTag)).initializer(TrustBook::new));
        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (level.isClientSide || player.isSpectator() || !(entity instanceof LivingEntity animal) || !wild(animal)) {
                return InteractionResult.PASS;
            }
            var stack = player.getItemInHand(hand);
            boolean wolf = animal instanceof Wolf;
            if (stack.isEmpty() || !(wolf ? ((Wolf) animal).isFood(stack) : DeerEntity.isDeerFood(stack))) {
                return InteractionResult.PASS;
            }
            ServerLevel server = (ServerLevel) level;
            long now = server.getGameTime();
            TrustBook book = book(animal);
            String id = player.getUUID().toString();
            if (book.locked(id, now)) {
                server.sendParticles(ParticleTypes.ANGRY_VILLAGER, animal.getX(), animal.getEyeY(), animal.getZ(), 3, 0.3, 0.2, 0.3, 0.0);
                player.displayClientMessage(Component.translatable("message.jonacraft_wildlife.trust.wary"), true);
                return wolf ? InteractionResult.SUCCESS : InteractionResult.PASS;
            }
            if (book.feed(id, now)) {
                server.sendParticles(ParticleTypes.HAPPY_VILLAGER, animal.getX(), animal.getEyeY(), animal.getZ(), 5, 0.3, 0.2, 0.3, 0.0);
                if (wolf && !(player instanceof net.minecraft.server.level.ServerPlayer sp
                        && sp.gameMode.getGameModeForPlayer() == net.minecraft.world.level.GameType.CREATIVE)) stack.shrink(1);   // deer feeding is consumed by the vanilla handler
            }
            return wolf ? InteractionResult.SUCCESS : InteractionResult.PASS;
        });
        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
            if (source.getEntity() instanceof Player player && wild(entity)) {
                book(entity).harm(player.getUUID().toString(), entity.level().getGameTime());
            }
        });
    }

    private static boolean wild(LivingEntity entity) {
        if (entity instanceof Wolf wolf) return !wolf.isTame();
        return entity instanceof DeerEntity;
    }

    public static TrustBook book(LivingEntity entity) {
        return entity.getAttachedOrCreate(type);
    }

    /** Share of the usual flight distance this animal keeps from this player (1 without any trust). */
    public static double radiusFactor(LivingEntity animal, Player player) {
        if (type == null || !wild(animal)) return 1.0;
        TrustBook book = animal.getAttached(type);   // no attachment is created for animals nobody has fed
        return book == null ? 1.0
                : TrustBook.radiusFactor(book.trust(player.getUUID().toString(), animal.level().getGameTime()));
    }
}
