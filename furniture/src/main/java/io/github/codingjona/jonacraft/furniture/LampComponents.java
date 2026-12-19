package io.github.codingjona.jonacraft.furniture;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.codingjona.jonacraft.furniture.logic.LampCharge;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;

/**
 * The data component {@code jonacraft_furniture:lamp_charge} of the oil lamp item (oil, lit, charge clock) and the
 * one place that writes it onto a stack. A lamp with oil or a flame also gets {@code max_stack_size = 1}; a lamp
 * without oil that is not lit carries neither (so it stacks with every plain lamp, also those already in a world).
 */
public final class LampComponents {
    public static final Codec<LampCharge> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("fuel").forGetter(LampCharge::fuel),
            Codec.BOOL.optionalFieldOf("lit", false).forGetter(LampCharge::lit),
            Codec.LONG.optionalFieldOf("since", 0L).forGetter(LampCharge::since))
            .apply(i, LampCharge::new));
    public static final StreamCodec<RegistryFriendlyByteBuf, LampCharge> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, LampCharge::fuel,
            ByteBufCodecs.BOOL, LampCharge::lit,
            ByteBufCodecs.VAR_LONG, LampCharge::since,
            LampCharge::new);
    /** Charged lamps do not stack. */
    public static final int CHARGED_STACK = 1;

    public static DataComponentType<LampCharge> LAMP_CHARGE;

    private LampComponents() {
    }

    static void register() {
        LAMP_CHARGE = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JonaCraftFurniture.id("lamp_charge"),
                DataComponentType.<LampCharge>builder().persistent(CODEC).networkSynchronized(STREAM_CODEC)
                        .cacheEncoding().build());
    }

    /** The lamp's charge; a stack without the component is a plain empty lamp. */
    public static LampCharge get(ItemStack stack) {
        LampCharge charge = stack.get(LAMP_CHARGE);
        return charge == null ? LampCharge.EMPTY : charge;
    }

    /** Writes the charge (or removes it again when blank, restoring the item's own stack size). */
    public static void set(ItemStack stack, LampCharge charge) {
        if (charge.isBlank()) {
            stack.remove(LAMP_CHARGE);
            Integer plain = stack.getItem().components().get(DataComponents.MAX_STACK_SIZE);
            stack.set(DataComponents.MAX_STACK_SIZE, plain == null ? 64 : plain);
        } else {
            stack.set(LAMP_CHARGE, charge);
            stack.set(DataComponents.MAX_STACK_SIZE, CHARGED_STACK);
        }
    }
}
