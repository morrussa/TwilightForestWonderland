package dev.twilightwonderland.client.companion;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.companion.WonderlandCompanion;
import dev.twilightwonderland.messenger.RabbitMessenger;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class RabbitSpeechBubbles {
    private static final int WRAP_WIDTH = 148;
    private static final int QUEUE_SIZE = 4;
    private static final double RANGE_SQR = 20 * 20;
    private static final MultiBufferSource.BufferSource BUFFERS = MultiBufferSource.immediate(new BufferBuilder(512));
    private static final Map<UUID, Speech> SPEECH = new HashMap<>();
    private static final Deque<Receipt> PENDING_RECEIPTS = new ArrayDeque<>();
    @Nullable private static ClientLevel world;

    public static void add(int entityId, UUID entityUuid, Component text, int durationTicks) {
        add(entityId, entityUuid, text, durationTicks, false);
    }

    public static void add(int entityId, UUID entityUuid, Component text, int durationTicks, boolean actionBarFallback) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        useWorld(level);
        if (level == null || mc.player == null) return;
        if (!actionBarFallback && !validSpeaker(level.getEntity(entityId), entityUuid, mc.player)) return;
        String plainText = text.getString();
        if (plainText.isBlank()) return;
        int duration = Mth.clamp(durationTicks, 20, 200);
        if (actionBarFallback) {
            // Wait for this frame's camera and frustum, which are not up to date in the packet handler.
            if (mc.noRender) mc.player.displayClientMessage(text, true);
            else PENDING_RECEIPTS.addLast(new Receipt(entityId, entityUuid, text, duration));
            return;
        }

        Speech speech = SPEECH.computeIfAbsent(entityUuid, unused -> new Speech(entityId));
        long now = level.getGameTime();
        Deque<Bubble> queue = speech.queue;
        discardExpired(queue, now);
        if (queue.size() >= QUEUE_SIZE) queue.removeLast();
        long start = queue.isEmpty() ? speech.resumeAt(now) : queue.getLast().expiresAt();
        queue.addLast(makeBubble(mc.font, text, start, start + duration));
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        useWorld(level);
        if (level == null || mc.player == null) return;
        if (mc.noRender) fallbackPending(mc.player);
        long now = level.getGameTime();
        SPEECH.entrySet().removeIf(entry -> {
            Speech speech = entry.getValue();
            discardExpired(speech.queue, now);
            if (speech.receipt != null && speech.receipt.expiresAt() <= now) speech.receipt = null;
            return (speech.queue.isEmpty() && speech.receipt == null)
                    || !validSpeaker(level.getEntity(speech.entityId), entry.getKey(), mc.player);
        });
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ClientLevel level && world == level) useWorld(null);
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        useWorld(null);
    }

    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.END || PENDING_RECEIPTS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        useWorld(mc.level);
        // A frame without a world render cannot present a bubble.
        if (mc.player != null) fallbackPending(mc.player);
    }

    @SubscribeEvent
    public static void onRenderWorld(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        LocalPlayer player = mc.player;
        useWorld(level);
        if (level == null || player == null || (SPEECH.isEmpty() && PENDING_RECEIPTS.isEmpty())) return;

        long now = level.getGameTime();
        Vec3 camera = event.getCamera().getPosition();
        boolean canShowReceipt = !mc.options.hideGui && mc.screen == null && mc.getOverlay() == null;
        if (canShowReceipt) {
            while (!PENDING_RECEIPTS.isEmpty()) {
                Receipt receipt = PENDING_RECEIPTS.removeFirst();
                Entity speaker = level.getEntity(receipt.entityId());
                if (validSpeaker(speaker, receipt.entityUuid(), player)
                        && visibleForReceipt(event, level, player, speaker, speaker.getPosition(event.getPartialTick()), camera)) {
                    Speech speech = SPEECH.computeIfAbsent(receipt.entityUuid(), unused -> new Speech(receipt.entityId()));
                    speech.entityId = receipt.entityId();
                    speech.showReceipt(makeBubble(mc.font, receipt.text(), now, now + receipt.duration()), now);
                } else {
                    player.displayClientMessage(receipt.text(), true);
                }
            }
        } else {
            fallbackPending(player);
        }
        if (mc.options.hideGui || mc.screen instanceof RabbitDialogueScreen
                || dev.twilightwonderland.client.item.DealerScreen.isTableOpen()) return;

        float partialTick = event.getPartialTick();
        for (var entry : SPEECH.entrySet()) {
            Speech speech = entry.getValue();
            Entity speaker = level.getEntity(speech.entityId);
            Bubble receipt = speech.receipt;
            Bubble bubble = receipt != null && receipt.expiresAt() > now ? receipt : speech.queue.peekFirst();
            if (bubble == null || bubble.expiresAt() <= now || !validSpeaker(speaker, entry.getKey(), player)) continue;
            Vec3 position = speaker.getPosition(partialTick);
            double distance = camera.distanceToSqr(position);
            if (distance > RANGE_SQR || (bubble == receipt
                    && (!canShowReceipt || !visibleForReceipt(event, level, player, speaker, position, camera)))) continue;

            float age = Math.max(0.0F, (now - bubble.startsAt()) + partialTick);
            float remaining = Math.max(0.0F, (bubble.expiresAt() - now) - partialTick);
            float pop = age < 5.0F ? Mth.lerp(easeOutBack(age / 5.0F), 0.72F, 1.0F) : 1.0F;
            float fade = remaining < 10.0F ? Mth.clamp(remaining / 10.0F, 0.05F, 1.0F) : 1.0F;
            float floatRise = remaining < 10.0F ? (1.0F - fade) * 0.08F : 0.0F;

            PoseStack pose = event.getPoseStack();
            pose.pushPose();
            pose.translate(position.x - camera.x,
                    position.y - camera.y + speaker.getNameTagOffsetY() + 0.04 + floatRise,
                    position.z - camera.z);
            pose.mulPose(mc.getEntityRenderDispatcher().cameraOrientation());
            float scale = bubbleScale(distance) * pop;
            pose.scale(-scale, -scale, scale);
            drawBubble(mc.font, pose, bubble, fade);
            pose.popPose();
        }
        BUFFERS.endBatch();
    }

    private static boolean visibleForReceipt(RenderLevelStageEvent event, ClientLevel level, LocalPlayer player,
                                             Entity speaker, Vec3 position, Vec3 camera) {
        double distance = camera.distanceToSqr(position);
        if (distance > RANGE_SQR || speaker.isInvisible() || speaker.isInvisibleTo(player)) return false;
        Entity cameraEntity = event.getCamera().getEntity();
        if (cameraEntity == speaker && !event.getCamera().isDetached()) return false;
        if (!event.getFrustum().isVisible(speaker.getBoundingBox().move(position.subtract(speaker.position())))) return false;
        if (!level.isOutsideBuildHeight(speaker.blockPosition())
                && !event.getLevelRenderer().isChunkCompiled(speaker.blockPosition())) return false;

        Vec3 eyes = position.add(0.0, speaker.getEyeHeight(), 0.0);
        // Sample inside the panel (local y = -10), not at the anchor just below the tail.
        Vector3f offset = event.getCamera().rotation().transform(new Vector3f(0.0F, 10.0F * bubbleScale(distance), 0.0F));
        Vec3 panel = position.add(offset.x, speaker.getNameTagOffsetY() + offset.y, offset.z);
        // The terrain culling frustum can be wider than the actual viewport at a narrowed FOV.
        return onScreen(event, eyes.subtract(camera)) && onScreen(event, panel.subtract(camera))
                && unobstructed(level, camera, eyes, cameraEntity) && unobstructed(level, camera, panel, cameraEntity);
    }

    private static float bubbleScale(double distanceSqr) {
        return 0.021F * Mth.clamp((float) Math.sqrt(distanceSqr) / 4.0F, 0.4F, 1.0F);
    }

    private static boolean onScreen(RenderLevelStageEvent event, Vec3 relative) {
        Vector4f clip = new Vector4f((float) relative.x, (float) relative.y, (float) relative.z, 1.0F);
        event.getPoseStack().last().pose().transform(clip);
        event.getProjectionMatrix().transform(clip);
        return clip.w > 0.0F && Math.abs(clip.x) <= clip.w && Math.abs(clip.y) <= clip.w && Math.abs(clip.z) <= clip.w;
    }

    private static boolean unobstructed(ClientLevel level, Vec3 from, Vec3 to, Entity cameraEntity) {
        return level.clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, cameraEntity))
                .getType() == HitResult.Type.MISS;
    }

    private static void fallbackPending(LocalPlayer player) {
        while (!PENDING_RECEIPTS.isEmpty()) player.displayClientMessage(PENDING_RECEIPTS.removeFirst().text(), true);
    }

    private static Bubble makeBubble(Font font, Component text, long startsAt, long expiresAt) {
        String plainText = text.getString();
        Tone tone = toneFor(text);
        List<FormattedCharSequence> lines = font.split(Component.literal(plainText), WRAP_WIDTH);
        int width = lines.stream().mapToInt(font::width).max().orElse(0);
        return new Bubble(lines, width, startsAt, expiresAt, tone);
    }

    private static Tone toneFor(Component text) {
        TextColor color = text.getStyle().getColor();
        if (color != null) {
            int rgb = color.getValue();
            if (rgb == ChatFormatting.DARK_PURPLE.getColor() || rgb == ChatFormatting.DARK_RED.getColor()) {
                return Tone.UNCANNY;
            }
            if (rgb == ChatFormatting.LIGHT_PURPLE.getColor()) {
                return Tone.AFFECTION;
            }
            if (rgb == ChatFormatting.AQUA.getColor() || rgb == ChatFormatting.GOLD.getColor()) {
                return Tone.CLOCKWORK;
            }
        }
        return Tone.PARCHMENT;
    }

    private static float easeOutBack(float t) {
        float c1 = 1.70158F;
        float c3 = c1 + 1.0F;
        float x = Mth.clamp(t, 0.0F, 1.0F) - 1.0F;
        return 1.0F + c3 * x * x * x + c1 * x * x;
    }

    private static int applyAlpha(int argb, float fade) {
        int a = Mth.clamp(Math.round(((argb >>> 24) & 255) * fade), 10, 255);
        return (a << 24) | (argb & 0x00FFFFFF);
    }

    private static void drawBubble(Font font, PoseStack pose, Bubble bubble, float fade) {
        Tone tone = bubble.tone();
        int border = applyAlpha(tone.border, fade);
        int fill = applyAlpha(tone.fill, fade);
        int textColor = applyAlpha(tone.text, fade);

        int half = (bubble.width() + 14) / 2;
        int bottom = -5;
        int top = bottom - bubble.lines().size() * font.lineHeight - 8;
        VertexConsumer panel = BUFFERS.getBuffer(RenderType.textBackground());
        Matrix4f matrix = pose.last().pose();
        roundedPanel(panel, matrix, -half, top, half, bottom, 0.0F, border);
        roundedPanel(panel, matrix, -half + 1, top + 1, half - 1, bottom - 1, -0.2F, fill);
        rectangle(panel, matrix, -3, bottom - 1, 3, bottom + 1, -0.05F, border);
        rectangle(panel, matrix, -2, bottom + 1, 2, bottom + 3, -0.05F, border);
        rectangle(panel, matrix, -1, bottom + 3, 1, bottom + 4, -0.05F, border);
        rectangle(panel, matrix, -2, bottom - 2, 2, bottom + 1, -0.2F, fill);
        rectangle(panel, matrix, -1, bottom + 1, 1, bottom + 2, -0.2F, fill);
        BUFFERS.endBatch(RenderType.textBackground());

        pose.translate(0.0F, 0.0F, -0.4F);
        int y = top + 4;
        for (FormattedCharSequence line : bubble.lines()) {
            font.drawInBatch(line, -half + 7, y, textColor, tone.dropShadow, pose.last().pose(), BUFFERS,
                    Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
            y += font.lineHeight;
        }
    }

    private static void roundedPanel(VertexConsumer panel, Matrix4f matrix, int left, int top, int right, int bottom, float z, int color) {
        rectangle(panel, matrix, left + 2, top, right - 2, bottom, z, color);
        rectangle(panel, matrix, left, top + 2, left + 2, bottom - 2, z, color);
        rectangle(panel, matrix, right - 2, top + 2, right, bottom - 2, z, color);
    }

    private static void rectangle(VertexConsumer panel, Matrix4f matrix, int left, int top, int right, int bottom, float z, int color) {
        vertex(panel, matrix, left, bottom, z, color);
        vertex(panel, matrix, right, bottom, z, color);
        vertex(panel, matrix, right, top, z, color);
        vertex(panel, matrix, left, top, z, color);
    }

    private static void vertex(VertexConsumer panel, Matrix4f matrix, int x, int y, float z, int color) {
        panel.vertex(matrix, x, y, z).color(color).uv2(LightTexture.FULL_BRIGHT).endVertex();
    }

    private static boolean validSpeaker(@Nullable Entity entity, UUID uuid, LocalPlayer player) {
        if (entity == null || !entity.isAlive() || !uuid.equals(entity.getUUID())) return false;
        return entity instanceof WonderlandCompanion companion && companion.belongsTo(player)
                || entity instanceof RabbitMessenger messenger && messenger.belongsTo(player) && !messenger.leaving();
    }

    private static void discardExpired(Deque<Bubble> queue, long now) {
        while (!queue.isEmpty() && queue.getFirst().expiresAt() <= now) queue.removeFirst();
    }

    private static void useWorld(@Nullable ClientLevel level) {
        if (world == level) return;
        world = level;
        SPEECH.clear();
        PENDING_RECEIPTS.clear();
    }

    private static final class Speech {
        private int entityId;
        private final Deque<Bubble> queue = new ArrayDeque<>();
        @Nullable private Bubble receipt;

        private Speech(int entityId) {
            this.entityId = entityId;
        }

        private long resumeAt(long now) {
            return receipt == null ? now : Math.max(now, receipt.expiresAt());
        }

        private void showReceipt(Bubble bubble, long now) {
            discardExpired(queue, now);
            // Pause ordinary lines for the priority slot, including when a newer receipt replaces it.
            long delay = bubble.expiresAt() - resumeAt(now);
            for (int remaining = queue.size(); remaining > 0; --remaining) {
                Bubble line = queue.removeFirst();
                queue.addLast(new Bubble(line.lines(), line.width(), line.startsAt() + delay, line.expiresAt() + delay, line.tone()));
            }
            receipt = bubble;
        }
    }

    private enum Tone {
        PARCHMENT(0xFF7D6B5D, 0xF8FAF7ED, 0xFF221D22, false),
        AFFECTION(0xFFC98BA8, 0xF8FFF5F9, 0xFF2C1B27, false),
        UNCANNY(0xFF9C72D8, 0xEE1A1428, 0xFFF0E4FF, true),
        CLOCKWORK(0xFFE0BC74, 0xEE1F1A28, 0xFFFFF1D3, true);

        final int border;
        final int fill;
        final int text;
        final boolean dropShadow;

        Tone(int border, int fill, int text, boolean dropShadow) {
            this.border = border;
            this.fill = fill;
            this.text = text;
            this.dropShadow = dropShadow;
        }
    }

    private record Receipt(int entityId, UUID entityUuid, Component text, int duration) {}
    private record Bubble(List<FormattedCharSequence> lines, int width, long startsAt, long expiresAt, Tone tone) {}

    private RabbitSpeechBubbles() {}
}
