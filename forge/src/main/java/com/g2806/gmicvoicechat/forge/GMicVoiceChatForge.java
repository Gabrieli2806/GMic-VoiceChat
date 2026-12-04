package com.g2806.gmicvoicechat.forge;

import com.g2806.gmicvoicechat.GMicVoiceChat;
import com.g2806.gmicvoicechat.client.GMicClient;
import net.minecraft.commands.Commands;
import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLPaths;

@Mod(GMicVoiceChat.MOD_ID)
public final class GMicVoiceChatForge {

    public GMicVoiceChatForge(FMLJavaModLoadingContext context) {
        GMicVoiceChat.init(FMLPaths.CONFIGDIR.get());
        GMicClient.init();

        // "Config" button in the mod list.
        context.registerExtensionPoint(ConfigScreenHandler.ConfigScreenFactory.class,
                () -> new ConfigScreenHandler.ConfigScreenFactory((minecraft, parent) -> GMicClient.createSetupScreen(parent)));

        RegisterKeyMappingsEvent.BUS.addListener(event -> event.register(GMicClient.OPEN_SETUP));
        TickEvent.ClientTickEvent.Post.BUS.addListener(event -> GMicClient.tick());
        RegisterClientCommandsEvent.BUS.addListener(event -> event.getDispatcher().register(
                GMicClient.command(Commands::literal, (source, line) -> source.sendSuccess(() -> line, false))));
    }
}
