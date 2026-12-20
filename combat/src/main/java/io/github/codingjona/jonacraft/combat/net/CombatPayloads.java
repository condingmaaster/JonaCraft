package io.github.codingjona.jonacraft.combat.net;

import io.github.codingjona.jonacraft.combat.JonaCraftCombat;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** The play payloads of the combat module (Fabric 1.21.1 payload API). */
public final class CombatPayloads {
    private CombatPayloads() {}

    /** Client asks for an action. The server re-validates everything; the target is only a hint. */
    public record MoveRequest(byte action, byte arg, int targetHint) implements CustomPacketPayload {
        public static final byte DODGE = 0;
        public static final byte KICK = 1;
        public static final byte HEAVY_START = 2;
        public static final byte HEAVY_RELEASE = 3;
        public static final byte GRAB = 4;

        public static final Type<MoveRequest> TYPE = new Type<>(id("move_request"));
        public static final StreamCodec<RegistryFriendlyByteBuf, MoveRequest> CODEC = StreamCodec.composite(
                ByteBufCodecs.BYTE, MoveRequest::action,
                ByteBufCodecs.BYTE, MoveRequest::arg,
                ByteBufCodecs.VAR_INT, MoveRequest::targetHint,
                MoveRequest::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * Server tells the actor and every tracking client which move an entity just started.
     * {@code total} is the timeline length in ticks (0 = charging pose until the next state), {@code variant}
     * distinguishes weapon variants (0 none, 1 sword, 2 axe, 3 unarmed).
     */
    public record MoveState(int entityId, byte move, int total, byte variant) implements CustomPacketPayload {
        public static final Type<MoveState> TYPE = new Type<>(id("move_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, MoveState> CODEC = StreamCodec.of(
                (buf, p) -> {
                    buf.writeVarInt(p.entityId);
                    buf.writeByte(p.move);
                    buf.writeVarInt(p.total);
                    buf.writeByte(p.variant);
                },
                buf -> new MoveState(buf.readVarInt(), buf.readByte(), buf.readVarInt(), buf.readByte()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Owner-only stamina and the last refusal reason (Reject ordinal, 0 = none). */
    public record Stamina(float stamina, float max, byte reject) implements CustomPacketPayload {
        public static final Type<Stamina> TYPE = new Type<>(id("stamina"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Stamina> CODEC = StreamCodec.composite(
                ByteBufCodecs.FLOAT, Stamina::stamina,
                ByteBufCodecs.FLOAT, Stamina::max,
                ByteBufCodecs.BYTE, Stamina::reject,
                Stamina::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Server tells the clients tracking a mob that it starts (or, with NONE, ends) a reaction of {@code ticks} ticks. */
    public record ReactionState(int entityId, byte reaction, int ticks) implements CustomPacketPayload {
        public static final Type<ReactionState> TYPE = new Type<>(id("reaction_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ReactionState> CODEC = StreamCodec.of(
                (buf, p) -> {
                    buf.writeVarInt(p.entityId);
                    buf.writeByte(p.reaction);
                    buf.writeVarInt(p.ticks);
                },
                buf -> new ReactionState(buf.readVarInt(), buf.readByte(), buf.readVarInt()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(JonaCraftCombat.MOD_ID, path);
    }

    /** Registers the payload types on both sides (called from the common initializer). */
    public static void register() {
        PayloadTypeRegistry.playC2S().register(MoveRequest.TYPE, MoveRequest.CODEC);
        PayloadTypeRegistry.playS2C().register(MoveState.TYPE, MoveState.CODEC);
        PayloadTypeRegistry.playS2C().register(Stamina.TYPE, Stamina.CODEC);
        PayloadTypeRegistry.playS2C().register(ReactionState.TYPE, ReactionState.CODEC);
    }
}
