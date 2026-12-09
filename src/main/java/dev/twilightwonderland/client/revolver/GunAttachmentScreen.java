package dev.twilightwonderland.client.revolver;

import dev.twilightwonderland.combat.revolver.GunAttachmentSlot;
import dev.twilightwonderland.combat.revolver.menu.GunAttachmentMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public final class GunAttachmentScreen extends AbstractContainerScreen<GunAttachmentMenu> {
    private static final String GUI_KEY = "gui.twilight_wonderland.gun_attachments.";
    private static final int FRAME = 0xFF26231E;
    private static final int PANEL_LIGHT = 0xFFF1EEE7;
    private static final int PANEL_SHADOW = 0xFF77716A;
    private static final int PANEL = 0xFFC4BFB5;
    private static final int SLOT_SHADOW = 0xFF5E5953;
    private static final int SLOT_FILL = 0xFF8E8A83;
    private static final int GUN_SLOT_FILL = 0xFFA69B81;
    private static final int TEXT = 0xFF403C35;
    private static final int PREVIEW_X = 8;
    private static final int PREVIEW_Y = 20;
    private static final int PREVIEW_WIDTH = 50;
    private static final int PREVIEW_HEIGHT = 46;

    private final ItemStack stringIcon = new ItemStack(Items.STRING);

    public GunAttachmentScreen(GunAttachmentMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageHeight = menu.inventoryTop() + 82;
        this.inventoryLabelY = menu.inventoryTop() - 12;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);
        renderTooltip(graphics, mouseX, mouseY);
        if (!menu.getCarried().isEmpty()) return;
        if (isHovering(PREVIEW_X, PREVIEW_Y, PREVIEW_WIDTH, PREVIEW_HEIGHT, mouseX, mouseY)
                && !menu.gunStack().isEmpty()) {
            graphics.renderTooltip(font, menu.gunStack(), mouseX, mouseY);
        }
        for (int i = 0; i < menu.mountTypes().size(); ++i) {
            Slot mount = menu.getSlot(i);
            if (showsString(i) && isHovering(mount.x + 21, mount.y + 18, 30, 14, mouseX, mouseY)) {
                graphics.renderTooltip(font, Component.translatable(GUI_KEY + "binding_cost"), mouseX, mouseY);
            }
        }
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        int x = leftPos;
        int y = topPos;
        int right = x + imageWidth;
        int bottom = y + imageHeight;
        graphics.fill(x, y, right, bottom, FRAME);
        graphics.fill(x + 1, y + 1, right - 1, bottom - 1, PANEL_LIGHT);
        graphics.fill(x + 2, y + 2, right - 1, bottom - 1, PANEL_SHADOW);
        graphics.fill(x + 2, y + 2, right - 2, bottom - 2, PANEL);

        for (Slot slot : menu.slots) {
            well(graphics, x + slot.x - 1, y + slot.y - 1, 18, 18,
                    menu.isGunSlot(slot) ? GUN_SLOT_FILL : SLOT_FILL);
        }
        well(graphics, x + PREVIEW_X, y + PREVIEW_Y, PREVIEW_WIDTH, PREVIEW_HEIGHT, SLOT_FILL);
        graphics.pose().pushPose();
        graphics.pose().translate(x + PREVIEW_X + PREVIEW_WIDTH / 2.0F, y + PREVIEW_Y + PREVIEW_HEIGHT / 2.0F, 0);
        graphics.pose().scale(2.0F, 2.0F, 1.0F);
        graphics.renderItem(menu.gunStack(), -8, -8);
        graphics.pose().popPose();
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        super.renderLabels(graphics, mouseX, mouseY);
        for (int i = 0; i < menu.mountTypes().size(); ++i) {
            Slot mount = menu.getSlot(i);
            Component label = Component.translatable(GUI_KEY + "slot." + menu.mountTypes().get(i).id());
            graphics.drawString(font, label, mount.x + 22, mount.y + 4, TEXT, false);
            if (showsString(i)) {
                graphics.renderItem(stringIcon, mount.x + 20, mount.y + 16);
                graphics.drawString(font, "×1", mount.x + 38, mount.y + 22, TEXT, false);
            }
        }
    }

    private boolean showsString(int index) {
        return menu.mountTypes().get(index) == GunAttachmentSlot.UNDERBARREL && !menu.getSlot(index).hasItem();
    }

    private static void well(GuiGraphics graphics, int x, int y, int width, int height, int fill) {
        graphics.fill(x, y, x + width, y + height, PANEL_LIGHT);
        graphics.fill(x, y, x + width - 1, y + height - 1, SLOT_SHADOW);
        graphics.fill(x + 1, y + 1, x + width - 1, y + height - 1, fill);
    }
}
