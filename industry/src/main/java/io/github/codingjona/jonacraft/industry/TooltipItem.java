package io.github.codingjona.jonacraft.industry;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/** A plain item with a gray tooltip: the lines {@code tooltip.jonacraft_industry.<name>} and {@code ....<name>.2}. */
public final class TooltipItem extends Item {
    private final String key;

    public TooltipItem(Properties properties, String name) {
        super(properties);
        this.key = "tooltip." + JonaCraftIndustry.MOD_ID + "." + name;
    }

    @Override public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable(key).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable(key + ".2").withStyle(ChatFormatting.GRAY));
    }
}
