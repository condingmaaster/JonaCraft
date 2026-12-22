package io.github.codingjona.jonacraft.core;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.WrittenBookContent;

import java.util.ArrayList;
import java.util.List;

/** The in-game guide: a plain written book (the own interface comes later), given once per player and on request. */
public final class GuideBook {
    /** Player tag marking that the guide was handed out; tags persist in the player's data. */
    public static final String GIVEN_TAG = "jonacraft_guide_given";

    private GuideBook() {}

    public static ItemStack create() {
        List<Filterable<Component>> pages = new ArrayList<>();
        for (String key : GuidePages.pageKeys()) pages.add(Filterable.passThrough(Component.translatable(key)));
        ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
        // Title and author are plain strings in the item, so they cannot follow the client language.
        book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(
                Filterable.passThrough("JonaCraft Guide"), "JonaCraft", 0, pages, true));
        return book;
    }

    /** Gives the guide to a player once; true if it was handed out now. */
    public static boolean giveOnce(Player player) {
        if (player.getTags().contains(GIVEN_TAG)) return false;
        player.addTag(GIVEN_TAG);
        give(player);
        return true;
    }

    public static void give(Player player) {
        ItemStack book = create();
        if (!player.getInventory().add(book)) player.drop(book, false);
    }
}
