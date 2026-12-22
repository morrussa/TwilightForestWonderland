package dev.twilightwonderland.client.companion;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.item.WonderlandItems;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class RuleHud {
    private static boolean loan;
    private static long flash;
    private static int glances;

    @SubscribeEvent
    public static void glance(net.minecraftforge.client.event.ScreenEvent.Opening event) {
        var p = Minecraft.getInstance().player;
        if (!(event.getScreen() instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen)
                || p == null || dev.twilightwonderland.sen.ClientSen.get() > 25
                || !ClientCompanionState.isOneHpWatchActive()) return;
        if (++glances % 42 == 0)
            p.displayClientMessage(net.minecraft.network.chat.Component.translatable("rule.twilight_wonderland.half"), false);
    }

    public static void receive(int t) {
        loan = t > 0;
        flash = t == 80 ? net.minecraft.Util.getMillis() + 900 : 0;
    }

    @SubscribeEvent
    public static void leave(ClientPlayerNetworkEvent.LoggingOut event) { receive(0); glances = 0; }

    @SubscribeEvent
    public static void draw(RenderGuiOverlayEvent.Pre event) {
        var mc = Minecraft.getInstance();
        var p = mc.player;
        if (p == null || !event.getOverlay().id().equals(VanillaGuiOverlay.PLAYER_HEALTH.id())
                || !(loan || ClientCompanionState.isOneHpWatchActive())) return;
        event.setCanceled(true);
        var g = event.getGuiGraphics();
        int x = g.guiWidth() / 2 - 91, y = g.guiHeight() - 40;
        g.drawString(mc.font, "♥ " + (int)Math.ceil(p.getHealth()), x, y, 0xffff6666);
        float basePool = ClientCompanionState.watchBasePool();
        float temporaryPool = Math.max(0.0F, p.getAbsorptionAmount() - basePool);
        g.drawString(mc.font, "+" + (int)Math.ceil(temporaryPool), x + 33, y, 0xffffcc45);
        g.drawString(mc.font, "◈" + (int)Math.ceil(basePool), x + 74, y, 0xffb989ff);
        if (loan && net.minecraft.Util.getMillis() < flash)
            g.renderItem(new ItemStack(WonderlandItems.RABBIT_CHARM.get()), x, y - 19);
    }
}
