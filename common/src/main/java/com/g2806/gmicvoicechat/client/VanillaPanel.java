package com.g2806.gmicvoicechat.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Minecraft's gray container panel and slot, drawn with plain fills.
 *
 * Simple Voice Chat draws the same panel from a texture. A texture is not an
 * option here: the call that draws one changed between Minecraft 26.1 and
 * 26.3, while fill is the same in all of them. The pixels match its texture,
 * rounded corners included.
 */
final class VanillaPanel {

    static final int GRAY = 0xFFC6C6C6;
    static final int LIGHT = 0xFFFFFFFF;
    static final int SHADOW = 0xFF555555;
    static final int EDGE = 0xFF000000;

    /** Text on the panel, the color Simple Voice Chat uses. */
    static final int TEXT = 0xFF404040;

    private VanillaPanel() {
    }

    static void panel(GuiGraphicsExtractor g, int x, int y, int width, int height) {
        int r = x + width - 1;
        int b = y + height - 1;

        // Body, leaving the rounded corners empty.
        g.fill(x + 1, y + 2, r, b - 1, GRAY);
        g.fill(x + 2, y + 1, r - 2, y + 2, GRAY);
        g.fill(x + 3, b - 1, r - 1, b, GRAY);

        // Light along the top and left.
        g.fill(x + 2, y + 1, r - 2, y + 2, LIGHT);
        g.fill(x + 1, y + 2, r - 2, y + 3, LIGHT);
        g.fill(x + 1, y + 3, x + 3, b - 2, LIGHT);
        g.fill(x + 3, y + 3, x + 4, y + 4, LIGHT);

        // Shadow along the bottom and right.
        g.fill(r - 2, y + 3, r, b - 1, SHADOW);
        g.fill(x + 3, b - 2, r, b - 1, SHADOW);
        g.fill(x + 3, b - 1, r - 1, b, SHADOW);
        g.fill(r - 3, b - 3, r - 2, b - 2, SHADOW);

        // Black outline with its corner steps.
        g.fill(x + 2, y, r - 2, y + 1, EDGE);
        g.fill(x, y + 2, x + 1, b - 2, EDGE);
        g.fill(r, y + 3, r + 1, b - 1, EDGE);
        g.fill(x + 3, b, r - 1, b + 1, EDGE);
        pixel(g, x + 1, y + 1);
        pixel(g, r - 2, y + 1);
        pixel(g, r - 1, y + 2);
        pixel(g, x + 1, b - 2);
        pixel(g, x + 2, b - 1);
        pixel(g, r - 1, b - 1);
    }

    /** A sunken slot, as in an inventory: dark above and left, light below and right. */
    static void slot(GuiGraphicsExtractor g, int x, int y, int width, int height) {
        g.fill(x, y, x + width, y + height, 0xFF8B8B8B);
        g.fill(x, y, x + width - 1, y + 1, 0xFF373737);
        g.fill(x, y, x + 1, y + height - 1, 0xFF373737);
        g.fill(x + 1, y + height - 1, x + width, y + height, LIGHT);
        g.fill(x + width - 1, y + 1, x + width, y + height, LIGHT);
    }

    /** The engraved line Minecraft uses between parts of a panel. */
    static void separator(GuiGraphicsExtractor g, int x, int y, int width) {
        g.fill(x, y, x + width, y + 1, 0xFF8B8B8B);
        g.fill(x, y + 1, x + width, y + 2, LIGHT);
    }

    private static void pixel(GuiGraphicsExtractor g, int x, int y) {
        g.fill(x, y, x + 1, y + 1, EDGE);
    }
}
