package com.g2806.gmicvoicechat.fabric;

import com.g2806.gmicvoicechat.GMicVoiceChat;
import com.g2806.gmicvoicechat.client.GMicClient;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.loader.api.FabricLoader;

public final class GMicVoiceChatFabricClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        GMicVoiceChat.init(FabricLoader.getInstance().getConfigDir());
        GMicClient.init();

        // These Fabric API modules ship inside Simple Voice Chat, so players need nothing extra.
        KeyMappingHelper.registerKeyMapping(GMicClient.OPEN_SETUP);
        ClientTickEvents.END_CLIENT_TICK.register(client -> GMicClient.tick());
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> dispatcher.register(
                GMicClient.command(LiteralArgumentBuilder::literal, (source, line) -> source.sendFeedback(line))));
    }
}
