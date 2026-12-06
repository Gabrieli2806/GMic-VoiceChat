package com.g2806.gmicvoicechat.mixin;

import com.g2806.gmicvoicechat.client.GMicClient;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Lets the [Accept] and [Refuse] buttons in the chat answer a phone. A command
 * clicked in the chat is sent to the server, which has no /gmic, so the click is
 * answered here first. Optional like the other hooks: without it, typing
 * /gmic allow still works.
 */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin {

    @Inject(method = "sendUnattendedCommand", at = @At("HEAD"), cancellable = true, require = 0)
    private void gmic$answerFromChat(String command, Screen screenAfterCommand, CallbackInfo ci) {
        if (GMicClient.handleClickedCommand(command, screenAfterCommand)) {
            ci.cancel();
        }
    }
}
