package com.g2806.gmicvoicechat.neoforge;

import com.g2806.gmicvoicechat.GMicVoiceChat;
import com.g2806.gmicvoicechat.client.GMicClient;
import net.minecraft.commands.Commands;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;

@Mod(value = GMicVoiceChat.MOD_ID, dist = Dist.CLIENT)
public final class GMicVoiceChatNeoForge {

    public GMicVoiceChatNeoForge(IEventBus modBus, ModContainer container) {
        GMicVoiceChat.init(FMLPaths.CONFIGDIR.get());
        GMicClient.init();

        // "Config" button in the mod list.
        container.registerExtensionPoint(IConfigScreenFactory.class, (mod, parent) -> GMicClient.createSetupScreen(parent));

        modBus.addListener(RegisterKeyMappingsEvent.class, event -> event.register(GMicClient.OPEN_SETUP));
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> GMicClient.tick());
        NeoForge.EVENT_BUS.addListener(RegisterClientCommandsEvent.class, event -> event.getDispatcher().register(
                GMicClient.command(Commands::literal, (source, line) -> source.sendSuccess(() -> line, false))));
    }
}
