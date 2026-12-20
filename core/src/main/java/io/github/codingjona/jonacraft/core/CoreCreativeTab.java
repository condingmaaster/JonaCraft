package io.github.codingjona.jonacraft.core;

import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;

/**
 * One creative tab listing every item of every JonaCraft module. Items are found by namespace when the tab is
 * built, so modules need no dependency on this class and a missing module simply contributes nothing.
 */
final class CoreCreativeTab {
    static final String NAMESPACE_PREFIX = "jonacraft_";
    /** Display order of the modules; unknown JonaCraft namespaces follow in registry order. */
    static final List<String> MODULE_ORDER = List.of("jonacraft_terra", "jonacraft_industry", "jonacraft_wildlife");
    private static final ResourceLocation ICON = ResourceLocation.fromNamespaceAndPath("jonacraft_industry", "hand_mill");

    private CoreCreativeTab() {}

    static void register() {
        Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB,
                ResourceLocation.fromNamespaceAndPath(JonaCraftCore.MOD_ID, "jonacraft"),
                FabricItemGroup.builder()
                        .title(Component.translatable("itemGroup.jonacraft_core.jonacraft"))
                        .icon(CoreCreativeTab::icon)
                        .displayItems((parameters, output) -> {
                            for (String module : MODULE_ORDER) {
                                for (Item item : BuiltInRegistries.ITEM) {
                                    if (BuiltInRegistries.ITEM.getKey(item).getNamespace().equals(module)) output.accept(item);
                                }
                            }
                            for (Item item : BuiltInRegistries.ITEM) {
                                String namespace = BuiltInRegistries.ITEM.getKey(item).getNamespace();
                                if (namespace.startsWith(NAMESPACE_PREFIX) && !MODULE_ORDER.contains(namespace)) output.accept(item);
                            }
                        })
                        .build());
    }

    private static ItemStack icon() {
        Item item = BuiltInRegistries.ITEM.getOptional(ICON).orElse(Items.OAK_SAPLING);
        return new ItemStack(item);
    }
}
