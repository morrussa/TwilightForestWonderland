package dev.twilightwonderland.client.companion;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.companion.WonderlandCompanion;
import dev.twilightwonderland.messenger.RabbitMessenger;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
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
    private static final int WRAP_WIDTH = 144;
    private static final int QUEUE_SIZE = 4;
    private static final double RANGE_SQR = 20 * 20;
    private static final int BORDER = 0xFF6E6367;
    private static final int PAPER = 0xFFFAF7ED;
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
        queue.addLast(makeBubble(mc.font, plainText, start + duration));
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
                    speech.showReceipt(makeBubble(mc.font, receipt.text().getString(), now + receipt.duration()), now);
                } else {
                    player.displayClientMessage(receipt.text(), true);
                }
            }
        } else {
            fallbackPending(player);
        }
        if (mc.options.hideGui) return;

        for (var entry : SPEECH.entrySet()) {
            Speech speech = entry.getValue();
            Entity speaker = level.getEntity(speech.entityId);
            Bubble receipt = speech.receipt;
            Bubble bubble = receipt != null && receipt.expiresAt() > now ? receipt : speech.queue.peekFirst();
            if (bubble == null || bubble.expiresAt() <= now || !validSpeaker(speaker, entry.getKey(), player)) continue;
            Vec3 position = speaker.getPosition(event.getPartialTick());
            double distance = camera.distanceToSqr(position);
            if (distance > RANGE_SQR || (bubble == receipt
                    && (!canShowReceipt || !visibleForReceipt(event, level, player, speaker, position, camera)))) continue;

            PoseStack pose = event.getPoseStack();
            pose.pushPose();
            pose.translate(position.x - camera.x, position.y - camera.y + speaker.getNameTagOffsetY(), position.z - camera.z);
            pose.mulPose(mc.getEntityRenderDispatcher().cameraOrientation());
            float scale = bubbleScale(distance);
            pose.scale(-scale, -scale, scale);
            drawBubble(mc.font, pose, bubble);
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

    private static Bubble makeBubble(Font font, String plainText, long expiresAt) {
        List<FormattedCharSequence> lines = font.split(Component.literal(plainText), WRAP_WIDTH);
        int width = lines.stream().mapToInt(font::width).max().orElse(0);
        return new Bubble(lines, width, expiresAt);
    }

    private static void drawBubble(Font font, PoseStack pose, Bubble bubble) {
        int half = (bubble.width() + 13) / 2;
        int bottom = -5;
        int top = bottom - bubble.lines().size() * font.lineHeight - 7;
        VertexConsumer panel = BUFFERS.getBuffer(RenderType.textBackground());
        Matrix4f matrix = pose.last().pose();
        roundedPanel(panel, matrix, -half, top, half, bottom, 0.0F, BORDER);
        roundedPanel(panel, matrix, -half + 1, top + 1, half - 1, bottom - 1, -0.2F, PAPER);
        rectangle(panel, matrix, -3, bottom - 1, 3, bottom + 1, -0.05F, BORDER);
        rectangle(panel, matrix, -2, bottom + 1, 2, bottom + 3, -0.05F, BORDER);
        rectangle(panel, matrix, -1, bottom + 3, 1, bottom + 4, -0.05F, BORDER);
        rectangle(panel, matrix, -2, bottom - 2, 2, bottom + 1, -0.2F, PAPER);
        rectangle(panel, matrix, -1, bottom + 1, 1, bottom + 2, -0.2F, PAPER);
        BUFFERS.endBatch(RenderType.textBackground());

        pose.translate(0.0F, 0.0F, -0.4F);
        int y = top + 4;
        for (FormattedCharSequence line : bubble.lines()) {
            font.drawInBatch(line, -half + 6, y, 0xFF211E21, false, pose.last().pose(), BUFFERS,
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
                queue.addLast(new Bubble(line.lines(), line.width(), line.expiresAt() + delay));
            }
            receipt = bubble;
        }
    }

    private record Receipt(int entityId, UUID entityUuid, Component text, int duration) {}
    private record Bubble(List<FormattedCharSequence> lines, int width, long expiresAt) {}

    private RabbitSpeechBubbles() {}
}
