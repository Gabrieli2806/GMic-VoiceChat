package com.g2806.gmicvoicechat.mixin;

import com.g2806.gmicvoicechat.GMicHooks;
import de.maxhenkel.voicechat.voice.client.microphone.Microphone;
import de.maxhenkel.voicechat.voice.client.microphone.MicrophoneManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/**
 * Adds the GMic microphone to Simple Voice Chat.
 *
 * Its public API has no way to provide a microphone, only to mix audio into
 * one that already exists, and a PC with no microphone never gets that far.
 * So the two places that list and open microphones are hooked instead. Both
 * injections are optional ({@code require = 0}): if a future Simple Voice Chat
 * moves these methods, the game still starts and only the GMic microphone is
 * missing.
 */
@Mixin(value = MicrophoneManager.class, remap = false)
public abstract class MicrophoneManagerMixin {

    @Inject(method = "deviceNames", at = @At("RETURN"), cancellable = true, require = 0, remap = false)
    private static void gmic$listMicrophone(CallbackInfoReturnable<List<String>> cir) {
        cir.setReturnValue(GMicHooks.withGMic(cir.getReturnValue()));
    }

    @Inject(method = "createMicrophone", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static void gmic$openMicrophone(CallbackInfoReturnable<Microphone> cir) {
        Microphone microphone = GMicHooks.createIfSelected();
        if (microphone != null) {
            cir.setReturnValue(microphone);
        }
    }
}
