package dev.twilightwonderland.client.companion;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.companion.RabbitMemory;
import dev.twilightwonderland.item.WonderlandItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ContainerScreenEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import top.theillusivec4.curios.api.type.ICuriosMenu;

import java.lang.ref.WeakReference;

/** A small white glove slides over the equipped watch. Pure foreground art; never catches clicks. */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class RabbitCoverGesture {
    private static WeakReference<AbstractContainerMenu> menu = new WeakReference<>(null);
    private static int started;

    static void start(LocalPlayer player) {
        if (!(player.containerMenu instanceof ICuriosMenu)) return;
        menu = new WeakReference<>(player.containerMenu);
        started = player.tickCount;
    }

    @SubscribeEvent
    public static void draw(ContainerScreenEvent.Render.Foreground event) {
        AbstractContainerMenu current = event.getContainerScreen().getMenu();
        if (current != menu.get()) return;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || RabbitMemory.silentDimension(player.level().dimension().location())) return;
        int age = player.tickCount - started;
        if (age < 0 || age >= 48) return;
        for (Slot slot : current.slots) {
            if (slot.container == player.getInventory() || !slot.isActive()
                    || !slot.getItem().is(WonderlandItems.RABBIT_CHARM.get())) continue;
            int slide = Math.max(0, Math.max(7 - age, age - 39));
            GuiGraphics g = event.getGuiGraphics();
            g.pose().pushPose();
            g.pose().translate(slot.x + slide, slot.y - slide, 300);
            int outline = 0xFF45334F, shade = 0xFFCBBED6, silk = 0xFFFFF5E7;
            g.fill(3, 5, 14, 13, outline);
            g.fill(4, 6, 13, 12, shade);
            g.fill(5, 5, 13, 10, silk);
            for (int i = 0; i < 4; i++) {
                int x = 3 + i * 3, tip = i == 0 ? 11 : i == 2 ? 14 : 13;
                g.fill(x, 9, x + 3, tip + 1, outline);
                g.fill(x, 8, x + 2, tip, i == 0 ? shade : silk);
            }
            g.fill(1, 5, 6, 9, outline);
            g.fill(2, 6, 7, 8, silk);
            g.fill(6, 1, 15, 5, outline);
            g.fill(7, 2, 14, 4, 0xFF8B3049);
            g.fill(10, 2, 12, 4, 0xFFFFD27C);
            g.pose().popPose();
            break;
        }
    }

    private RabbitCoverGesture() {}
}
