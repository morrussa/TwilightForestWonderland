package dev.twilightwonderland.client.bond;

import dev.twilightwonderland.bond.NpcBondRecord;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/** A bottom-aligned conversation strip. The actor and the centre of the screen stay unobstructed. */
public abstract class BondDialogueScreen extends Screen {
    private record Choice(Component label, boolean enabled, boolean highlight, Runnable action) {}
    private static final int LINE = 11;
    private static final int INK = 0xfff5eee4;
    private final int paper, trim, accent;
    private final List<Choice> choices = new ArrayList<>();
    private int bond;
    private boolean lowSen;
    private int elapsed, visible, left, top, panelWidth;
    private String speech = "";

    protected BondDialogueScreen(Component name, int paper, int trim, int accent) {
        super(name);
        this.paper = paper;
        this.trim = trim;
        this.accent = accent;
    }

    protected final void say(Component text, int bond, boolean lowSen) {
        speech = text == null ? "" : text.getString();
        this.bond = bond;
        this.lowSen = lowSen;
        visible = elapsed = 0;
        if (font != null) rebuildWidgets();
    }

    protected abstract void choices();
    protected abstract boolean advanceCooldowns();

    protected final void add(Component label, boolean enabled, boolean highlight, Runnable action) {
        choices.add(new Choice(label, enabled, highlight, action));
    }

    @Override protected void init() { rebuildWidgets(); }
    @Override public boolean isPauseScreen() { return false; }

    @Override
    protected void rebuildWidgets() {
        clearWidgets();
        choices.clear();
        choices();
        add(Component.translatable("gui.twilight_wonderland.dialogue.close"), true, false, this::onClose);
        panelWidth = Math.min(width - 16, 496);
        left = (width - panelWidth) / 2;
        int span = panelWidth - 18;
        int count = choices.size();
        int rows = choices.stream().anyMatch(c -> font.width(c.label) + 8 > span / count) ? 2 : 1;
        int lineCount = Math.max(1, font.split(Component.literal(speech), span).size());
        int bar = height - 10 - rows * 18;
        top = bar - 21 - LINE * lineCount;
        int index = 0;
        for (int row = 0; row < rows; row++) {
            int cols = (count - index + rows - row - 1) / (rows - row);
            for (int col = 0; col < cols; col++) {
                int x = col * span / cols;
                int w = (col + 1) * span / cols - x - 2;
                addRenderableWidget(new TextChoice(left + 9 + x, bar + row * 18, w, choices.get(index++)));
            }
        }
    }

    @Override
    public void tick() {
        visible = Math.min(speech.length(), visible + 2);
        if (++elapsed % 20 == 0 && advanceCooldowns()) rebuildWidgets();
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_SPACE && visible < speech.length()) {
            visible = speech.length();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partialTick) {
        int x = left + 9, right = left + panelWidth - 9;
        int color = lowSen ? accent : trim;
        g.fill(left, top, left + panelWidth, height - 6, paper);
        g.fill(left, top, left + panelWidth, top + 1, 0x80423842);
        g.fill(x, top, x + font.width(title), top + 1, color);
        g.drawString(font, title, x, top + 5, color, false);
        int fill = Mth.clamp(bond * 45 / NpcBondRecord.MAX_BOND, 0, 45);
        g.fill(right - 45, top + 9, right, top + 11, 0x55ffffff);
        g.fill(right - 45, top + 9, right - 45 + fill, top + 11, accent);
        if (mx >= right - 48 && mx < right + 3 && my >= top && my < top + 16) {
            setTooltipForNextRenderPass(Component.literal(bond + " / " + NpcBondRecord.MAX_BOND));
        }
        var lines = font.split(Component.literal(speech.substring(0, visible)), panelWidth - 18);
        for (int i = 0; i < lines.size(); i++)
            g.drawString(font, lines.get(i), x, top + 17 + i * LINE, INK, false);
        super.render(g, mx, my, partialTick);
    }

    private final class TextChoice extends AbstractButton {
        private final Choice choice;
        private final String text;

        TextChoice(int x, int y, int w, Choice choice) {
            super(x, y, w, 16, choice.label);
            this.choice = choice;
            active = choice.enabled;
            String label = choice.label.getString();
            if (font.width(label) > w - 6) {
                setTooltip(Tooltip.create(choice.label));
                text = font.plainSubstrByWidth(label, w - 6 - font.width("…")) + "…";
            } else text = label;
        }

        @Override public void onPress() { if (active) choice.action.run(); }

        @Override
        protected void renderWidget(GuiGraphics g, int mx, int my, float pt) {
            boolean focus = active && isHoveredOrFocused();
            int color = choice.highlight ? accent : trim;
            g.fill(getX(), getY(), getX() + width, getY() + height, focus ? 0x35ffffff : 0x12ffffff);
            if (focus) g.fill(getX(), getY() + 15, getX() + width, getY() + 16, color);
            g.drawCenteredString(font, text, getX() + width / 2, getY() + 4,
                    !active ? 0xff938a94 : focus ? INK : choice.highlight ? accent : trim);
        }

        @Override protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }
}
