package dev.twilightwonderland.client.item;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.client.companion.PocketWatchCommandWheel;
import dev.twilightwonderland.client.revolver.GunAttachmentClient;
import dev.twilightwonderland.combat.revolver.Cartridge;
import dev.twilightwonderland.combat.revolver.CylinderData;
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
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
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
    private static final int PANEL = 0xd9181d24;
    private static final int EDGE = 0xff586773;
    private static final int RECESS = 0xff2b353e;
    private static final int ACTIVE = 0xffcad8dd;
    private static final int COUNTER = 0xfff0f5f7;
    private static final int RESERVE = 0xff9faeb7;
    private static final int EMPTY = 0xffe8a978;
    private static final int EMPTY_EDGE = 0xffbe835b;
    private static final float EMPTY_FLASH_TICKS = 6.0F;
    private static final float COUNT_SCALE = 1.5F;
    private static final float RESERVE_SCALE = 0.75F;
    private static final float RESERVE_ICON_SCALE = 0.625F;
    private static final int RESERVE_ICON_SPACE = 11;
    private static final int HEADER_GAP = 5;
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
        HeldFirearm gun = selectedGun(player);
        if (gun == null || !RevolverHudLayout.showsSpread(gun.firearm().loaded(gun.stack()), gun.reloading(),
                PocketWatchCommandWheel.showsWheel(minecraft) || GunAttachmentClient.controlsOpen())) return;

        GuiGraphics graphics = event.getGuiGraphics();
        int height = graphics.guiHeight();
        float partialTick = event.getPartialTick();
        double pixels = RevolverHudLayout.spreadPixels(gun.firearm().spreadDegrees(gun.stack(), player, partialTick),
                worldFov, minecraft.options.fov().get(), height);
        float shotAge = FirearmItem.shotAge(gun.stack(), player.level().getGameTime(), partialTick);
        float shotBloom = shotAge >= 0.0F && shotAge < 10.0F
                ? Math.max(0.0F, RevolverRecoil.impulse(shotAge, 0.50F, 1.05F)) : 0.0F;
        float shotGlow = shotAge >= 0.0F && shotAge < 3.5F ? 1.0F - shotAge / 3.5F : 0.0F;
        var reticle = RevolverHudLayout.reticle(graphics.guiWidth(), height, pixels + shotBloom * 7.5D,
                attackIndicatorHeight(minecraft, player));
        if (reticle == null) return;
        int alpha = Math.min(255, Math.round((0xa6 + 0x45 * shotGlow) * reticle.opacity()));
        if (alpha == 0) return;
        int rgb = FastColor.ARGB32.lerp(shotGlow, 0xffd6e1e9, 0xffffefc2) & 0x00ffffff;
        int ink = (alpha << 24) | rgb;
        int shadow = (Math.round(0x64 * reticle.opacity()) << 24) | 0x101922;
        int x = reticle.centerX(), y = reticle.centerY(), radius = reticle.radius();
        int length = RevolverHudLayout.STROKE_LENGTH;
        stroke(graphics, x - radius - length + 1, y, length, 1, ink, shadow);
        stroke(graphics, x + radius, y, length, 1, ink, shadow);
        stroke(graphics, x, y - radius - length + 1, 1, length, ink, shadow);
        stroke(graphics, x, reticle.lowerY(), 1, length, ink, shadow);
    }

    @SubscribeEvent
    public static void renderAmmo(RenderGuiEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = visiblePlayer(minecraft);
        if (player == null) return;
        HeldFirearm gun = selectedGun(player);
        if (gun == null) return;
        FirearmItem firearm = gun.firearm();
        ItemStack stack = gun.stack();

        GuiGraphics graphics = event.getGuiGraphics();
        Font font = minecraft.font;
        int capacity = firearm.profile().capacity();
        var cylinder = firearm.cylinder(stack);
        int active = cylinder.index();
        Cartridge next = cylinder.chamber(active);
        Cartridge selected = FirearmItem.selectedCartridge(stack);
        int loaded = cylinder.loaded();
        String rounds = Integer.toString(loaded);
        String reserve = player.getAbilities().instabuild ? "∞" : Integer.toString(firearm.reserveAmmo(player, selected));
        int reserveWidth = Mth.ceil(font.width(reserve) * RESERVE_SCALE);
        int headerWidth = Mth.ceil(font.width(rounds) * COUNT_SCALE) + 2 * RESERVE_ICON_SPACE + HEADER_GAP + reserveWidth;
        int contentWidth = RevolverHudLayout.contentWidth(headerWidth, capacity);
        int vitals = minecraft.gui instanceof ForgeGui gui ? Math.max(gui.leftHeight, gui.rightHeight) : 59;
        var hotbar = RevolverHudLayout.hotbar(player.getMainArm() == HumanoidArm.RIGHT, !player.getOffhandItem().isEmpty(),
                minecraft.options.attackIndicator().get() == AttackIndicatorStatus.HOTBAR);
        boolean reloading = gun.reloading();
        var panel = RevolverHudLayout.panel(graphics.guiWidth(), graphics.guiHeight(), contentWidth, hotbar, vitals,
                minecraft.options.showSubtitles().get(), gun.arm() == HumanoidArm.RIGHT, reloading);
        if (panel == null) return;

        int left = panel.left(), top = panel.top(), right = left + panel.width(), padding = panel.padding();
        graphics.fill(left, top, right, top + panel.height(), PANEL);
        float shotAge = FirearmItem.shotAge(stack, player.level().getGameTime(), event.getPartialTick());
        int roundsColor = loaded == 0 ? EMPTY : COUNTER;
        if (loaded == 0 && !reloading) {
            if (shotAge >= 0.0F && shotAge < EMPTY_FLASH_TICKS) {
                roundsColor = FastColor.ARGB32.lerp(1.0F - shotAge / EMPTY_FLASH_TICKS, EMPTY, 0xffffd0a2);
            }
        }
        int stripLeft = left + padding;
        drawScaled(graphics, font, rounds, stripLeft, top + 2, COUNT_SCALE, roundsColor);
        if (next != null) drawIcon(graphics, next, stripLeft + Mth.ceil(font.width(rounds) * COUNT_SCALE) + 1, top + 3);
        int reserveLeft = right - padding - reserveWidth;
        drawIcon(graphics, selected, reserveLeft - RESERVE_ICON_SPACE, top + 3);
        drawScaled(graphics, font, reserve, reserveLeft, top + 5, RESERVE_SCALE, RESERVE);
        renderChambers(graphics, stripLeft, top + RevolverHudLayout.CHAMBER_TOP, contentWidth, cylinder, capacity, shotAge);
        if (reloading) {
            float progress = RevolverTiming.reloadProgress(player.getTicksUsingItem() + event.getPartialTick(), stack.getUseDuration());
            int barTop = top + RevolverHudLayout.RELOAD_BAR_TOP;
            int barBottom = barTop + RevolverHudLayout.RELOAD_BAR_HEIGHT;
            graphics.fill(stripLeft, barTop, stripLeft + contentWidth, barBottom, RECESS);
            int filled = Math.round(contentWidth * progress);
            if (filled > 0) graphics.fill(stripLeft, barTop, stripLeft + filled, barBottom, ACTIVE);
        }
    }

    private static void drawIcon(GuiGraphics graphics, Cartridge type, int left, int top) {
        var pose = graphics.pose();
        pose.pushPose();
        pose.translate(left, top, 0);
        pose.scale(RESERVE_ICON_SCALE, RESERVE_ICON_SCALE, 1.0F);
        graphics.renderItem(RevolverModels.icon(type), 0, 0);
        pose.popPose();
    }

    private static void drawScaled(GuiGraphics graphics, Font font, String text, int left, int top, float scale, int color) {
        var pose = graphics.pose();
        pose.pushPose();
        pose.translate(left, top, 0);
        pose.scale(scale, scale, 1.0F);
        graphics.drawString(font, text, 0, 0, color, false);
        pose.popPose();
    }

    private static void renderChambers(GuiGraphics graphics, int left, int top, int width,
                                       CylinderData cylinder, int capacity, float shotAge) {
        int active = cylinder.index();
        int spent = Math.floorMod(active - 1, capacity);
        float ember = shotAge >= 0.0F && shotAge < 7.0F ? 1.0F - shotAge / 7.0F : 0.0F;
        int gap = RevolverHudLayout.CHAMBER_GAP;
        int bottom = top + RevolverHudLayout.CHAMBER_HEIGHT;
        for (int i = 0; i < capacity; i++) {
            int start = left + i * (width + gap) / capacity;
            int end = left + (i + 1) * (width + gap) / capacity - gap;
            Cartridge type = cylinder.chamber(i);
            boolean hotSpent = ember > 0.01F && i == spent && type == null;
            int border = hotSpent ? FastColor.ARGB32.lerp(ember, EDGE, 0xffffc270)
                    : i == active ? (type != null ? ACTIVE : EMPTY_EDGE) : EDGE;
            int fill = hotSpent ? FastColor.ARGB32.lerp(ember * ember, RECESS, 0xffe88038)
                    : type != null ? type.color() : RECESS;
            graphics.fill(start, top, end, bottom, border);
            graphics.fill(start + 1, top + 1, end - 1, bottom - 1, fill);
            if (i == active) graphics.fill(start + 1, top - 2, end - 1, top - 1, border);
        }
    }

    private static void stroke(GuiGraphics graphics, int x, int y, int width, int height, int ink, int shadow) {
        graphics.fill(x + 1, y + 1, x + width + 1, y + height + 1, shadow);
        graphics.fill(x, y, x + width, y + height, ink);
    }

    private static int attackIndicatorHeight(Minecraft minecraft, LocalPlayer player) {
        if (minecraft.options.attackIndicator().get() != AttackIndicatorStatus.CROSSHAIR) return 0;
        if (player.getAttackStrengthScale(0.0F) < 1.0F) return 4;
        return minecraft.crosshairPickEntity instanceof LivingEntity target && target.isAlive()
                && player.getCurrentItemAttackStrengthDelay() > 5.0F ? 16 : 0;
    }

    @Nullable
    private static LocalPlayer visiblePlayer(Minecraft minecraft) {
        LocalPlayer player = minecraft.player;
        return player != null && minecraft.screen == null && player.isAlive() && !player.isSpectator() && !minecraft.options.hideGui
                && minecraft.options.getCameraType().isFirstPerson() && minecraft.getCameraEntity() == player ? player : null;
    }

    @Nullable
    private static HeldFirearm selectedGun(LocalPlayer player) {
        boolean reloading = player.isUsingItem() && player.getUseItem().getItem() instanceof FirearmItem;
        InteractionHand hand = reloading ? player.getUsedItemHand()
                : player.getMainHandItem().getItem() instanceof FirearmItem ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        ItemStack stack = reloading ? player.getUseItem() : player.getItemInHand(hand);
        if (!(stack.getItem() instanceof FirearmItem firearm)) return null;
        HumanoidArm arm = hand == InteractionHand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite();
        return new HeldFirearm(firearm, stack, arm, reloading);
    }

    private record HeldFirearm(FirearmItem firearm, ItemStack stack, HumanoidArm arm, boolean reloading) {}

    private RevolverHud() {}
}
