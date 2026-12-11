package dev.twilightwonderland.client.revolver;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.twilightwonderland.combat.revolver.Cartridge;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.joml.Matrix4f;

import java.util.List;

final class RevolverControlOverlay {
    private static final String GUI = "gui.twilight_wonderland.revolver_controls.";
    private static final int INK = 0xFFF3ECE3;
    private static final int SUBTLE = 0xFFBEB5AA;
    private static final int WARNING = 0xFFE8A86F;
    private static final int PANEL = 0xEC1E1A20;
    private static final List<ItemStack> CARTRIDGE_ICONS = GunAttachmentClient.CARTRIDGES.stream()
            .map(cartridge -> new ItemStack(cartridge.item())).toList();
    private static final ItemStack SELF_ICON = new ItemStack(Items.TARGET);

    static void wheel(GuiGraphics graphics, Font font, int selected, Cartridge current, Component menuKey) {
        int count = CARTRIDGE_ICONS.size() + 1;
        int centerX = graphics.guiWidth() / 2;
        int centerY = graphics.guiHeight() / 2 - 9;
        float outer = Mth.clamp(graphics.guiHeight() * 0.205F, 33.0F, 54.0F);
        float inner = outer * 0.42F;
        double step = 2.0 * Math.PI / count;
        boolean self = selected == count - 1;

        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 500);
        Matrix4f matrix = graphics.pose().last().pose();
        VertexConsumer dial = graphics.bufferSource().getBuffer(RenderType.gui());
        for (int i = 0; i < count; i++) {
            Cartridge cartridge = i == count - 1 ? null : GunAttachmentClient.CARTRIDGES.get(i);
            int accent = cartridge == null ? WARNING : 0xFF000000 | cartridge.color();
            double angle = i * step - Math.PI / 2;
            double start = angle - step / 2 + 0.035, end = angle + step / 2 - 0.035;
            arc(dial, matrix, centerX, centerY, inner, outer, start, end, i == selected ? 0xF457453D : PANEL);
            arc(dial, matrix, centerX, centerY, outer - (i == selected ? 3 : 1), outer, start, end,
                    i == selected ? accent : 0xC86F6059);
            if (cartridge != null && cartridge == current) {
                arc(dial, matrix, centerX, centerY, inner, inner + 1.5F, start, end, accent);
            }
        }
        graphics.flush();
        for (int i = 0; i < count; i++) {
            double angle = i * step - Math.PI / 2;
            float radius = (inner + outer) / 2;
            int x = centerX + (int) Math.round(Math.cos(angle) * radius);
            int y = centerY + (int) Math.round(Math.sin(angle) * radius);
            graphics.renderItem(i == count - 1 ? SELF_ICON : CARTRIDGE_ICONS.get(i), x - 8, y - 8);
        }
        int labelY = centerY + Mth.ceil(outer) + 6;
        drawLine(graphics, font, text("title", "Revolver Controls"), centerX,
                centerY - Mth.ceil(outer) - font.lineHeight - 5, INK);
        drawLine(graphics, font, self ? selfAction() : CARTRIDGE_ICONS.get(selected).getHoverName(), centerX, labelY,
                self ? WARNING : INK);
        Component hint = self ? text("self_wheel_hint", "Release [%s] to prepare only", menuKey)
                : text("wheel_hint", "Scroll to select · Release [%s] to apply", menuKey);
        drawLine(graphics, font, hint, centerX, labelY + font.lineHeight + 3, SUBTLE);
        graphics.pose().popPose();
    }

    static void selfPrompt(GuiGraphics graphics, Font font, RevolverInputState input, Component menuKey, Component useKey) {
        Component hint = switch (input.phase()) {
            case PREPARING -> text("self_pending", "Preparing… · Press [%s] to cancel", menuKey);
            case READY -> input.useDown()
                    ? text("self_release_use", "Release [%s], then press again · [%s] cancels", useKey, menuKey)
                    : text("self_ready", "Press [%s] to confirm · [%s] cancels", useKey, menuKey);
            case CONFIRM_PRESSED, CONFIRMING -> text("self_confirming", "Waiting for server…");
            default -> switch (input.feedback()) {
                case FIRED -> text("self_fired", "Action completed");
                case UNAVAILABLE -> text("unavailable", "Action unavailable");
                case NONE -> null;
            };
        };
        if (hint == null) return;
        var title = selfAction();
        int x = graphics.guiWidth() / 2;
        int y = Math.max(graphics.guiHeight() / 2 + 44, graphics.guiHeight() - 78);
        int halfWidth = Math.min((graphics.guiWidth() - 4) / 2, Math.max(font.width(title), font.width(hint)) / 2 + 8);
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 500);
        graphics.fill(x - halfWidth, y - 5, x + halfWidth, y + font.lineHeight * 2 + 7, PANEL);
        graphics.fill(x - halfWidth, y - 5, x + halfWidth, y - 4, WARNING);
        drawLine(graphics, font, title, x, y, WARNING);
        drawLine(graphics, font, hint, x, y + font.lineHeight + 3, INK);
        graphics.pose().popPose();
    }

    private static Component selfAction() {
        return text("self_action", "Self-directed action");
    }

    private static Component text(String suffix, String fallback, Object... arguments) {
        return Component.translatableWithFallback(GUI + suffix, fallback, arguments);
    }

    private static void drawLine(GuiGraphics graphics, Font font, Component text, int x, int y, int color) {
        int width = font.width(text);
        float scale = Math.min(1.0F, (graphics.guiWidth() - 16.0F) / Math.max(1, width));
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0);
        graphics.pose().scale(scale, scale, 1);
        graphics.drawCenteredString(font, text, 0, 0, color);
        graphics.pose().popPose();
    }

    private static void arc(VertexConsumer vertices, Matrix4f pose, int x, int y, float inner, float outer,
                            double start, double end, int color) {
        for (int i = 0; i < 8; i++) {
            double a = Mth.lerp(i / 8.0, start, end);
            double b = Mth.lerp((i + 1) / 8.0, start, end);
            point(vertices, pose, x, y, inner, a, color);
            point(vertices, pose, x, y, inner, b, color);
            point(vertices, pose, x, y, outer, b, color);
            point(vertices, pose, x, y, outer, a, color);
        }
    }

    private static void point(VertexConsumer vertices, Matrix4f pose, int x, int y, float radius, double angle, int color) {
        vertices.vertex(pose, x + (float) Math.cos(angle) * radius, y + (float) Math.sin(angle) * radius, 0)
                .color(color >> 16 & 255, color >> 8 & 255, color & 255, color >>> 24).endVertex();
    }

    private RevolverControlOverlay() {}
}
