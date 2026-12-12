package com.modsync;

import com.modsync.ui.ModSyncScreen;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;

@Mod("modsync")
public final class ModSyncMod {

    public ModSyncMod() {
        MinecraftForge.EVENT_BUS.addListener(ModSyncMod::onScreenInit);
    }

    private static void onScreenInit(ScreenEvent.Init.Post event) {
        if (!(event.getScreen() instanceof PauseScreen)
                && !(event.getScreen() instanceof JoinMultiplayerScreen)) {
            return;
        }
        event.addListener(Button.builder(Component.literal("模组同步"), b ->
                        event.getScreen().getMinecraft().setScreen(new ModSyncScreen(event.getScreen())))
                .bounds(event.getScreen().width - 104, 8, 96, 20).build());
    }
}
