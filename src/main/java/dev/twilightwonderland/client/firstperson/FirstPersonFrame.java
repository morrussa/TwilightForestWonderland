package dev.twilightwonderland.client.firstperson;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

public record FirstPersonFrame(Minecraft minecraft, LocalPlayer player, float partialTick) {
    public boolean firstPerson() {
        return (minecraft.screen == null || dev.twilightwonderland.client.item.DealerScreen.isTableOpen())
                && !player.isSpectator()
                && minecraft.options.getCameraType().isFirstPerson()
                && minecraft.getCameraEntity() == player;
    }

    public boolean hudVisible() {
        return !minecraft.options.hideGui && minecraft.screen == null;
    }

    public float effectScale() {
        return minecraft.options.screenEffectScale().get().floatValue();
    }
}
