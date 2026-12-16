package dev.twilightwonderland.client.companion;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.client.companion.PocketWatchMotion.Phase;
import dev.twilightwonderland.client.guillotine.GuillotineCinematicClient;
import dev.twilightwonderland.client.lake.PastRabbitStrangleCinematicClient;
import dev.twilightwonderland.companion.CompanionNetwork;
import dev.twilightwonderland.companion.CompanionNetwork.FocusState;
import dev.twilightwonderland.companion.CompanionNetwork.WatchCommand;
import dev.twilightwonderland.companion.CompanionOrders;
import dev.twilightwonderland.companion.CompanionTasks;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.item.WonderlandItems;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import javax.annotation.Nullable;
import java.util.Arrays;
import java.util.UUID;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class PocketWatchCommandWheel {
    private static final String HUD = "hud.twilight_wonderland.pocket_watch.wheel.";
    private static final String ORDER = "message.twilight_wonderland.companion_order.";
    private static final Sector[] SECTORS = Sector.values();
    private static final double STEP = Math.PI * 2.0 / SECTORS.length;
    @Nullable private static WatchGesture gesture;
    @Nullable private static UUID previewedTarget;
    private static int previewedEntityId = -1;
    private static int selected = -1;
    private static boolean waitingForRelease;
    private static long scrollEventId;
    private static float wheelOpen;
    private static float prevWheelOpen;
    private static final float[] sectorHover = new float[SECTORS.length];
    private static final float[] prevSectorHover = new float[SECTORS.length];

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onInteraction(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft mc = Minecraft.getInstance();
        if (event.isAttack()) {
            if (isPreviewingDeploy(mc)) {
                PocketWatchPresentation.INSTANCE.finish(gesture, Sector.DEPLOY, Phase.CANCELLED);
                PocketWatchDragHandler.cancel(mc.player);
                close();
            }
            return;
        }
        if (!event.isUseItem() || !canInteract(mc)) return;
        boolean useHeld = mc.options.keyUse.isDown();
        if (waitingForRelease && useHeld) {
            // A held use can repeat after switching away from the watch. Do not start a new interaction.
            event.setCanceled(true);
            event.setSwingHand(false);
            return;
        }

        LocalPlayer player = mc.player;
        InteractionHand hand = event.getHand();
        ItemStack stack = player.getItemInHand(hand);
        if (!stack.is(WonderlandItems.RABBIT_POCKET_WATCH.get())) return;

        // Forge reaches the off hand only when the main hand has passed on the interaction.
        event.setCanceled(true);
        event.setSwingHand(false);
        if (!useHeld) return;
        waitingForRelease = true;
        if (!ClientCompanionState.isContractEquipped()) {
            PocketWatchPresentation.INSTANCE.rattleLocked(hand);
            feedback(player, Component.translatable("message.twilight_wonderland.pocket_watch_no_bond"));
            return;
        }

        // While inhabiting the White Rabbit's body, the pocket watch switches from companion commands to Spherical Time Stop!
        if (ClientCompanionState.isEmbodiedAsRabbit()) {
            close();
            PocketWatchPresentation presentation = PocketWatchPresentation.INSTANCE;
            WatchGesture instant = new WatchGesture(player, mc.level, hand, stack, player.getInventory().selected);
            CompanionNetwork.sendWatchCommand(WatchCommand.TIME_STOP, hand, presentation.submit(instant, Sector.TOGGLE));
            return;
        }

        PocketWatchPresentation presentation = PocketWatchPresentation.INSTANCE;
        if (gesture != null) {
            if (gesture.hand() == hand && isPreviewingDeploy(mc)) {
                Component reason = unavailable(Sector.DEPLOY, player);
                if (reason != null) {
                    feedback(player, reason);
                    presentation.finish(gesture, Sector.DEPLOY, Phase.REJECTED);
                } else {
                    Vec3 landing = PocketWatchDragHandler.confirmTarget(player);
                    if (landing != null) {
                        CompanionNetwork.sendTeleport(landing, presentation.submit(gesture, Sector.DEPLOY));
                    } else {
                        presentation.finish(gesture, Sector.DEPLOY, Phase.REJECTED);
                    }
                }
            }
            close();
            return;
        }
        presentation.clearFeedback();
        gesture = new WatchGesture(player, mc.level, hand, stack, player.getInventory().selected);
        selected = -1;
        clearPreviewTarget();
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        boolean useHeld = mc.options.keyUse.isDown();
        if (!useHeld) waitingForRelease = false;

        prevWheelOpen = wheelOpen;
        System.arraycopy(sectorHover, 0, prevSectorHover, 0, SECTORS.length);
        boolean showing = showsWheel(mc);
        wheelOpen = showing ? Mth.lerp(0.46F, wheelOpen, 1.0F) : Mth.lerp(0.55F, wheelOpen, 0.0F);
        if (wheelOpen < 0.01F && !showing) wheelOpen = 0.0F;
        for (int i = 0; i < SECTORS.length; i++) {
            float target = showing && i == selected ? 1.0F : 0.0F;
            sectorHover[i] = Mth.lerp(0.42F, sectorHover[i], target);
            if (Math.abs(sectorHover[i] - target) < 0.01F) sectorHover[i] = target;
        }

        if (gesture == null) return;
        if (!gesture.isValid(mc)) {
            close();
            return;
        }
        if (PocketWatchDragHandler.isDragging()) {
            if (unavailable(Sector.DEPLOY, mc.player) != null) close();
            return;
        }
        if (useHeld) {
            updateFocusPreview(mc);
            return;
        }
        if (selected < 0) {
            close();
            return;
        }

        Sector sector = SECTORS[selected];
        PocketWatchPresentation presentation = PocketWatchPresentation.INSTANCE;
        Component unavailable = unavailable(sector, mc.player);
        if (unavailable != null) {
            feedback(mc.player, unavailable);
            presentation.finish(gesture, sector, Phase.REJECTED);
        } else if (sector == Sector.DEPLOY) {
            selected = -1;
            clearPreviewTarget();
            PocketWatchDragHandler.beginDrag(mc.player);
            return;
        } else if (sector == Sector.FOCUS) {
            // Never send a fresh pick the player did not see in the wheel.
            if (previewedTarget == null) {
                feedback(mc.player, Component.translatable(ORDER + "no_target"));
                presentation.finish(gesture, sector, Phase.REJECTED);
            } else {
                CompanionNetwork.sendFocusCommand(gesture.hand(), previewedTarget, presentation.submit(gesture, sector));
            }
        } else {
            CompanionNetwork.sendWatchCommand(sector.command, gesture.hand(), presentation.submit(gesture, sector));
        }
        close();
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onScroll(InputEvent.MouseScrollingEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (gesture == null || !gesture.isValid(mc) || Math.abs(event.getScrollDelta()) <= 0.01) return;
        if (PocketWatchDragHandler.isDragging()) {
            PocketWatchDragHandler.changeRange(event.getScrollDelta());
        } else {
            if (!mc.options.keyUse.isDown()) return;
            boolean forward = event.getScrollDelta() > 0;
            selected = selected < 0 ? (forward ? 0 : SECTORS.length - 1)
                    : Math.floorMod(selected + (forward ? 1 : -1), SECTORS.length);
            scrollEventId++;
            updateFocusPreview(mc);
        }
        event.setCanceled(true);
    }

    private static void updateFocusPreview(Minecraft mc) {
        if (selected >= 0 && SECTORS[selected] == Sector.FOCUS && mc.player != null
                && unavailable(Sector.FOCUS, mc.player) == null) {
            LivingEntity aimed = CompanionOrders.aimedTarget(mc.player);
            if (aimed != null && aimed.isAlive()) {
                previewedTarget = aimed.getUUID();
                previewedEntityId = aimed.getId();
                return;
            }
        }
        clearPreviewTarget();
    }

    private static void clearPreviewTarget() {
        previewedTarget = null;
        previewedEntityId = -1;
    }

    @Nullable
    private static LivingEntity resolvePreviewEntity(Minecraft mc) {
        if (previewedTarget == null || previewedEntityId < 0 || mc.level == null) return null;
        if (mc.level.getEntity(previewedEntityId) instanceof LivingEntity living
                && living.isAlive() && previewedTarget.equals(living.getUUID())) {
            return living;
        }
        return null;
    }

    public static boolean showsWheel(Minecraft mc) {
        return gesture != null && gesture.isValid(mc) && mc.options.keyUse.isDown() && !PocketWatchDragHandler.isDragging();
    }

    static boolean isPreviewingDeploy(Minecraft mc) {
        return PocketWatchDragHandler.isDragging() && gesture != null && gesture.isValid(mc);
    }

    @Nullable
    static Preview preview(Minecraft mc) {
        if (isPreviewingDeploy(mc)) {
            boolean ready = unavailable(Sector.DEPLOY, mc.player) == null && PocketWatchDragHandler.hasValidTarget();
            return new Preview(gesture.hand(), Sector.DEPLOY, ready ? Phase.READY : Phase.BLOCKED, true, scrollEventId);
        }
        if (!showsWheel(mc)) return null;
        if (selected < 0) return new Preview(gesture.hand(), null, Phase.SELECTING, false, scrollEventId);
        Sector sector = SECTORS[selected];
        Phase phase;
        if (unavailable(sector, mc.player) != null) phase = Phase.BLOCKED;
        else if (sector == Sector.FOCUS) phase = previewedTarget == null ? Phase.AIMING : Phase.READY;
        else phase = Phase.SELECTING;
        return new Preview(gesture.hand(), sector, phase, false, scrollEventId);
    }

    record Preview(InteractionHand hand, @Nullable Sector sector, Phase phase, boolean deploying, long eventId) {}

    static boolean isPreviewingFocus(Minecraft mc) {
        return showsWheel(mc) && selected >= 0 && SECTORS[selected] == Sector.FOCUS && ClientCompanionState.isManifested();
    }

    @SubscribeEvent
    public static void onHud(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        GuiGraphics graphics = event.getGuiGraphics();
        FocusState focus = ClientCompanionState.activeFocus();
        if (!showsWheel(mc)) {
            FocusTargetOverlay.render(graphics, mc, null, focus);
            return;
        }

        float partialTick = event.getPartialTick();
        PocketWatchMotion.Pose watchPose = PocketWatchPresentation.INSTANCE.samplePose(gesture.hand(), partialTick);
        float open = Mth.clamp(Mth.lerp(partialTick, prevWheelOpen, wheelOpen), 0.0F, 1.0F);
        if (watchPose != null) {
            // Unify HUD wheel expansion with the 3D watch lift so both open as one gesture.
            open = Mth.clamp(Math.max(open, watchPose.lift()), 0.0F, 1.0F);
        }
        float ease = 1.0F - (1.0F - open) * (1.0F - open) * (1.0F - open);
        float alpha = Mth.clamp(ease * 1.15F, 0.05F, 1.0F);
        float wheelScale = Mth.lerp(ease, 0.84F, 1.0F);

        Sector sector = selected < 0 ? null : SECTORS[selected];
        Component detail = sector == null ? null : unavailable(sector, mc.player);
        LivingEntity preview = sector == Sector.FOCUS && detail == null ? resolvePreviewEntity(mc) : null;

        graphics.pose().pushPose();
        graphics.pose().translate(0.0, 0.0, 500.0); // Keep the dial and labels above fading chat.
        int x = graphics.guiWidth() / 2;
        int y = graphics.guiHeight() / 2;
        float outer = Mth.clamp(Math.min(graphics.guiWidth(), graphics.guiHeight()) * 0.245F, 32F, 70F) * wheelScale;
        float inner = outer * 0.36F;
        Matrix4f pose = graphics.pose().last().pose();
        VertexConsumer dial = graphics.bufferSource().getBuffer(RenderType.gui());
        for (int i = 0; i < SECTORS.length; i++) {
            Sector entry = SECTORS[i];
            boolean enabled = unavailable(entry, mc.player) == null;
            boolean current = entry.task != null && entry.task.equals(ClientCompanionState.currentTask());
            float hover = Mth.lerp(partialTick, prevSectorHover[i], sectorHover[i]);
            float pop = hover * 3.0F * wheelScale;
            double center = STEP * i - Math.PI / 2.0;
            double start = center - STEP / 2.0 + 0.035;
            double end = center + STEP / 2.0 - 0.035;
            int base = scaleAlpha(i == selected && enabled ? 0xF1E4BE7C : enabled ? 0xE0252026 : 0xC31C1920, alpha);
            int rim = scaleAlpha(current ? 0xFFFFD088 : i == selected ? 0xFFEAC284 : 0xD4775C51, alpha);
            arc(dial, pose, x, y, inner, outer + pop, start, end, base);
            arc(dial, pose, x, y, outer + pop - (current ? 3F : i == selected ? 2F : 1F), outer + pop, start, end, rim);
        }

        // Mirror the 3D watch needle inside the wheel hub so the 2D HUD and 3D watch stay visually linked.
        float dialAngleDeg = watchPose != null ? watchPose.needle()
                : (sector != null ? sector.dialAngle() : 0.0F);
        drawHubPointer(dial, pose, x, y, inner * 0.86F, Math.toRadians(dialAngleDeg) - Math.PI / 2.0,
                scaleAlpha(selected >= 0 ? 0xFFF3D598 : 0xBBA68F72, alpha));

        graphics.flush();
        FocusTargetOverlay.render(graphics, mc, preview, focus);
        float labelRadius = (inner + outer) / 2F;
        float labelWidth = 2.0F * labelRadius * (float) Math.sin(STEP / 2.0);
        int textAlpha = Math.max(8, Math.round(alpha * 255.0F)) << 24;
        for (int i = 0; i < SECTORS.length; i++) {
            Sector entry = SECTORS[i];
            float hover = Mth.lerp(partialTick, prevSectorHover[i], sectorHover[i]);
            double angle = STEP * i - Math.PI / 2.0;
            float r = labelRadius + hover * 1.6F * wheelScale;
            int labelX = x + (int) Math.round(Math.cos(angle) * r);
            int labelY = y + (int) Math.round(Math.sin(angle) * r);
            boolean enabled = unavailable(entry, mc.player) == null;
            int rgb = !enabled ? 0xA99BA6 : i == selected ? 0x251915 : 0xFFF1D3;
            Component label = entry.label();
            int width = mc.font.width(label);
            float scale = Math.min(1.0F, labelWidth / Math.max(1, width)) * (1.0F + hover * 0.05F);
            graphics.pose().pushPose();
            graphics.pose().translate(labelX, labelY, 0);
            graphics.pose().scale(scale, scale, 1F);
            graphics.drawString(mc.font, label, -width / 2, -mc.font.lineHeight / 2, textAlpha | rgb, i != selected);
            graphics.pose().popPose();
        }
        int detailColor = 0xF6B291;
        if (sector == Sector.FOCUS) {
            if (preview != null) {
                detail = Component.translatable(HUD + "focus_preview", preview.getDisplayName());
                detailColor = 0xFFF1D3;
            } else if (detail == null) {
                detail = Component.translatable(HUD + "focus_aim");
            }
        } else if (sector == Sector.CLEAR_FOCUS && detail == null) {
            detail = Component.translatable(HUD + "clear_focus_hint");
            detailColor = 0xFFF1D3;
        }
        int detailY = y + Mth.ceil(outer) + 8;
        if (detail != null) {
            drawDetail(graphics, mc, detail, x, detailY, textAlpha | detailColor);
            detailY += mc.font.lineHeight + 2;
        }
        if (focus != null) {
            drawDetail(graphics, mc, Component.translatable(HUD + "focus_active", focus.targetName()), x, detailY, textAlpha | 0xE7C1FF);
        }
        graphics.pose().popPose();
    }

    private static void drawHubPointer(VertexConsumer vertices, Matrix4f pose, int cx, int cy,
                                       float length, double angle, int color) {
        float cos = (float) Math.cos(angle);
        float sin = (float) Math.sin(angle);
        float px = -sin;
        float py = cos;
        float baseW = Math.max(1.2F, length * 0.14F);
        float tail = length * 0.22F;
        // Tapered diamond pointer from hub tail to tip
        quad(vertices, pose,
                cx - cos * tail, cy - sin * tail,
                cx + px * baseW, cy + py * baseW,
                cx + cos * length, cy + sin * length,
                cx - px * baseW, cy - py * baseW,
                color);
    }

    private static void quad(VertexConsumer vertices, Matrix4f pose,
                             float x0, float y0, float x1, float y1, float x2, float y2, float x3, float y3, int color) {
        int r = (color >> 16) & 255;
        int g = (color >> 8) & 255;
        int b = color & 255;
        int a = color >>> 24;
        vertices.vertex(pose, x0, y0, 0).color(r, g, b, a).endVertex();
        vertices.vertex(pose, x1, y1, 0).color(r, g, b, a).endVertex();
        vertices.vertex(pose, x2, y2, 0).color(r, g, b, a).endVertex();
        vertices.vertex(pose, x3, y3, 0).color(r, g, b, a).endVertex();
    }

    private static int scaleAlpha(int argb, float factor) {
        int a = Mth.clamp(Math.round(((argb >>> 24) & 255) * factor), 0, 255);
        return (a << 24) | (argb & 0x00FFFFFF);
    }

    private static void drawDetail(GuiGraphics graphics, Minecraft mc, Component detail, int x, int y, int color) {
        int maxWidth = Math.max(1, graphics.guiWidth() - 12);
        if (mc.font.width(detail) > maxWidth) {
            String clipped = mc.font.plainSubstrByWidth(detail.getString(), Math.max(1, maxWidth - mc.font.width("…")));
            graphics.drawCenteredString(mc.font, clipped + "…", x, y, color);
        } else {
            graphics.drawCenteredString(mc.font, detail, x, y, color);
        }
    }

    private static void arc(VertexConsumer vertices, Matrix4f pose, int x, int y, float inner, float outer,
                            double start, double end, int color) {
        int steps = 12;
        for (int i = 0; i < steps; i++) {
            double a = Mth.lerp(i / (double) steps, start, end);
            double b = Mth.lerp((i + 1) / (double) steps, start, end);
            point(vertices, pose, x, y, inner, a, color);
            point(vertices, pose, x, y, inner, b, color);
            point(vertices, pose, x, y, outer, b, color);
            point(vertices, pose, x, y, outer, a, color);
        }
    }

    private static void point(VertexConsumer vertices, Matrix4f pose, int x, int y, float radius, double angle, int color) {
        vertices.vertex(pose, x + (float) Math.cos(angle) * radius, y + (float) Math.sin(angle) * radius, 0)
                .color((color >> 16) & 255, (color >> 8) & 255, color & 255, color >>> 24).endVertex();
    }

    @Nullable
    private static Component unavailable(Sector sector, LocalPlayer player) {
        if (sector == Sector.DEPLOY && !ClientCompanionState.isPocketWatchUnlocked()) {
            return Component.translatable(HUD + "locked", WonderlandConfig.COMPANION_TELEPORT_WATCH_BOND.get());
        }
        if ((sector == Sector.TOGGLE || sector == Sector.DEPLOY) && ClientCompanionState.isRewinding()) {
            return Component.translatable(HUD + "rewinding");
        }
        if (sector == Sector.DEPLOY && player.getCooldowns().isOnCooldown(WonderlandItems.RABBIT_POCKET_WATCH.get())) {
            return Component.translatable(HUD + "cooldown");
        }
        if ((sector == Sector.FOCUS || sector == Sector.CLEAR_FOCUS || sector == Sector.REGROUP)
                && !ClientCompanionState.isManifested()) {
            return Component.translatable(HUD + "absent");
        }
        if (sector == Sector.CLEAR_FOCUS && ClientCompanionState.activeFocus() == null) {
            return Component.translatable(HUD + "focus_none");
        }
        return null;
    }

    private static void feedback(LocalPlayer player, Component text) {
        player.displayClientMessage(text.copy().withStyle(ChatFormatting.GRAY), true);
    }

    private static boolean canInteract(Minecraft mc) {
        return mc.player != null && mc.player.isAlive() && !mc.player.isSpectator() && !mc.player.isUsingItem()
                && mc.level != null && mc.screen == null && mc.getOverlay() == null && !mc.options.hideGui
                && mc.isWindowActive() && mc.mouseHandler.isMouseGrabbed()
                && !GuillotineCinematicClient.isLockingInput() && !RabbitHugCinematicClient.isLockingInput()
                && !PastRabbitStrangleCinematicClient.isLockingInput();
    }

    private static void close() {
        gesture = null;
        clearPreviewTarget();
        selected = -1;
        PocketWatchDragHandler.reset();
    }

    static void reset() {
        close();
        waitingForRelease = false;
        wheelOpen = prevWheelOpen = 0.0F;
        Arrays.fill(sectorHover, 0.0F);
        Arrays.fill(prevSectorHover, 0.0F);
    }

    record WatchGesture(LocalPlayer player, ClientLevel level, InteractionHand hand, ItemStack stack, int slot) {
        boolean isValid(Minecraft mc) {
            return canInteract(mc) && ClientCompanionState.isContractEquipped()
                    && mc.player == player && mc.level == level && player.getItemInHand(hand) == stack
                    && stack.is(WonderlandItems.RABBIT_POCKET_WATCH.get())
                    && (hand != InteractionHand.MAIN_HAND || slot == player.getInventory().selected);
        }
    }

    enum Sector {
        TOGGLE(WatchCommand.TOGGLE_MANIFEST, null),
        FOCUS(WatchCommand.FOCUS, null),
        CLEAR_FOCUS(WatchCommand.CLEAR_FOCUS, null),
        FOLLOW(WatchCommand.FOLLOW, CompanionTasks.IDLE_ID),
        GUARD(WatchCommand.GUARD, CompanionTasks.GUARD_ID),
        GUIDE(WatchCommand.GUIDE, CompanionTasks.GUIDE_ID),
        STAY(WatchCommand.STAY, CompanionTasks.STAY_ID),
        DEPLOY(null, null),
        REGROUP(WatchCommand.REGROUP, null);

        @Nullable private final WatchCommand command;
        @Nullable private final ResourceLocation task;

        Sector(@Nullable WatchCommand command, @Nullable ResourceLocation task) {
            this.command = command;
            this.task = task;
        }

        float dialAngle() {
            return (float) Math.toDegrees(STEP * ordinal());
        }

        static Sector forTask(ResourceLocation task) {
            for (Sector sector : SECTORS) {
                if (task.equals(sector.task)) return sector;
            }
            return FOLLOW;
        }

        Component label() {
            String name = this == TOGGLE ? (ClientCompanionState.isManifested() ? "recall" : "summon")
                    : name().toLowerCase(java.util.Locale.ROOT);
            return Component.translatable(HUD + name);
        }
    }

    private PocketWatchCommandWheel() {}
}
