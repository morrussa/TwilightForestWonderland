package dev.twilightwonderland.client.companion;

import dev.twilightwonderland.companion.*;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

/**
 * TouhouLittleMaid-inspired gothic Wonderland companion screen for the White Rabbit:
 * - Left sidebar: live 3D rotating rabbit model, HP/Armor/Calibration bars, quick controls
 * - Top tabs: Backpack (27 slots), Curios (player-identical, paginated), Tactics & Calibration
 * - Top-right: 4 armor + 2 hand equipment slots + quick Talk/Calibrate/Recall actions
 * - Direct one-click switching between Target Strategies (Focus Small / Boss / Balanced / Survival)
 *   and Combat Styles (Melee / Ranged)
 */
public final class CompanionScreen extends AbstractContainerScreen<CompanionMenu> {
    // Gothic dark-indigo & tarnished-brass palette
    private static final int COL_BG_OUTER = 0xFF14111E;
    private static final int COL_BG_INNER = 0xFF1E1A2D;
    private static final int COL_PANEL = 0xFF28223A;
    private static final int COL_BORDER_GOLD = 0xFFC5A467;
    private static final int COL_BORDER_DARK = 0xFF0D0B14;
    private static final int COL_SLOT_BG = 0xFF161321;
    private static final int COL_SLOT_HI = 0xFF3E3654;
    private static final int COL_SLOT_LO = 0xFF0A0810;
    private static final int COL_TAB_ACTIVE = 0xFF2E2744;
    private static final int COL_TAB_IDLE = 0xFF1A1628;
    private static final int COL_TEXT_MAIN = 0xFFF2E8D5;
    private static final int COL_TEXT_MUTED = 0xFFABA2BC;

    public CompanionScreen(CompanionMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        this.imageWidth = 256;
        this.imageHeight = 228;
    }

    @Override
    protected void init() {
        super.init();
        buildCompanionWidgets();
    }

    private void buildCompanionWidgets() {
        clearWidgets();
        WonderlandCompanion companion = menu.companion();
        if (companion == null) return;

        int lx = leftPos;
        int ty = topPos;

        // Top THM-style folder tabs
        int tabX = lx + 88;
        if (menu.backpackEnabled()) {
            addTabButton(tabX, ty - 18, 52, 18,
                    Component.translatable("gui.twilight_wonderland.companion.tab.backpack"),
                    CompanionMenu.TAB_BACKPACK);
            tabX += 54;
        }
        if (menu.curiosEnabled()) {
            addTabButton(tabX, ty - 18, 52, 18,
                    Component.translatable("gui.twilight_wonderland.companion.tab.curios"),
                    CompanionMenu.TAB_CURIOS);
            tabX += 54;
        }
        addTabButton(tabX, ty - 18, 56, 18,
                Component.translatable("gui.twilight_wonderland.companion.tab.tactics"),
                CompanionMenu.TAB_TACTICS);

        // Left sidebar quick controls (always visible on every tab)
        addRenderableWidget(Button.builder(
                        Component.translatable("gui.twilight_wonderland.companion.btn.task",
                                Component.translatable(companion.currentTask().translationKey())),
                        btn -> CompanionNetwork.sendAction(menu.entityId(), CompanionNetwork.Action.CYCLE_TASK, 0))
                .bounds(lx + 8, ty + 118, 74, 16)
                .tooltip(Tooltip.create(Component.translatable("gui.twilight_wonderland.companion.tip.task")))
                .build());

        addRenderableWidget(Button.builder(
                        Component.translatable("gui.twilight_wonderland.companion.btn.strategy",
                                Component.translatable(companion.targetStrategy().translationKey())),
                        btn -> CompanionNetwork.sendAction(menu.entityId(), CompanionNetwork.Action.SET_STRATEGY,
                                companion.targetStrategy().next().ordinal()))
                .bounds(lx + 8, ty + 137, 74, 16)
                .tooltip(Tooltip.create(Component.translatable(companion.targetStrategy().descriptionKey())))
                .build());

        addRenderableWidget(Button.builder(
                        Component.translatable("gui.twilight_wonderland.companion.btn.style",
                                Component.translatable(companion.combatStyle().translationKey())),
                        btn -> CompanionNetwork.sendAction(menu.entityId(), CompanionNetwork.Action.SET_COMBAT_STYLE,
                                companion.combatStyle().toggle().ordinal()))
                .bounds(lx + 8, ty + 156, 74, 16)
                .tooltip(Tooltip.create(Component.translatable(companion.combatStyle().descriptionKey())))
                .build());

        addRenderableWidget(Button.builder(
                        Component.translatable(companion.pickupEnabled()
                                ? "gui.twilight_wonderland.companion.btn.pickup_on"
                                : "gui.twilight_wonderland.companion.btn.pickup_off"),
                        btn -> CompanionNetwork.sendAction(menu.entityId(), CompanionNetwork.Action.TOGGLE_PICKUP, 0))
                .bounds(lx + 8, ty + 175, 74, 16)
                .build());

        addRenderableWidget(Button.builder(
                        Component.translatable("gui.twilight_wonderland.companion.btn.hug"),
                        btn -> {
                            CompanionNetwork.sendAction(menu.entityId(), CompanionNetwork.Action.HUG, 0);
                            onClose();
                        })
                .bounds(lx + 8, ty + 202, 36, 16)
                .build());

        addRenderableWidget(Button.builder(
                        Component.translatable("gui.twilight_wonderland.companion.btn.recall_short"),
                        btn -> {
                            CompanionNetwork.sendAction(menu.entityId(), CompanionNetwork.Action.RECALL, 0);
                            onClose();
                        })
                .bounds(lx + 46, ty + 202, 36, 16)
                .tooltip(Tooltip.create(Component.translatable("gui.twilight_wonderland.companion.tip.recall")))
                .build());

        // Top-right quick Dialogue button next to equipment strip — transitions seamlessly to live 3D RabbitDialogueScreen
        addRenderableWidget(Button.builder(
                        Component.translatable("gui.twilight_wonderland.companion.btn.talk"),
                        btn -> CompanionNetwork.sendDialogueRequest(CompanionNetwork.DialogueAction.OPEN))
                .bounds(lx + 206, ty + 19, 44, 16)
                .tooltip(Tooltip.create(Component.translatable("gui.twilight_wonderland.companion.tip.talk")))
                .build());

        // Tab-specific controls
        if (menu.tab() == CompanionMenu.TAB_BACKPACK) {
            // Clean non-combat care bar below the 27 backpack slots (no duplicate combat strategy clutter!)
            addRenderableWidget(Button.builder(
                            Component.translatable("gui.twilight_wonderland.dialogue.act.pat"),
                            btn -> CompanionNetwork.sendAction(menu.entityId(), CompanionNetwork.Action.PAT, 0))
                    .bounds(lx + 89, ty + 119, 50, 16)
                    .tooltip(Tooltip.create(Component.translatable("gui.twilight_wonderland.dialogue.act.pat.tip")))
                    .build());
            addRenderableWidget(Button.builder(
                            Component.translatable(companion.seated()
                                    ? "gui.twilight_wonderland.dialogue.act.follow"
                                    : "gui.twilight_wonderland.dialogue.act.sit"),
                            btn -> CompanionNetwork.sendDialogueRequest(CompanionNetwork.DialogueAction.TOGGLE_SIT))
                    .bounds(lx + 143, ty + 119, 52, 16)
                    .tooltip(Tooltip.create(Component.translatable("gui.twilight_wonderland.dialogue.act.sit.tip")))
                    .build());
            addRenderableWidget(Button.builder(
                            Component.translatable("gui.twilight_wonderland.companion.btn.talk"),
                            btn -> CompanionNetwork.sendDialogueRequest(CompanionNetwork.DialogueAction.OPEN))
                    .bounds(lx + 199, ty + 119, 51, 16)
                    .tooltip(Tooltip.create(Component.translatable("gui.twilight_wonderland.companion.tip.talk")))
                    .build());
        } else if (menu.tab() == CompanionMenu.TAB_CURIOS) {
            if (menu.totalCuriosPages() > 1) {
                Button prev = Button.builder(Component.literal("<"), btn -> {
                    if (menu.curiosPage() > 0) {
                        CompanionNetwork.sendSwitchTab(menu.entityId(), CompanionMenu.TAB_CURIOS, menu.curiosPage() - 1);
                    }
                }).bounds(lx + 132, ty + 121, 20, 15).build();
                prev.active = menu.curiosPage() > 0;
                addRenderableWidget(prev);

                Button next = Button.builder(Component.literal(">"), btn -> {
                    if (menu.curiosPage() + 1 < menu.totalCuriosPages()) {
                        CompanionNetwork.sendSwitchTab(menu.entityId(), CompanionMenu.TAB_CURIOS, menu.curiosPage() + 1);
                    }
                }).bounds(lx + 188, ty + 121, 20, 15).build();
                next.active = menu.curiosPage() + 1 < menu.totalCuriosPages();
                addRenderableWidget(next);
            }
        } else if (menu.tab() == CompanionMenu.TAB_TACTICS) {
            CompanionTargetStrategy[] strategies = CompanionTargetStrategy.values();
            for (int i = 0; i < strategies.length; i++) {
                CompanionTargetStrategy s = strategies[i];
                int col = i % 2;
                int row = i / 2;
                addRenderableWidget(Button.builder(
                                Component.translatable(s.translationKey()),
                                btn -> CompanionNetwork.sendAction(menu.entityId(), CompanionNetwork.Action.SET_STRATEGY, s.ordinal()))
                        .bounds(lx + 90 + col * 81, ty + 48 + row * 18, 79, 16)
                        .tooltip(Tooltip.create(Component.translatable(s.descriptionKey())))
                        .build());
            }
            addRenderableWidget(Button.builder(
                            Component.translatable(CompanionCombatStyle.MELEE.translationKey()),
                            btn -> CompanionNetwork.sendAction(menu.entityId(), CompanionNetwork.Action.SET_COMBAT_STYLE,
                                    CompanionCombatStyle.MELEE.ordinal()))
                    .bounds(lx + 90, ty + 88, 79, 16)
                    .tooltip(Tooltip.create(Component.translatable(CompanionCombatStyle.MELEE.descriptionKey())))
                    .build());
            addRenderableWidget(Button.builder(
                            Component.translatable(CompanionCombatStyle.RANGED.translationKey()),
                            btn -> CompanionNetwork.sendAction(menu.entityId(), CompanionNetwork.Action.SET_COMBAT_STYLE,
                                    CompanionCombatStyle.RANGED.ordinal()))
                    .bounds(lx + 171, ty + 88, 79, 16)
                    .tooltip(Tooltip.create(Component.translatable(CompanionCombatStyle.RANGED.descriptionKey())))
                    .build());

            addRenderableWidget(Button.builder(
                            Component.translatable("gui.twilight_wonderland.companion.btn.open_dialogue"),
                            btn -> CompanionNetwork.sendDialogueRequest(CompanionNetwork.DialogueAction.OPEN))
                    .bounds(lx + 90, ty + 121, 160, 16)
                    .tooltip(Tooltip.create(Component.translatable("gui.twilight_wonderland.companion.tip.talk")))
                    .build());
        }
    }

    private void addTabButton(int x, int y, int w, int h, Component label, int targetTab) {
        Button tabBtn = Button.builder(label, btn -> {
            if (menu.tab() != targetTab) {
                CompanionNetwork.sendSwitchTab(menu.entityId(), targetTab, 0);
            }
        }).bounds(x, y, w, h).build();
        tabBtn.active = (menu.tab() != targetTab);
        addRenderableWidget(tabBtn);
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        // Refresh button labels smoothly when synced entity state updates
        WonderlandCompanion companion = menu.companion();
        if (companion != null && companion.tickCount % 5 == 0) {
            refreshDynamicLabels(companion);
        }
    }

    private void refreshDynamicLabels(WonderlandCompanion companion) {
        // Re-sync quick sidebar labels without disrupting clicks
        if (renderables.size() < 8) return;
        for (var widget : children()) {
            if (widget instanceof Button btn) {
                int relX = btn.getX() - leftPos;
                int relY = btn.getY() - topPos;
                if (relX == 8 && relY == 118) {
                    btn.setMessage(Component.translatable("gui.twilight_wonderland.companion.btn.task",
                            Component.translatable(companion.currentTask().translationKey())));
                } else if (relX == 8 && relY == 137) {
                    btn.setMessage(Component.translatable("gui.twilight_wonderland.companion.btn.strategy",
                            Component.translatable(companion.targetStrategy().translationKey())));
                    btn.setTooltip(Tooltip.create(Component.translatable(companion.targetStrategy().descriptionKey())));
                } else if (relX == 8 && relY == 156) {
                    btn.setMessage(Component.translatable("gui.twilight_wonderland.companion.btn.style",
                            Component.translatable(companion.combatStyle().translationKey())));
                    btn.setTooltip(Tooltip.create(Component.translatable(companion.combatStyle().descriptionKey())));
                } else if (relX == 8 && relY == 175) {
                    btn.setMessage(Component.translatable(companion.pickupEnabled()
                            ? "gui.twilight_wonderland.companion.btn.pickup_on"
                            : "gui.twilight_wonderland.companion.btn.pickup_off"));
                } else if (relX == 143 && relY == 119) {
                    btn.setMessage(Component.translatable(companion.seated()
                            ? "gui.twilight_wonderland.dialogue.act.follow"
                            : "gui.twilight_wonderland.dialogue.act.sit"));
                }
            }
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);
        renderActiveHighlights(graphics);
        renderTooltip(graphics, mouseX, mouseY);
    }

    private void renderActiveHighlights(GuiGraphics graphics) {
        WonderlandCompanion companion = menu.companion();
        if (companion == null) return;
        CompanionTargetStrategy curStrat = companion.targetStrategy();
        CompanionCombatStyle curStyle = companion.combatStyle();
        int lx = leftPos;
        int ty = topPos;

        if (menu.tab() == CompanionMenu.TAB_TACTICS) {
            int col = curStrat.ordinal() % 2;
            int row = curStrat.ordinal() / 2;
            drawHighlightOutline(graphics, lx + 90 + col * 81, ty + 48 + row * 18, 79, 16, 0xFF000000 | curStrat.accentColor());
            int cx = curStyle == CompanionCombatStyle.MELEE ? lx + 90 : lx + 171;
            drawHighlightOutline(graphics, cx, ty + 88, 79, 16, 0xFF000000 | curStyle.accentColor());
        }
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        int lx = leftPos;
        int ty = topPos;

        // Outer gothic brass-trimmed panel
        graphics.fill(lx - 1, ty - 1, lx + imageWidth + 1, ty + imageHeight + 1, COL_BORDER_DARK);
        graphics.fill(lx, ty, lx + imageWidth, ty + imageHeight, COL_BORDER_GOLD);
        graphics.fill(lx + 1, ty + 1, lx + imageWidth - 1, ty + imageHeight - 1, COL_BG_OUTER);
        graphics.fill(lx + 3, ty + 3, lx + imageWidth - 3, ty + imageHeight - 3, COL_BG_INNER);

        // Header bar accent
        graphics.fill(lx + 4, ty + 4, lx + imageWidth - 4, ty + 15, 0xFF231D35);
        graphics.fill(lx + 4, ty + 15, lx + imageWidth - 4, ty + 16, 0xFF5A4834);

        // Left sidebar panel
        graphics.fill(lx + 6, ty + 17, lx + 84, ty + 222, COL_PANEL);
        drawBorder(graphics, lx + 6, ty + 17, 78, 205, 0xFF473D5E);

        // Live 3D White Rabbit viewport
        graphics.fill(lx + 9, ty + 19, lx + 81, ty + 87, 0xFF100E18);
        drawBorder(graphics, lx + 9, ty + 19, 72, 68, 0xFF6B583D);

        WonderlandCompanion companion = menu.companion();
        if (companion != null) {
            InventoryScreen.renderEntityInInventoryFollowsMouse(
                    graphics,
                    lx + 45,
                    ty + 81,
                    28,
                    (float) (lx + 45) - mouseX,
                    (float) (ty + 48) - mouseY,
                    companion);

            // Health bar (sleek 3px bar under HP label)
            float hpRatio = Mth.clamp(companion.getHealth() / Math.max(1.0F, companion.getMaxHealth()), 0.0F, 1.0F);
            graphics.fill(lx + 9, ty + 97, lx + 81, ty + 100, 0xFF120E18);
            graphics.fill(lx + 9, ty + 97, lx + 9 + (int) (72 * hpRatio), ty + 100,
                    hpRatio < 0.35F ? 0xFFD94A58 : 0xFFE06C88);

            // Calibration bar (sleek 3px bar under Calibration label)
            float bondRatio = Mth.clamp(companion.syncedBond() / (float) CompanionRecord.MAX_BOND, 0.0F, 1.0F);
            graphics.fill(lx + 9, ty + 111, lx + 81, ty + 114, 0xFF120E18);
            graphics.fill(lx + 9, ty + 111, lx + 9 + (int) (72 * bondRatio), ty + 114, 0xFF9C7CE8);
        }

        // Right upper equipment & content container
        graphics.fill(lx + 86, ty + 17, lx + 252, ty + 140, COL_PANEL);
        drawBorder(graphics, lx + 86, ty + 17, 166, 123, 0xFF473D5E);
        graphics.fill(lx + 87, ty + 40, lx + 251, ty + 41, 0xFF3F3557);

        // Render recessed slot frames for every active slot in menu
        for (Slot slot : menu.slots) {
            drawSlotBox(graphics, lx + slot.x - 1, ty + slot.y - 1);
        }

        // Tactics or Backpack subtle info card background
        if (menu.tab() == CompanionMenu.TAB_TACTICS) {
            graphics.fill(lx + 89, ty + 106, lx + 250, ty + 119, 0xFF171323);
        } else if (menu.tab() == CompanionMenu.TAB_BACKPACK) {
            graphics.fill(lx + 89, ty + 103, lx + 250, ty + 115, 0xFF171323);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.drawString(font, title, 8, 6, COL_TEXT_MAIN, false);
        WonderlandCompanion companion = menu.companion();
        if (companion == null) return;

        // Compact stats cleanly above their 3px bars
        String hpText = "%d/%d".formatted(Mth.ceil(companion.getHealth()), Mth.ceil(companion.getMaxHealth()));
        String armorText = "⛨" + companion.getArmorValue();
        graphics.drawString(font, hpText + " " + armorText, 9, 88, 0xFFFCE4EC, false);

        int bond = companion.syncedBond();
        int tier = CompanionRecord.covenantLevelForBond(bond);
        Component tierName = Component.translatable(CompanionSync.calibrationTitleKey(tier));
        graphics.drawString(font, tierName.getString() + " " + bond + "%", 9, 102, 0xFFE8DCFF, false);

        if (!menu.equipmentEnabled()) {
            graphics.drawString(font,
                    Component.translatable("gui.twilight_wonderland.companion.disabled_section"),
                    90, 23, COL_TEXT_MUTED, false);
        }

        if (menu.tab() == CompanionMenu.TAB_BACKPACK) {
            Component info = Component.translatable("gui.twilight_wonderland.companion.bag_summary",
                    companion.syncedArchiveCount(),
                    dev.twilightwonderland.narrative.WonderlandArchiveBooks.Folio.values().length,
                    Component.translatable(companion.targetStrategy().translationKey()),
                    Component.translatable(companion.combatStyle().translationKey()));
            graphics.drawString(font, info, 92, 105, COL_TEXT_MUTED, false);
        } else if (menu.tab() == CompanionMenu.TAB_CURIOS) {
            if (menu.totalCuriosSlots() == 0) {
                graphics.drawCenteredString(font,
                        Component.translatable("gui.twilight_wonderland.companion.curios_empty"),
                        169, 78, COL_TEXT_MUTED);
            } else if (menu.totalCuriosPages() > 1) {
                String pageStr = (menu.curiosPage() + 1) + "/" + menu.totalCuriosPages();
                graphics.drawCenteredString(font, pageStr, 170, 125, COL_TEXT_MAIN);
            } else {
                graphics.drawCenteredString(font,
                        Component.translatable("gui.twilight_wonderland.companion.curios_count", menu.totalCuriosSlots()),
                        170, 125, COL_TEXT_MUTED);
            }
        } else if (menu.tab() == CompanionMenu.TAB_TACTICS) {
            Component watchStatus = menu.watchUnlocked()
                    ? Component.translatable("gui.twilight_wonderland.companion.watch_unlocked").withStyle(ChatFormatting.GOLD)
                    : Component.translatable("gui.twilight_wonderland.companion.watch_locked", menu.watchThreshold())
                    .withStyle(ChatFormatting.GRAY);
            graphics.drawString(font, watchStatus, 92, 109, COL_TEXT_MAIN, false);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && menu.companion() != null
                && isInsideModelPreview(mouseX, mouseY)
                && (Minecraft.getInstance().player == null
                || Minecraft.getInstance().player.containerMenu.getCarried().isEmpty())) {
            CompanionNetwork.sendAction(menu.entityId(), CompanionNetwork.Action.PAT, 0);
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private boolean isInsideModelPreview(double mouseX, double mouseY) {
        return mouseX >= leftPos + 9 && mouseX <= leftPos + 81
                && mouseY >= topPos + 19 && mouseY <= topPos + 87;
    }

    @Override
    protected void renderTooltip(GuiGraphics graphics, int mouseX, int mouseY) {
        super.renderTooltip(graphics, mouseX, mouseY);
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.player.containerMenu.getCarried().isEmpty()) {
            Slot hovered = getSlotUnderMouse();
            if (hovered instanceof CompanionCurioSlot curioSlot && !hovered.hasItem()) {
                graphics.renderTooltip(font, Component.literal(curioSlot.slotDisplayName()), mouseX, mouseY);
            } else if (hovered == null && menu.companion() != null && isInsideModelPreview(mouseX, mouseY)) {
                graphics.renderTooltip(font,
                        Component.translatable("gui.twilight_wonderland.companion.tip.pat"),
                        mouseX, mouseY);
            }
        }
    }

    private static void drawSlotBox(GuiGraphics g, int x, int y) {
        g.fill(x, y, x + 18, y + 18, COL_SLOT_BG);
        g.fill(x, y, x + 18, y + 1, COL_SLOT_LO);
        g.fill(x, y, x + 1, y + 18, COL_SLOT_LO);
        g.fill(x, y + 17, x + 18, y + 18, COL_SLOT_HI);
        g.fill(x + 17, y, x + 18, y + 18, COL_SLOT_HI);
    }

    private static void drawBorder(GuiGraphics g, int x, int y, int w, int h, int color) {
        g.fill(x, y, x + w, y + 1, color);
        g.fill(x, y + h - 1, x + w, y + h, color);
        g.fill(x, y, x + 1, y + h, color);
        g.fill(x + w - 1, y, x + w, y + h, color);
    }

    private static void drawHighlightOutline(GuiGraphics g, int x, int y, int w, int h, int color) {
        g.fill(x - 1, y - 1, x + w + 1, y, color);
        g.fill(x - 1, y + h, x + w + 1, y + h + 1, color);
        g.fill(x - 1, y, x, y + h, color);
        g.fill(x + w, y, x + w + 1, y + h, color);
    }
}
