package dev.twilightwonderland.client.companion;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.companion.CompanionNetwork;
import dev.twilightwonderland.companion.WonderlandCompanion;
import dev.twilightwonderland.item.RabbitPocketWatchItem;
import dev.twilightwonderland.item.WonderlandItems;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Client-side hold-and-drag tactical teleport controller & 3D world-space clockwork reticle
 * for White Rabbit's Pocket Watch. Pure RenderType.lines() for 100% Iris/Oculus/Embeddium compatibility.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class PocketWatchDragHandler {
    private static boolean dragging;
    private static boolean cancelled;
    private static double maxProjectionRange = 26.0;
    @Nullable
    private static Vec3 targetPos;
    private static boolean targetValid;

    public static void beginDrag(Player player) {
        dragging = true;
        cancelled = false;
        maxProjectionRange = 26.0;
        if (player instanceof LocalPlayer local) {
            updateTarget(local);
        }
    }

    public static void finishDrag(Player player) {
        if (dragging && !cancelled && targetPos != null) {
            CompanionNetwork.sendTeleport(targetPos);
        }
        reset();
    }

    public static void reset() {
        dragging = false;
        cancelled = false;
        targetPos = null;
        targetValid = false;
    }

    public static boolean isDragging() {
        return dragging && !cancelled;
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (!dragging) return;

        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || !player.isUsingItem()
                || !player.getUseItem().is(WonderlandItems.RABBIT_POCKET_WATCH.get())) {
            reset();
            return;
        }
        if (cancelled) return;

        updateTarget(player);
        if (targetPos != null) {
            double dist = player.position().distanceTo(targetPos);
            String key = targetValid
                    ? "hud.twilight_wonderland.pocket_watch.aim_valid"
                    : "hud.twilight_wonderland.pocket_watch.aim_invalid";
            player.displayClientMessage(
                    Component.translatable(key, String.format("%.1f", dist))
                            .withStyle(targetValid ? ChatFormatting.AQUA : ChatFormatting.RED),
                    true);
        }
    }

    @SubscribeEvent
    public static void onMouseScroll(InputEvent.MouseScrollingEvent event) {
        if (!isDragging()) return;
        double delta = event.getScrollDelta();
        if (Math.abs(delta) > 0.01) {
            maxProjectionRange = Mth.clamp(maxProjectionRange + Math.signum(delta) * 2.5, 4.0, RabbitPocketWatchItem.MAX_RANGE);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onInteractionKey(InputEvent.InteractionKeyMappingTriggered event) {
        if (!isDragging()) return;
        if (event.isAttack()) {
            cancelled = true;
            event.setSwingHand(false);
            event.setCanceled(true);
            LocalPlayer player = Minecraft.getInstance().player;
            if (player != null) {
                player.stopUsingItem();
                player.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.5F, 0.75F);
                player.displayClientMessage(Component.translatable("hud.twilight_wonderland.pocket_watch.cancelled")
                        .withStyle(ChatFormatting.GRAY), true);
            }
        }
    }

    private static void updateTarget(LocalPlayer player) {
        Level level = player.level();
        Vec3 eye = player.getEyePosition(1.0F);
        Vec3 look = player.getLookAngle();
        Vec3 end = eye.add(look.scale(maxProjectionRange));

        BlockHitResult hit = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        Vec3 raw;
        if (hit.getType() == HitResult.Type.BLOCK) {
            if (hit.getDirection() == Direction.UP) {
                raw = new Vec3(hit.getLocation().x, hit.getBlockPos().getY() + 1.0, hit.getLocation().z);
            } else {
                Vec3 offset = hit.getLocation().add(
                        hit.getDirection().getStepX() * 0.45,
                        hit.getDirection().getStepY() * 0.15,
                        hit.getDirection().getStepZ() * 0.45);
                raw = snapDownToGround(level, offset, 4);
            }
        } else {
            raw = snapDownToGround(level, end, 6);
        }

        targetPos = raw;
        targetValid = isClientSpotValid(level, raw);
    }

    private static Vec3 snapDownToGround(Level level, Vec3 pos, int maxDrop) {
        BlockPos start = BlockPos.containing(pos);
        for (int dy = 1; dy >= -maxDrop; dy--) {
            BlockPos feet = start.offset(0, dy, 0);
            if (level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), Direction.UP)
                    && level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()
                    && level.getBlockState(feet.above()).getCollisionShape(level, feet.above()).isEmpty()) {
                return new Vec3(pos.x, feet.getY(), pos.z);
            }
        }
        return pos;
    }

    private static boolean isClientSpotValid(Level level, Vec3 pos) {
        BlockPos feet = BlockPos.containing(pos);
        if (!level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), Direction.UP)) return false;
        if (!level.getFluidState(feet).isEmpty() || !level.getFluidState(feet.above()).isEmpty()) return false;
        AABB box = new AABB(pos.x - 0.3, feet.getY(), pos.z - 0.3,
                pos.x + 0.3, feet.getY() + 1.82, pos.z + 0.3);
        return level.noCollision(box);
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        if (!isDragging() || targetPos == null) return;

        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) return;

        Camera camera = event.getCamera();
        Vec3 camPos = camera.getPosition();
        PoseStack poseStack = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());

        poseStack.pushPose();
        poseStack.translate(-camPos.x, -camPos.y, -camPos.z);
        Matrix4f mat = poseStack.last().pose();
        Matrix3f normal = poseStack.last().normal();

        float time = (player.tickCount + event.getPartialTick()) * 0.08F;
        float r = targetValid ? 0.56F : 0.94F;
        float g = targetValid ? 0.90F : 0.28F;
        float b = targetValid ? 1.00F : 0.36F;
        float goldR = targetValid ? 0.96F : 0.85F;
        float goldG = targetValid ? 0.82F : 0.24F;
        float goldB = targetValid ? 0.48F : 0.30F;

        double tx = targetPos.x;
        double ty = targetPos.y + 0.05;
        double tz = targetPos.z;

        // Outer clock-dial ground ring
        drawCircle(lines, mat, normal, tx, ty, tz, 0.72, 28, r, g, b, 0.92F);
        // Inner rotating gear ring
        drawCircle(lines, mat, normal, tx, ty + 0.02, tz, 0.44, 20, goldR, goldG, goldB, 0.85F);

        // 12 clockwork radial ticks around the landing circle
        for (int i = 0; i < 12; i++) {
            double ang = (i / 12.0) * Mth.TWO_PI + time * 0.25;
            double inner = (i % 3 == 0) ? 0.44 : 0.56;
            double outer = 0.72;
            addLine(lines, mat, normal,
                    tx + Math.cos(ang) * inner, ty + 0.02, tz + Math.sin(ang) * inner,
                    tx + Math.cos(ang) * outer, ty + 0.02, tz + Math.sin(ang) * outer,
                    goldR, goldG, goldB, 0.9F);
        }

        // Rotating clock hands & vertical positioning beacon
        double minAng = -time * 1.4;
        double hrAng = -time * 0.25;
        addLine(lines, mat, normal, tx, ty + 0.03, tz,
                tx + Math.cos(minAng) * 0.42, ty + 0.03, tz + Math.sin(minAng) * 0.42,
                1.0F, 0.36F, 0.46F, 0.95F);
        addLine(lines, mat, normal, tx, ty + 0.03, tz,
                tx + Math.cos(hrAng) * 0.26, ty + 0.03, tz + Math.sin(hrAng) * 0.26,
                goldR, goldG, goldB, 0.95F);

        // Soft vertical indicator pillar matching White Rabbit's silhouette height (1.78 blocks)
        addLine(lines, mat, normal, tx, ty, tz, tx, ty + 1.75, tz, r, g, b, 0.65F);
        drawCircle(lines, mat, normal, tx, ty + 1.75, tz, 0.24, 16, goldR, goldG, goldB, 0.65F);

        // Curved tether arc from the White Rabbit (or player if recalled) to targetPos
        Vec3 origin = findRabbitOrigin(player, event.getPartialTick());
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
                    Mth.lerp(pulse, r, goldR), Mth.lerp(pulse, g, goldG), Mth.lerp(pulse, b, goldB), 0.78F);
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
