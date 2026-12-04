package com.g2806.gmicvoicechat.client;

import com.g2806.gmicvoicechat.GMicHub;
import com.g2806.gmicvoicechat.GMicHooks;
import com.g2806.gmicvoicechat.GMicMicrophone;
import com.g2806.gmicvoicechat.GMicVoiceChat;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;

/**
 * The Minecraft side of the mod, shared by every loader: the key that opens
 * the setup screen, the /gmic command, and the chat lines. Each loader only
 * registers these with its own API.
 */
public final class GMicClient {

    public static final KeyMapping.Category CATEGORY =
            KeyMapping.Category.register(Identifier.fromNamespaceAndPath(GMicVoiceChat.MOD_ID, "general"));

    /** Opens the setup screen. J by default; Simple Voice Chat already uses V, M, N and G. */
    public static final KeyMapping OPEN_SETUP = new KeyMapping(
            "key.gmic_voicechat.open_setup", InputConstants.Type.KEYSYM, InputConstants.KEY_J, CATEGORY);

    private static volatile boolean openRequested;
    private static boolean hintShown;

    /** For checking the screen in a dev run: -Dgmicvoicechat.openSetup=true opens it once the game is up. */
    /** For checking the in-world look from the title screen in a dev run: -Dgmicvoicechat.panel=true. */
    static final boolean PANEL_FOR_CHECK = Boolean.getBoolean("gmicvoicechat.panel");
    private static final String OPEN_FOR_CHECK = System.getProperty("gmicvoicechat.openSetup", "");
    private static boolean openForCheck = !OPEN_FOR_CHECK.isEmpty() && !OPEN_FOR_CHECK.equals("false");
    private static int ticks;

    private GMicClient() {
    }

    /** Called by the loader once the client is set up. */
    public static void init() {
        GMicVoiceChat.hub().setNotifier((key, args) -> {
            Minecraft minecraft = Minecraft.getInstance();
            minecraft.execute(() -> chat(minecraft, text(key, (Object[]) args)));
        });
    }

    /** Called by the loader at the end of every client tick. */
    public static void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        while (OPEN_SETUP.consumeClick()) {
            openRequested = true;
        }
        if (openForCheck && ++ticks > 100) {
            openForCheck = false;
            openRequested = true;
        }
        if (openRequested) {
            openRequested = false;
            GMicSetupScreen setup = new GMicSetupScreen(null);
            Screen screen = switch (OPEN_FOR_CHECK) {
                case "help" -> new GMicHelpScreen(setup);
                // Simple Voice Chat's own microphone list, to check the button added to it.
                case "svcmic" -> new de.maxhenkel.voicechat.gui.audiodevice.SelectMicrophoneScreen(null);
                case "svcmenu" -> new de.maxhenkel.voicechat.gui.VoiceChatScreen();
                default -> setup;
            };
            minecraft.setScreenAndShow(screen);
        }

        // Once per game, the first time a world is loaded: where the setup is.
        if (!hintShown && minecraft.player != null) {
            hintShown = true;
            if (!GMicHooks.isGMicSelected() && GMicVoiceChat.config().enabled) {
                chat(minecraft, text("chat.hint", OPEN_SETUP.getTranslatedKeyMessage()));
            }
        }
    }

    /**
     * Opens the setup screen on the next tick. A command runs while the chat
     * screen is still closing, which would close the new screen at once.
     */
    public static void requestOpen() {
        openRequested = true;
    }

    public static Screen createSetupScreen(Screen parent) {
        return new GMicSetupScreen(parent);
    }

    /**
     * The /gmic command for any loader's command source. {@code literal}
     * makes a node of that source type; {@code reply} shows a line to the
     * player who ran it.
     */
    public static <S> LiteralArgumentBuilder<S> command(Function<String, LiteralArgumentBuilder<S>> literal,
                                                        BiConsumer<S, Component> reply) {
        GMicHub hub = GMicVoiceChat.hub();
        return literal.apply("gmic")
                .executes(context -> {
                    requestOpen();
                    return 1;
                })
                .then(literal.apply("status").executes(context -> {
                    for (Component line : statusLines(hub)) {
                        reply.accept(context.getSource(), line);
                    }
                    return 1;
                }))
                .then(literal.apply("allow").executes(context -> {
                    reply.accept(context.getSource(), text(hub.answerApproval(true) ? "chat.allowed" : "chat.nobody_waiting"));
                    return 1;
                }))
                .then(literal.apply("deny").executes(context -> {
                    reply.accept(context.getSource(), text(hub.answerApproval(false) ? "chat.denied" : "chat.nobody_waiting"));
                    return 1;
                }))
                .then(literal.apply("forget").executes(context -> {
                    int count = hub.forget();
                    reply.accept(context.getSource(), count == 0 ? text("chat.forgot_none") : text("chat.forgot", count));
                    return 1;
                }));
    }

    /** The lines /gmic status prints; the setup screen shows the same states. */
    public static List<Component> statusLines(GMicHub hub) {
        List<Component> lines = new ArrayList<>();
        if (!hub.config().enabled) {
            lines.add(text("status.disabled"));
            return lines;
        }
        lines.add(text("status.mode", modeName(hub.config().modeValue())));
        if (hub.config().usesStandalone()) {
            lines.add(text("status.direct.label").append(" ").append(directState(hub)));
        }
        if (hub.config().usesApp()) {
            lines.add(text("status.app.label").append(" ").append(appState(hub)));
        }
        String pending = hub.pendingPhoneName();
        if (pending != null) {
            lines.add(text("status.pending", pending).withStyle(ChatFormatting.GOLD));
        }
        lines.add(GMicHooks.isGMicSelected()
                ? text("status.selected").withStyle(ChatFormatting.GREEN)
                : text("status.not_selected").withStyle(ChatFormatting.YELLOW));
        return lines;
    }

    /** How a state reads: fine, needs a look, a problem, or nothing going on. */
    public enum Tone { GOOD, WARN, BAD, IDLE }

    /**
     * A state in colors for the chat (bright, on the dark chat background)
     * or for the gray panel (dark, readable on light gray).
     */
    public static MutableComponent toned(MutableComponent text, Tone tone, boolean onPanel) {
        if (!onPanel) {
            return text.withStyle(switch (tone) {
                case GOOD -> ChatFormatting.GREEN;
                case WARN -> ChatFormatting.YELLOW;
                case BAD -> ChatFormatting.RED;
                case IDLE -> ChatFormatting.GRAY;
            });
        }
        return text.withColor(switch (tone) {
            case GOOD -> 0x1E7A1E;
            case WARN -> 0x8A5A00;
            case BAD -> 0xB02020;
            case IDLE -> 0x6A6A6A;
        });
    }

    public static MutableComponent directState(GMicHub hub) {
        return directState(hub, false);
    }

    public static MutableComponent directState(GMicHub hub, boolean onPanel) {
        return switch (hub.directState()) {
            case OFF -> toned(text("state.off"), Tone.IDLE, onPanel);
            case PORT_BUSY -> toned(text("state.direct.port_busy", hub.config().standalonePort()), Tone.BAD, onPanel);
            case WAITING -> toned(text("state.direct.waiting"), Tone.IDLE, onPanel);
            case CONNECTED -> toned(text("state.direct.connected", hub.directPhoneName()), Tone.WARN, onPanel);
            case STREAMING -> hub.appState() == GMicHub.AppState.STREAMING
                    // Both send: the GMic app is the one heard.
                    ? toned(text("state.direct.streaming_unused", hub.directPhoneName()), Tone.WARN, onPanel)
                    : toned(text("state.direct.streaming", hub.directPhoneName()), Tone.GOOD, onPanel);
        };
    }

    public static MutableComponent appState(GMicHub hub) {
        return appState(hub, false);
    }

    public static MutableComponent appState(GMicHub hub, boolean onPanel) {
        return switch (hub.appState()) {
            case OFF -> toned(text("state.off"), Tone.IDLE, onPanel);
            case NOT_FOUND -> toned(text("state.app.not_found"), Tone.IDLE, onPanel);
            case CONNECTED -> toned(text("state.app.connected"), Tone.WARN, onPanel);
            case STREAMING -> toned(text("state.app.streaming"), Tone.GOOD, onPanel);
        };
    }

    public static Component modeName(String mode) {
        return text("mode." + mode);
    }

    /** A line of this mod's text, by its key under {@code gmic_voicechat.}. */
    public static MutableComponent text(String key, Object... args) {
        return Component.translatable(GMicVoiceChat.MOD_ID + "." + key, args);
    }

    private static void chat(Minecraft minecraft, Component message) {
        // The player's own system chat exists on every 26.x version; the chat
        // component itself moved between them.
        if (minecraft.player != null) {
            minecraft.player.sendSystemMessage(Component.literal("[GMic] ").withStyle(ChatFormatting.AQUA).append(message));
        }
    }

    /** The microphone list name, for text that tells the player what to pick. */
    public static String deviceName() {
        return GMicMicrophone.DEVICE_NAME;
    }
}
