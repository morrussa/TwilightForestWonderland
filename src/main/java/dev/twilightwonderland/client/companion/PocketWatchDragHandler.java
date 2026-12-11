package dev.twilightwonderland.client.companion;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.companion.CompanionVessel;
import dev.twilightwonderland.companion.PocketWatchSounds;
import dev.twilightwonderland.companion.WonderlandCompanion;
import dev.twilightwonderland.config.WonderlandClientConfig;
import dev.twilightwonderland.item.RabbitPocketWatchItem;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import javax.annotation.Nullable;
import java.util.List;

/** Holds the tactical landing preview selected from the command wheel. */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class PocketWatchDragHandler {
    private static boolean dragging;
    private static double maxProjectionRange = 26.0;
    @Nullable private static Vec3 prevTargetPos;
    @Nullable private static Vec3 targetPos;
    private static boolean targetValid;
    private static float openBlend;
    private static float prevOpenBlend;
    private static float validBlend;
    private static float prevValidBlend;

    static void beginDrag(LocalPlayer player) {
        dragging = true;
        maxProjectionRange = 26.0;
        prevTargetPos = null;
        openBlend = prevOpenBlend = 0.0F;
        updateTarget(player);
        prevTargetPos = targetPos;
        validBlend = prevValidBlend = targetValid ? 1.0F : 0.0F;
    }

    @Nullable
    static Vec3 confirmTarget(LocalPlayer player) {
        if (!dragging) return null;
        updateTarget(player);
        if (targetValid) return targetPos;
        player.displayClientMessage(Component.translatable("message.twilight_wonderland.companion_no_space")
                .withStyle(ChatFormatting.RED), true);
        return null;
    }

    static boolean hasValidTarget() {
        return dragging && targetValid;
    }

    static void reset() {
        dragging = false;
        prevTargetPos = null;
        targetPos = null;
        targetValid = false;
        openBlend = prevOpenBlend = 0.0F;
        validBlend = prevValidBlend = 0.0F;
    }

    static boolean isDragging() {
        return dragging;
    }

    static void changeRange(double scroll) {
        maxProjectionRange = Mth.clamp(maxProjectionRange + Math.signum(scroll) * 2.5, 4.0, RabbitPocketWatchItem.MAX_RANGE);
    }

    static void cancel(LocalPlayer player) {
        reset();
        // When custom first-person animations are active, PocketWatchMotion plays the brass close snap.
        if (!WonderlandClientConfig.customFirstPersonAnimationsEnabled()) {
            var sound = PocketWatchSounds.CLOSE.isPresent() ? PocketWatchSounds.CLOSE.get() : SoundEvents.UI_BUTTON_CLICK.value();
            player.playSound(sound, 0.5F, 0.9F);
        }
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (event.phase != TickEvent.Phase.END || !PocketWatchCommandWheel.isPreviewingDeploy(mc)) return;
        prevOpenBlend = openBlend;
        prevValidBlend = validBlend;
        updateTarget(mc.player);
        openBlend = Mth.lerp(0.42F, openBlend, 1.0F);
        if (openBlend > 0.99F) openBlend = 1.0F;
        validBlend = Mth.lerp(0.35F, validBlend, targetValid ? 1.0F : 0.0F);
    }

    private static void updateTarget(LocalPlayer player) {
        prevTargetPos = targetPos;
        Level level = player.level();
        Vec3 eye = player.getEyePosition(1.0F);
        Vec3 look = player.getLookAngle();
        Vec3 end = eye.add(look.scale(maxProjectionRange));

        BlockHitResult hit = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        Vec3 raw = end;
        if (hit.getType() == HitResult.Type.BLOCK) {
            if (hit.getDirection() == Direction.UP) {
                raw = new Vec3(hit.getLocation().x, hit.getBlockPos().getY() + 1.0, hit.getLocation().z);
            } else {
                raw = hit.getLocation().add(
                        hit.getDirection().getStepX() * 0.45,
                        hit.getDirection().getStepY() * 0.15,
                        hit.getDirection().getStepZ() * 0.45);
            }
        }

        Vec3 landing = CompanionVessel.findSafeSpotNearTarget(level, raw)
                .filter(spot -> eye.distanceToSqr(spot) <= RabbitPocketWatchItem.MAX_RANGE * RabbitPocketWatchItem.MAX_RANGE)
                .orElse(null);
        targetValid = landing != null;
        targetPos = targetValid ? landing : raw;
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || targetPos == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (!PocketWatchCommandWheel.isPreviewingDeploy(mc)) return;
        LocalPlayer player = mc.player;
        float partialTick = event.getPartialTick();

        // Interpolate the 20Hz raycast position so high-FPS camera turns never stutter the ground dial.
        Vec3 renderPos = (prevTargetPos != null && prevTargetPos.distanceToSqr(targetPos) <= 64.0)
                ? prevTargetPos.lerp(targetPos, partialTick)
                : targetPos;
        float open = Mth.clamp(Mth.lerp(partialTick, prevOpenBlend, openBlend), 0.05F, 1.0F);
        float openScale = 1.0F - (1.0F - open) * (1.0F - open) * (1.0F - open);
        float valid = Mth.clamp(Mth.lerp(partialTick, prevValidBlend, validBlend), 0.0F, 1.0F);

        Camera camera = event.getCamera();
        Vec3 camPos = camera.getPosition();
        PoseStack poseStack = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());

        poseStack.pushPose();
        poseStack.translate(-camPos.x, -camPos.y, -camPos.z);
        Matrix4f mat = poseStack.last().pose();
        Matrix3f normal = poseStack.last().normal();

        float time = (player.tickCount + partialTick) * 0.08F;
        float r = Mth.lerp(valid, 0.94F, 0.56F);
        float g = Mth.lerp(valid, 0.28F, 0.90F);
        float b = Mth.lerp(valid, 0.36F, 1.00F);
        float goldR = Mth.lerp(valid, 0.85F, 0.96F);
        float goldG = Mth.lerp(valid, 0.24F, 0.82F);
        float goldB = Mth.lerp(valid, 0.30F, 0.48F);

        double tx = renderPos.x;
        double ty = renderPos.y + 0.05;
        double tz = renderPos.z;
        double ringScale = Mth.lerp(openScale, 0.25F, 1.0F);

        // Outer clock-dial ground ring
        drawCircle(lines, mat, normal, tx, ty, tz, 0.72 * ringScale, 28, r, g, b, 0.92F * openScale);
        // Inner rotating gear ring
        drawCircle(lines, mat, normal, tx, ty + 0.02, tz, 0.44 * ringScale, 20, goldR, goldG, goldB, 0.85F * openScale);

        // 12 clockwork radial ticks around the landing circle
        for (int i = 0; i < 12; i++) {
            double ang = (i / 12.0) * Mth.TWO_PI + time * 0.25;
            double inner = ((i % 3 == 0) ? 0.44 : 0.56) * ringScale;
            double outer = 0.72 * ringScale;
            addLine(lines, mat, normal,
                    tx + Math.cos(ang) * inner, ty + 0.02, tz + Math.sin(ang) * inner,
                    tx + Math.cos(ang) * outer, ty + 0.02, tz + Math.sin(ang) * outer,
                    goldR, goldG, goldB, 0.9F * openScale);
        }

        // Rotating clock hands & vertical positioning beacon
        double minAng = -time * 1.4;
        double hrAng = -time * 0.25;
        addLine(lines, mat, normal, tx, ty + 0.03, tz,
                tx + Math.cos(minAng) * 0.42 * ringScale, ty + 0.03, tz + Math.sin(minAng) * 0.42 * ringScale,
                1.0F, 0.36F, 0.46F, 0.95F * openScale);
        addLine(lines, mat, normal, tx, ty + 0.03, tz,
                tx + Math.cos(hrAng) * 0.26 * ringScale, ty + 0.03, tz + Math.sin(hrAng) * 0.26 * ringScale,
                goldR, goldG, goldB, 0.95F * openScale);

        // Soft vertical indicator pillar matching White Rabbit's silhouette height (1.78 blocks)
        double pillarH = 1.75 * openScale;
        addLine(lines, mat, normal, tx, ty, tz, tx, ty + pillarH, tz, r, g, b, 0.65F * openScale);
        drawCircle(lines, mat, normal, tx, ty + pillarH, tz, 0.24 * ringScale, 16, goldR, goldG, goldB, 0.65F * openScale);

        // Curved tether arc from the White Rabbit (or player if recalled) to renderPos
        Vec3 origin = findRabbitOrigin(player, partialTick);
        Vec3 destMid = new Vec3(tx, ty + 0.45, tz);
        double arcHeight = Mth.clamp(origin.distanceTo(destMid) * 0.22, 0.6, 3.8);
        int segments = 24;
        Vec3 prev = origin;
        for (int i = 1; i <= segments; i++) {
            double t = i / (double) segments;
            double lift = Math.sin(t * Math.PI) * arcHeight;
            Vec3 cur = new Vec3(
                    Mth.lerp(t, origin.x, destMid.x),
                    Mth.lerp(t, origin.y, destMid.y) + lift,
                    Mth.lerp(t, origin.z, destMid.z));
            float pulse = (float) (0.55 + 0.45 * Math.sin(t * 10.0 - time * 5.0));
            addLine(lines, mat, normal, prev.x, prev.y, prev.z, cur.x, cur.y, cur.z,
                    Mth.lerp(pulse, r, goldR), Mth.lerp(pulse, g, goldG), Mth.lerp(pulse, b, goldB), 0.78F * openScale);
            prev = cur;
        }

        poseStack.popPose();
        buffers.endBatch(RenderType.lines());
    }

    private static Vec3 findRabbitOrigin(LocalPlayer player, float partialTick) {
        List<WonderlandCompanion> nearby = player.level().getEntitiesOfClass(
                WonderlandCompanion.class,
                player.getBoundingBox().inflate(48.0),
                c -> c.isAlive() && c.belongsTo(player));
        if (!nearby.isEmpty()) {
            WonderlandCompanion comp = nearby.get(0);
            return comp.getPosition(partialTick).add(0.0, 1.05, 0.0);
        }
        return player.getEyePosition(partialTick).add(player.getLookAngle().scale(0.8)).add(0.0, -0.25, 0.0);
    }

    private static void drawCircle(
            VertexConsumer consumer, Matrix4f mat, Matrix3f normal,
            double cx, double cy, double cz, double radius, int steps,
            float r, float g, float b, float a) {
        for (int i = 0; i < steps; i++) {
            double a0 = (i / (double) steps) * Mth.TWO_PI;
            double a1 = ((i + 1) / (double) steps) * Mth.TWO_PI;
            addLine(consumer, mat, normal,
                    cx + Math.cos(a0) * radius, cy, cz + Math.sin(a0) * radius,
                    cx + Math.cos(a1) * radius, cy, cz + Math.sin(a1) * radius,
                    r, g, b, a);
        }
    }

    private static void addLine(
            VertexConsumer consumer, Matrix4f mat, Matrix3f normal,
            double x0, double y0, double z0, double x1, double y1, double z1,
            float r, float g, float b, float a) {
        float dx = (float) (x1 - x0);
        float dy = (float) (y1 - y0);
        float dz = (float) (z1 - z0);
        float len = Mth.sqrt(dx * dx + dy * dy + dz * dz);
        float nx = len > 1e-5F ? dx / len : 0.0F;
        float ny = len > 1e-5F ? dy / len : 1.0F;
        float nz = len > 1e-5F ? dz / len : 0.0F;
        consumer.vertex(mat, (float) x0, (float) y0, (float) z0)
                .color(r, g, b, a)
                .normal(normal, nx, ny, nz)
                .endVertex();
        consumer.vertex(mat, (float) x1, (float) y1, (float) z1)
                .color(r, g, b, a)
                .normal(normal, nx, ny, nz)
                .endVertex();
    }

    private PocketWatchDragHandler() {}
}
