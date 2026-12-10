package dev.twilightwonderland.client.item;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.combat.revolver.FirearmItem;
import dev.twilightwonderland.combat.revolver.RevolverItem;
import dev.twilightwonderland.combat.revolver.RevolverTiming;
import dev.twilightwonderland.item.WonderlandItems;
import net.minecraft.client.AttackIndicatorStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import org.jetbrains.annotations.Nullable;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class RevolverHud {
    private static final int PANEL = 0xe61a2028;
    private static final int EDGE = 0xff4a5a68;
    private static final int RECESS = 0xff293642;
    private static final int STEEL = 0xff819bad;
    private static final int ACTIVE = 0xffb9cddb;
    private static final int COUNTER = 0xffe5edf3;
    private static final float EMPTY_FLASH_TICKS = 6.0F;
    private static final float RESERVE_SCALE = 0.75F;
    private static final int RESERVE_ICON_SPACE = 10;
    private static final ItemStack RESERVE_ICON = new ItemStack(Items.IRON_NUGGET);
    private static double worldFov = Double.NaN;

    @Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class Models {
        @SubscribeEvent
        public static void register(FMLClientSetupEvent event) {
            event.enqueueWork(() -> {
                var revolver = WonderlandItems.REVOLVER.get();
                ItemProperties.register(revolver, ResourceLocation.fromNamespaceAndPath(TwilightWonderland.MOD_ID, "tied_scalpel"),
                        (stack, level, entity, seed) -> RevolverItem.hasScalpel(stack) ? 1.0F : 0.0F);
                ItemProperties.register(revolver, ResourceLocation.fromNamespaceAndPath(TwilightWonderland.MOD_ID, "reloading"),
                        (stack, level, entity, seed) -> FirearmPose.cylinderOpen(stack, entity));
            });
        }
    }

    @SubscribeEvent
    public static void beginFrame(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.START) worldFov = Double.NaN;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void captureFov(ViewportEvent.ComputeFov event) {
        var renderer = Minecraft.getInstance().gameRenderer;
        // The hand projection uses a separate FOV and must not replace the world value.
        if (event.usedConfiguredFov() && event.getRenderer() == renderer && event.getCamera() == renderer.getMainCamera()) {
            worldFov = event.getFOV();
        }
    }

    @SubscribeEvent
    public static void renderReticle(RenderGuiOverlayEvent.Post event) {
        if (!event.getOverlay().id().equals(VanillaGuiOverlay.CROSSHAIR.id())) return;
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = visiblePlayer(minecraft);
        if (player == null) return;
        if (minecraft.options.renderDebug && !player.isReducedDebugInfo() && !minecraft.options.reducedDebugInfo().get()) return;
        ItemStack stack = selectedItem(player);
        if (!(stack.getItem() instanceof FirearmItem firearm)) return;

        GuiGraphics graphics = event.getGuiGraphics();
        int height = graphics.guiHeight();
        double pixels = RevolverHudLayout.spreadPixels(firearm.spreadDegrees(stack, player, event.getPartialTick()),
                worldFov, minecraft.options.fov().get(), height);
        var reticle = RevolverHudLayout.reticle(graphics.guiWidth(), height, pixels, attackIndicatorHeight(minecraft, player));
        if (reticle == null) return;
        int x = reticle.centerX(), y = reticle.centerY(), radius = reticle.radius();
        int length = RevolverHudLayout.STROKE_LENGTH;
        stroke(graphics, x - radius - length + 1, y, length, 1);
        stroke(graphics, x + radius, y, length, 1);
        stroke(graphics, x, y - radius - length + 1, 1, length);
        stroke(graphics, x, reticle.lowerY(), 1, length);
    }

    @SubscribeEvent
    public static void renderAmmo(RenderGuiEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = visiblePlayer(minecraft);
        if (player == null) return;
        ItemStack stack = selectedItem(player);
        if (!(stack.getItem() instanceof FirearmItem firearm)) return;

        GuiGraphics graphics = event.getGuiGraphics();
        Font font = minecraft.font;
        int capacity = firearm.profile().capacity();
        int loaded = firearm.loaded(stack);
        String rounds = loaded + "/" + capacity;
        String reserve = player.getAbilities().instabuild ? "∞" : Integer.toString(firearm.reserveAmmo(player));
        int reserveWidth = Mth.ceil(font.width(reserve) * RESERVE_SCALE);
        int contentWidth = Math.max(font.width(rounds) + RESERVE_ICON_SPACE + reserveWidth + 6, capacity * 6 - 2);
        int vitals = minecraft.gui instanceof ForgeGui gui ? Math.max(gui.leftHeight, gui.rightHeight) : 59;
        var panel = RevolverHudLayout.panel(graphics.guiWidth(), graphics.guiHeight(), contentWidth,
                hotbarRight(minecraft, player), vitals, minecraft.options.showSubtitles().get());
        if (panel == null) return;

        int left = panel.left(), top = panel.top(), right = left + panel.width(), padding = panel.padding();
        graphics.fill(left, top, right, top + RevolverHudLayout.PANEL_HEIGHT, PANEL);
        graphics.fill(left, top, right, top + 1, EDGE);
        boolean reloading = player.isUsingItem() && player.getUseItem() == stack;
        int roundsColor = COUNTER;
        if (loaded == 0 && !reloading) {
            float age = FirearmItem.shotAge(stack, player.level().getGameTime(), event.getPartialTick());
            if (age >= 0.0F && age < EMPTY_FLASH_TICKS) {
                roundsColor = FastColor.ARGB32.lerp(1.0F - age / EMPTY_FLASH_TICKS, COUNTER, 0xfff2ae89);
            }
        }
        graphics.drawString(font, rounds, left + padding, top + 3, roundsColor, false);
        renderReserve(graphics, font, reserve, right - padding - reserveWidth, top);

        int stripLeft = left + padding;
        int stripWidth = panel.width() - 2 * padding;
        renderChambers(graphics, stripLeft, top + 14, stripWidth, panel.compact() ? 1 : 2,
                capacity, loaded, firearm.cylinderIndex(stack));
        if (reloading) {
            float progress = RevolverTiming.reloadProgress(player.getTicksUsingItem() + event.getPartialTick(), stack.getUseDuration());
            graphics.fill(stripLeft, top + 20, stripLeft + stripWidth, top + 22, RECESS);
            int filled = Math.round(stripWidth * progress);
            if (filled > 0) graphics.fill(stripLeft, top + 20, stripLeft + filled, top + 22, ACTIVE);
        }
    }

    private static void renderReserve(GuiGraphics graphics, Font font, String reserve, int textLeft, int top) {
        var pose = graphics.pose();
        pose.pushPose();
        pose.translate(textLeft - RESERVE_ICON_SPACE, top + 3, 0);
        pose.scale(0.5F, 0.5F, 1.0F);
        graphics.renderItem(RESERVE_ICON, 0, 0);
        pose.popPose();
        pose.pushPose();
        pose.translate(textLeft, top + 4, 0);
        pose.scale(RESERVE_SCALE, RESERVE_SCALE, 1.0F);
        graphics.drawString(font, reserve, 0, 0, ACTIVE, false);
        pose.popPose();
    }

    private static void renderChambers(GuiGraphics graphics, int left, int top, int width, int gap,
                                       int capacity, int loaded, int active) {
        for (int i = 0; i < capacity; i++) {
            int start = left + i * (width + gap) / capacity;
            int end = left + (i + 1) * (width + gap) / capacity - gap;
            graphics.fill(start, top, end, top + 4, i == active ? ACTIVE : EDGE);
            boolean occupied = Math.floorMod(i - active, capacity) < loaded;
            graphics.fill(start + 1, top + 1, end - 1, top + 3, occupied ? STEEL : RECESS);
        }
    }

    private static void stroke(GuiGraphics graphics, int x, int y, int width, int height) {
        graphics.fill(x + 1, y + 1, x + width + 1, y + height + 1, 0x70101922);
        graphics.fill(x, y, x + width, y + height, 0xb5c5d3df);
    }

    private static int attackIndicatorHeight(Minecraft minecraft, LocalPlayer player) {
        if (minecraft.options.attackIndicator().get() != AttackIndicatorStatus.CROSSHAIR) return 0;
        if (player.getAttackStrengthScale(0.0F) < 1.0F) return 4;
        return minecraft.crosshairPickEntity instanceof LivingEntity target && target.isAlive()
                && player.getCurrentItemAttackStrengthDelay() > 5.0F ? 16 : 0;
    }

    private static int hotbarRight(Minecraft minecraft, LocalPlayer player) {
        if (player.getMainArm() == HumanoidArm.LEFT && !player.getOffhandItem().isEmpty()) return 120;
        if (player.getMainArm() == HumanoidArm.RIGHT && minecraft.options.attackIndicator().get() == AttackIndicatorStatus.HOTBAR) return 115;
        return 92;
    }

    @Nullable
    private static LocalPlayer visiblePlayer(Minecraft minecraft) {
        LocalPlayer player = minecraft.player;
        return player != null && minecraft.screen == null && player.isAlive() && !player.isSpectator() && !minecraft.options.hideGui
                && minecraft.options.getCameraType().isFirstPerson() && minecraft.getCameraEntity() == player ? player : null;
    }

    private static ItemStack selectedItem(LocalPlayer player) {
        if (player.isUsingItem() && player.getUseItem().getItem() instanceof FirearmItem) return player.getUseItem();
        ItemStack main = player.getMainHandItem();
        return main.getItem() instanceof FirearmItem ? main : player.getOffhandItem();
    }

    private RevolverHud() {}
}
