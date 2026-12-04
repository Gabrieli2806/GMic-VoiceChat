package com.g2806.gmicvoicechat.mixin;

import com.g2806.gmicvoicechat.client.GMicClient;
import de.maxhenkel.voicechat.gui.audiodevice.SelectDeviceScreen;
import de.maxhenkel.voicechat.gui.audiodevice.SelectMicrophoneScreen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A "GMic setup" button in the corner of Simple Voice Chat's microphone
 * list, where a player choosing a microphone looks for it. Optional like the
 * other hook: if the screen changes, the button is simply missing.
 */
@Mixin(value = SelectDeviceScreen.class, remap = false)
public abstract class SelectDeviceScreenMixin extends Screen {

    protected SelectDeviceScreenMixin(Component title) {
        super(title);
    }

    @Inject(method = "init", at = @At("TAIL"), require = 0, remap = false)
    private void gmic$addSetupButton(CallbackInfo ci) {
        if (!((Object) this instanceof SelectMicrophoneScreen)) {
            return;
        }
        Screen self = this;
        Button button = Button.builder(GMicClient.text("setup.open_button"),
                        b -> minecraft.setScreenAndShow(GMicClient.createSetupScreen(self)))
                .bounds(width - 94, 6, 88, 20).build();
        button.setTooltip(Tooltip.create(GMicClient.text("setup.open_button.tooltip")));
        addRenderableWidget(button);
    }
}
