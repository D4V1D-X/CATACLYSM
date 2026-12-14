package com.d4v1dx.cataclysm.client;

import com.d4v1dx.cataclysm.item.FieldManualItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;

/** Opens the Field Manual as a vanilla book, its pages read from the language file. */
public final class FieldManualScreen {
    private FieldManualScreen() {
    }

    public static final BookViewScreen.BookAccess PAGES = new BookViewScreen.BookAccess() {
        @Override
        public int getPageCount() {
            return FieldManualItem.PAGES;
        }

        @Override
        public FormattedText getPageRaw(int i) {
            return Component.translatable("guide.cataclysmx.p" + (i + 1));
        }
    };

    public static BookViewScreen screen() {
        return new BookViewScreen(PAGES);
    }

    public static void open() {
        Minecraft.getInstance().setScreen(screen());
    }
}
