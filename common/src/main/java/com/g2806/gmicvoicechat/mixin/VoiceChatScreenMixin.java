package com.g2806.gmicvoicechat.mixin;

import com.g2806.gmicvoicechat.client.GMicClient;
import de.maxhenkel.voicechat.gui.VoiceChatScreen;
import de.maxhenkel.voicechat.gui.VoiceChatScreenBase;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A "GMic" button in Simple Voice Chat's own menu (the one its V key opens),
 * between its Settings and Group buttons, where there is room for exactly
 * one more. Optional like the other hooks.
 */
@Mixin(value = VoiceChatScreen.class, remap = false)
public abstract class VoiceChatScreenMixin extends VoiceChatScreenBase {

    protected VoiceChatScreenMixin(Component title, int xSize, int ySize) {
        super(title, xSize, ySize);
    }

    @Inject(method = "init", at = @At("TAIL"), require = 0, remap = false)
    private void gmic$addButton(CallbackInfo ci) {
        // Settings ends 81 pixels in and Group starts 81 pixels before the right edge.
        int left = guiLeft + 6 + 75 + 2;
        int right = guiLeft + xSize - 6 - 75 + 1 - 2;
        if (right - left < 24) {
            return;
        }
        Screen self = this;
        Button button = Button.builder(GMicClient.text("menu.button"),
                        b -> minecraft.setScreenAndShow(GMicClient.createSetupScreen(self)))
                .bounds(left, guiTop + 6 + 15, right - left, 20).build();
        button.setTooltip(Tooltip.create(GMicClient.text("setup.open_button.tooltip")));
        addRenderableWidget(button);
    }
}
