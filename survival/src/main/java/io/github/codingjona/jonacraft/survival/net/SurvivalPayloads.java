package io.github.codingjona.jonacraft.survival.net;

import io.github.codingjona.jonacraft.survival.JonaCraftSurvival;
import java.util.List;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** The two play payloads of the survival module. */
public final class SurvivalPayloads {
    private SurvivalPayloads() {}

    public static final int THIRST_ON = 1;
    public static final int TEMPERATURE_ON = 1 << 1;
    public static final int REST_ON = 1 << 2;
    public static final int VARIETY_ON = 1 << 3;
    public static final int NO_SPRINT = 1 << 4;
    public static final int WELL_FED = 1 << 5;

    /**
     * Owner-only state for the stand-in HUD, the sprint rule and the food tooltip. Sent when a rounded value
     * changes, at most once per sample (every 20 ticks by default).
     */
    public record State(int flags, int thirst, int bodyTenths, int zone, int tiredness, List<String> meals)
            implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(id("state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, State::flags,
                ByteBufCodecs.VAR_INT, State::thirst,
                ByteBufCodecs.VAR_INT, State::bodyTenths,
                ByteBufCodecs.VAR_INT, State::zone,
                ByteBufCodecs.VAR_INT, State::tiredness,
                ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list(32)), State::meals,
                State::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Client: "I used an empty hand on water while sneaking". The server raycasts and validates everything. */
    public record DrinkRequest() implements CustomPacketPayload {
        public static final DrinkRequest INSTANCE = new DrinkRequest();
        public static final Type<DrinkRequest> TYPE = new Type<>(id("drink"));
        public static final StreamCodec<RegistryFriendlyByteBuf, DrinkRequest> CODEC = StreamCodec.unit(INSTANCE);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(JonaCraftSurvival.MOD_ID, path);
    }

    /** Payload types are registered even with the master switch off, so client and server always agree. */
    public static void register() {
        PayloadTypeRegistry.playS2C().register(State.TYPE, State.CODEC);
        PayloadTypeRegistry.playC2S().register(DrinkRequest.TYPE, DrinkRequest.CODEC);
    }
}
