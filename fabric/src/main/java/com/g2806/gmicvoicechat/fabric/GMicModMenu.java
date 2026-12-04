package com.g2806.gmicvoicechat.fabric;

import com.g2806.gmicvoicechat.client.GMicClient;
import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;

/** The "Config" button in Mod Menu's list opens the GMic setup. Only loaded when Mod Menu is installed. */
public final class GMicModMenu implements ModMenuApi {

    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return GMicClient::createSetupScreen;
    }
}
