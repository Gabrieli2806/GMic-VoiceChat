package com.g2806.gmicvoicechat.client;

import com.g2806.gmicvoicechat.GMicConfig;
import com.g2806.gmicvoicechat.GMicHooks;
import com.g2806.gmicvoicechat.GMicHub;
import com.g2806.gmicvoicechat.GMicVoiceChat;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;

import static com.g2806.gmicvoicechat.client.GMicClient.text;

/**
 * The phone microphone, in the style of Simple Voice Chat's own settings: a
 * gray Minecraft panel of the same width, its title color, and full-width
 * buttons one pixel apart. In a world the panel is drawn and the text is
 * dark; on the title screen there is no panel and the text is white, as in
 * Simple Voice Chat.
 *
 * From top to bottom: where the phone's audio comes from and what each way
 * in is doing (live), a phone asking to connect, discovery and forgetting
 * phones; then whether Simple Voice Chat uses GMic, a level meter and the
 * volume. Changes apply at once and the config is saved on close.
 *
 * Only drawing calls that are the same on Minecraft 26.1, 26.2 and 26.3 are
 * used (fill and text), so one jar serves all three.
 */
public class GMicSetupScreen extends Screen {

    private static final int X_SIZE = 248;
    private static final int Y_SIZE = 223;
    private static final int INSET = 10;
    private static final int ROW = 20;
    private static final int STEP = 21;
    private static final int LINE = 10;

    private static final String[] MODES = {"auto", "standalone", "app"};

    private final Screen parent;
    private final GMicHub hub = GMicVoiceChat.hub();

    private int guiLeft;
    private int guiTop;
    private int inner;

    private Button allow;
    private Button deny;
    private Button forget;
    private Button useGMic;
    private boolean useGMicFailed;

    public GMicSetupScreen(Screen parent) {
        super(text("setup.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        GMicConfig config = hub.config();
        guiLeft = (width - X_SIZE) / 2;
        guiTop = Math.max(2, (height - Y_SIZE) / 2);
        inner = X_SIZE - 2 * INSET;
        int x = guiLeft + INSET;

        CycleButton<Integer> mode = CycleButton.<Integer>builder(index -> GMicClient.modeName(MODES[index]), indexOf(config.modeValue()))
                .withValues(0, 1, 2)
                .create(x, guiTop + 20, inner, ROW, text("setup.mode"), (button, index) -> {
                    config.mode = MODES[index];
                    config.save();
                    hub.restart();
                });
        mode.setTooltip(Tooltip.create(text("setup.mode.tooltip")));
        addRenderableWidget(mode);

        // A phone asking to connect: Accept and Refuse take this row, which
        // otherwise says that nobody is asking.
        int pendingY = guiTop + 77;
        int accept = (inner - 1) * 3 / 5;
        allow = addRenderableWidget(Button.builder(text("setup.allow", ""), button -> hub.answerApproval(true))
                .bounds(x, pendingY, accept, ROW).build());
        deny = addRenderableWidget(Button.builder(text("setup.deny"), button -> hub.answerApproval(false))
                .bounds(x + accept + 1, pendingY, inner - accept - 1, ROW).build());

        int forgetWidth = 74;
        CycleButton<Boolean> visible = CycleButton.onOffBuilder(config.discoverable)
                .create(x, pendingY + STEP, inner - forgetWidth - 1, ROW, text("setup.discoverable"), (button, value) -> {
                    config.discoverable = value;
                    config.save();
                    hub.restart();
                });
        visible.setTooltip(Tooltip.create(text("setup.discoverable.tooltip")));
        addRenderableWidget(visible);
        forget = addRenderableWidget(Button.builder(Component.empty(), button -> hub.forget())
                .bounds(x + inner - forgetWidth, pendingY + STEP, forgetWidth, ROW).build());
        forget.setTooltip(Tooltip.create(text("setup.forget.tooltip")));

        useGMic = addRenderableWidget(Button.builder(text("setup.use_gmic"), button -> {
                    useGMicFailed = !GMicHooks.selectGMicInVoiceChat();
                    refresh();
                })
                .bounds(x, guiTop + 126, inner, ROW).build());
        useGMic.setTooltip(Tooltip.create(text("setup.use_gmic.tooltip")));

        addRenderableWidget(new GainSlider(x, guiTop + 172, inner, config));

        int half = (inner - 1) / 2;
        addRenderableWidget(Button.builder(text("setup.help"), button -> minecraft.setScreenAndShow(new GMicHelpScreen(this)))
                .bounds(x, guiTop + 196, half, ROW).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), button -> onClose())
                .bounds(x + inner - half, guiTop + 196, half, ROW).build());

        refresh();
    }

    private static int indexOf(String mode) {
        for (int i = 0; i < MODES.length; i++) {
            if (MODES[i].equals(mode)) {
                return i;
            }
        }
        return 0;
    }

    @Override
    public void tick() {
        super.tick();
        refresh();
    }

    /** Buttons that depend on what is happening right now. */
    private void refresh() {
        String pendingName = hub.pendingPhoneName();
        boolean pending = pendingName != null;
        allow.visible = pending;
        deny.visible = pending;
        if (pending) {
            allow.setMessage(text("setup.allow", pendingName));
        }

        int trusted = hub.config().trustedDevices == null ? 0 : hub.config().trustedDevices.size();
        forget.setMessage(text("setup.forget", trusted));
        forget.active = trusted > 0;

        boolean selected = GMicHooks.isGMicSelected();
        useGMic.active = !selected;
        useGMic.setMessage(selected ? text("setup.use_gmic.done")
                : useGMicFailed ? text("setup.use_gmic.failed")
                : text("setup.use_gmic"));
    }

    /** In a world: panel and dark text, like Simple Voice Chat. On the title screen: no panel, white text. */
    private boolean inWorld() {
        return minecraft.level != null || GMicClient.PANEL_FOR_CHECK;
    }

    private int textColor() {
        return inWorld() ? VanillaPanel.TEXT : 0xFFFFFFFF;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        // The panel goes under the widgets, the text over them: the order Simple Voice Chat uses.
        boolean panel = inWorld();
        if (panel) {
            VanillaPanel.panel(graphics, guiLeft, guiTop, X_SIZE, Y_SIZE);
        }
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);

        int x = guiLeft + INSET;
        int color = textColor();
        graphics.text(font, title, guiLeft + (X_SIZE - font.width(title)) / 2, guiTop + 7, color, false);

        lines(graphics, label("status.direct.label").append(" ").append(GMicClient.directState(hub, panel)), x, guiTop + 44, 2);
        lines(graphics, label("status.app.label").append(" ").append(GMicClient.appState(hub, panel)), x, guiTop + 64, 1);
        if (hub.pendingPhoneName() == null) {
            lines(graphics, GMicClient.toned(text("setup.no_pending"), GMicClient.Tone.IDLE, panel), x, guiTop + 83, 1);
        }

        if (panel) {
            VanillaPanel.separator(graphics, x, guiTop + 121, inner);
        }

        meter(graphics, x, guiTop + 150);
    }

    private MutableComponent label(String key) {
        return text(key).withColor(textColor() & 0xFFFFFF);
    }

    /** Text wrapped to the panel, at most {@code max} lines. */
    private void lines(GuiGraphicsExtractor graphics, Component line, int x, int y, int max) {
        List<FormattedCharSequence> parts = font.split(line, inner);
        for (int i = 0; i < parts.size() && i < max; i++) {
            graphics.text(font, parts.get(i), x, y + i * LINE, textColor(), false);
        }
    }

    private void meter(GuiGraphicsExtractor graphics, int x, int y) {
        float level = hub.level();
        lines(graphics, level > 0 ? text("setup.meter") : text("setup.meter.silent"), x, y, 1);

        int top = y + 11;
        VanillaPanel.slot(graphics, x, top, inner, 8);
        int filled = Math.round((inner - 2) * level);
        if (filled > 0) {
            // Green, then yellow near the top, then red where it would clip.
            int color = level > 0.9f ? 0xFFD03030 : level > 0.6f ? 0xFFD0B030 : 0xFF3CB43C;
            graphics.fill(x + 1, top + 1, x + 1 + filled, top + 7, color);
        }
    }

    @Override
    public void onClose() {
        hub.config().save();
        minecraft.setScreenAndShow(parent);
    }

    @Override
    public boolean isPauseScreen() {
        // The phone keeps talking while this is open, so the game should too.
        return false;
    }

    /** The phone's volume, 0 to 300 %. */
    private static final class GainSlider extends AbstractSliderButton {

        private static final double MAX = 3.0;
        private final GMicConfig config;

        GainSlider(int x, int y, int width, GMicConfig config) {
            super(x, y, width, ROW, Component.empty(), Math.max(0, Math.min(1, config.gain / MAX)));
            this.config = config;
            setTooltip(Tooltip.create(text("setup.volume.tooltip")));
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            setMessage(text("setup.volume", Math.round(value * MAX * 100)));
        }

        @Override
        protected void applyValue() {
            // Steps of 5 % so 100 % is easy to hit again.
            config.gain = Math.round(value * MAX * 20) / 20.0;
        }
    }
}
