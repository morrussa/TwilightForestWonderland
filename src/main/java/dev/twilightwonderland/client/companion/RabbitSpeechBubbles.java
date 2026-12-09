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
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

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
    @Nullable private static ClientLevel world;

    public static void add(int entityId, UUID entityUuid, Component text, int durationTicks) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        useWorld(level);
        if (level == null || mc.player == null || !validSpeaker(level.getEntity(entityId), entityUuid, mc.player)) return;
        String plainText = text.getString();
        if (plainText.isBlank()) return;
        List<FormattedCharSequence> lines = mc.font.split(Component.literal(plainText), WRAP_WIDTH);
        int width = lines.stream().mapToInt(mc.font::width).max().orElse(0);
        Speech speech = SPEECH.computeIfAbsent(entityUuid, unused -> new Speech(entityId, new ArrayDeque<>()));
        long now = level.getGameTime();
        Deque<Bubble> queue = speech.queue();
        discardExpired(queue, now);
        if (queue.size() >= QUEUE_SIZE) queue.removeLast();
        long start = queue.isEmpty() ? now : queue.getLast().expiresAt();
        queue.addLast(new Bubble(lines, width, start + Mth.clamp(durationTicks, 20, 200)));
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        useWorld(level);
        if (level == null || mc.player == null) return;
        long now = level.getGameTime();
        SPEECH.entrySet().removeIf(entry -> {
            Speech speech = entry.getValue();
            discardExpired(speech.queue(), now);
            return speech.queue().isEmpty() || !validSpeaker(level.getEntity(speech.entityId()), entry.getKey(), mc.player);
        });
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        useWorld(null);
    }

    @SubscribeEvent
    public static void onRenderWorld(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || SPEECH.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (world == null || world != mc.level || mc.player == null || mc.options.hideGui) return;

        Vec3 camera = event.getCamera().getPosition();
        for (var entry : SPEECH.entrySet()) {
            Speech speech = entry.getValue();
            Entity speaker = world.getEntity(speech.entityId());
            Bubble bubble = speech.queue().peekFirst();
            if (bubble == null || bubble.expiresAt() <= world.getGameTime()
                    || !validSpeaker(speaker, entry.getKey(), mc.player)) continue;
            Vec3 position = speaker.getPosition(event.getPartialTick());
            double distance = camera.distanceToSqr(position);
            if (distance > RANGE_SQR) continue;

            PoseStack pose = event.getPoseStack();
            pose.pushPose();
            pose.translate(position.x - camera.x, position.y - camera.y + speaker.getNameTagOffsetY(), position.z - camera.z);
            pose.mulPose(mc.getEntityRenderDispatcher().cameraOrientation());
            float scale = 0.021F * Mth.clamp((float) Math.sqrt(distance) / 4.0F, 0.4F, 1.0F);
            pose.scale(-scale, -scale, scale);
            drawBubble(mc.font, pose, bubble);
            pose.popPose();
        }
        BUFFERS.endBatch();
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
    }

    private record Speech(int entityId, Deque<Bubble> queue) {}
    private record Bubble(List<FormattedCharSequence> lines, int width, long expiresAt) {}

    private RabbitSpeechBubbles() {}
}
