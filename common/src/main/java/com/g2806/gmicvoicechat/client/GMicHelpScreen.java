package com.g2806.gmicvoicechat.client;

import com.g2806.gmicvoicechat.GMicHub;
import com.g2806.gmicvoicechat.GMicVoiceChat;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;

import static com.g2806.gmicvoicechat.client.GMicClient.text;

/**
 * How to get the phone's voice into the game, both ways, with this PC's
 * address for a phone that does not find the game by itself. Same panel as
 * the setup screen; what does not fit scrolls with the mouse wheel.
 */
public class GMicHelpScreen extends Screen {

    private static final int MAX_X_SIZE = 300;
    private static final int INSET = 10;
    private static final int TEXT_TOP = 22;
    private static final int LINE = 10;

    private static final int HEADING_PANEL = 0xFF404040;
    private static final int BODY_PANEL = 0xFF505050;
    private static final int ACCENT_PANEL = 0xFF1A5FA0;
    private static final int HEADING_MENU = 0xFFFFD27F;
    private static final int BODY_MENU = 0xFFE0E0E0;
    private static final int ACCENT_MENU = 0xFF55FFFF;

    private final Screen parent;
    private final List<Line> lines = new ArrayList<>();
    private int guiLeft;
    private int guiTop;
    private int xSize;
    private int ySize;
    private int scroll;
    private int visibleLines;

    private enum Kind { HEADING, BODY, ACCENT, GAP }

    private record Line(FormattedCharSequence text, Kind kind) {
    }

    public GMicHelpScreen(Screen parent) {
        super(text("help.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        xSize = Math.min(MAX_X_SIZE, width - 8);
        int textWidth = xSize - 2 * INSET;

        lines.clear();
        int port = GMicVoiceChat.config().standalonePort();
        List<String> addresses = GMicHub.lanAddresses();

        add(text("help.intro"), Kind.BODY, textWidth);
        gap();
        add(text("help.direct.title"), Kind.HEADING, textWidth);
        add(text("help.direct.1"), Kind.BODY, textWidth);
        add(text("help.direct.2"), Kind.BODY, textWidth);
        add(text("help.direct.3", ""), Kind.BODY, textWidth);
        add(addresses.isEmpty() ? text("help.no_address")
                : Component.literal("  " + String.join(", ", addresses) + "   " + text("help.port", port).getString()), Kind.ACCENT, textWidth);
        gap();
        add(text("help.app.title"), Kind.HEADING, textWidth);
        add(text("help.app.1"), Kind.BODY, textWidth);
        add(text("help.app.2"), Kind.BODY, textWidth);
        gap();
        add(text("help.test.title"), Kind.HEADING, textWidth);
        add(text("help.test.1", GMicClient.deviceName()), Kind.BODY, textWidth);
        add(text("help.test.2"), Kind.BODY, textWidth);

        // The panel grows with the text up to the window, then scrolls.
        int wanted = TEXT_TOP + lines.size() * LINE + 6 + 20 + 7;
        ySize = Math.min(wanted, height - 8);
        guiLeft = (width - xSize) / 2;
        guiTop = (height - ySize) / 2;
        int buttonY = guiTop + ySize - 7 - 20;
        visibleLines = Math.max(1, (buttonY - 4 - guiTop - TEXT_TOP) / LINE);
        scroll = Math.max(0, Math.min(scroll, lines.size() - visibleLines));

        addRenderableWidget(Button.builder(Component.translatable("gui.back"), button -> onClose())
                .bounds(guiLeft + INSET, buttonY, xSize - 2 * INSET, 20).build());
    }

    private void add(Component text, Kind kind, int width) {
        for (FormattedCharSequence part : font.split(text, width)) {
            lines.add(new Line(part, kind));
        }
    }

    private void gap() {
        lines.add(new Line(FormattedCharSequence.EMPTY, Kind.GAP));
    }

    private boolean inWorld() {
        return minecraft.level != null || GMicClient.PANEL_FOR_CHECK;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        boolean panel = inWorld();
        if (panel) {
            VanillaPanel.panel(graphics, guiLeft, guiTop, xSize, ySize);
        }
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);

        int titleColor = panel ? VanillaPanel.TEXT : 0xFFFFFFFF;
        graphics.text(font, title, guiLeft + (xSize - font.width(title)) / 2, guiTop + 7, titleColor, false);

        int y = guiTop + TEXT_TOP;
        for (int i = scroll; i < lines.size() && i < scroll + visibleLines; i++) {
            Line line = lines.get(i);
            int color = switch (line.kind()) {
                case HEADING -> panel ? HEADING_PANEL : HEADING_MENU;
                case ACCENT -> panel ? ACCENT_PANEL : ACCENT_MENU;
                default -> panel ? BODY_PANEL : BODY_MENU;
            };
            graphics.text(font, line.text(), guiLeft + INSET, y, color, false);
            y += LINE;
        }

        if (lines.size() > visibleLines) {
            // A thin bar at the right edge shows there is more, and where.
            int trackTop = guiTop + TEXT_TOP;
            int trackHeight = visibleLines * LINE;
            int thumb = Math.max(8, trackHeight * visibleLines / lines.size());
            int thumbTop = trackTop + (trackHeight - thumb) * scroll / Math.max(1, lines.size() - visibleLines);
            int x = guiLeft + xSize - 6;
            graphics.fill(x, trackTop, x + 2, trackTop + trackHeight, panel ? 0xFF8B8B8B : 0x40FFFFFF);
            graphics.fill(x, thumbTop, x + 2, thumbTop + thumb, panel ? 0xFF373737 : 0xC0FFFFFF);
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int max = Math.max(0, lines.size() - visibleLines);
        scroll = Math.max(0, Math.min(max, scroll - (int) Math.signum(scrollY) * 3));
        return true;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        minecraft.setScreenAndShow(parent);
    }
}
