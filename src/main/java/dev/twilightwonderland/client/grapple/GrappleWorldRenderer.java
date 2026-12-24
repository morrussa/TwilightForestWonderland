package dev.twilightwonderland.client.grapple;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.client.firstperson.FirstPersonFrame;
import dev.twilightwonderland.config.WonderlandClientConfig;
import dev.twilightwonderland.grapple.GrappleMode;
import dev.twilightwonderland.grapple.HatterGrappleHookItem;
import dev.twilightwonderland.item.WonderlandItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** World layer only. Work in camera-relative doubles until the last vertex, including at large coordinates. */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class GrappleWorldRenderer {
    private static final RenderType CORD = RenderType.entityCutoutNoCull(
            ResourceLocation.fromNamespaceAndPath(TwilightWonderland.MOD_ID, "textures/entity/hat_cord.png"));
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final Vec3 EAST = new Vec3(1, 0, 0);
    private static final int SIDES = 6;
    private static ItemStack model;

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || GrappleClientState.entries().isEmpty()) return;
        var pose = event.getPoseStack();
        var buffers = mc.renderBuffers().bufferSource();
        Vec3 camera = event.getCamera().getPosition();
        float pt = event.getPartialTick();
        boolean drew = false;
        for (var e : GrappleClientState.entries()) {
            if (!e.deployed(pt) || !(mc.level.getEntity(e.entityId) instanceof Player player) || !player.isAlive()) continue;
            Vec3 anchored = e.anchorPos;
            Vec3 start = origin(mc, event, player, e, pt);
            Vec3 target = anchored.subtract(camera);
            if (start.distanceToSqr(target) > 128 * 128) continue;
            var motion = e.motion(pt);
            Vec3 direction = start.subtract(target).normalize();
            Vec3 normal = e.phase.boss() ? direction : Vec3.atLowerCornerOf(e.anchorFace.getNormal());
            // Align with travel first, then bite into the struck surface. Local +Z points to the tail.
            Vec3 shaft = direction.lerp(normal, Mth.clamp((motion.flight() - .72F) / .28F, 0, 1)).normalize();
            if (shaft.lengthSqr() < .5) shaft = normal;
            Vec3 tail = start.lerp(target.add(shaft.scale(.49)), motion.flight());
            boolean seat = e.mode == GrappleMode.SEAT_ANCHOR;
            float age = player.tickCount + pt;
            int light = LevelRenderer.getLightColor(mc.level, BlockPos.containing(anchored.add(normal.scale(.1))));
            if (tail.distanceToSqr(start) > .01) {
                var vc = buffers.getBuffer(CORD);
                cord(pose.last(), vc, start, tail, seat, e.tension, motion, age,
                        LevelRenderer.getLightColor(mc.level, player.blockPosition()), light);
                if (motion.friction() > 0) sparks(pose.last(), buffers.getBuffer(RenderType.lightning()),
                        start, event, age, motion.friction());
            }
            if (model == null) model = new ItemStack(WonderlandItems.HATTER_GRAPPLE_HOOK.get());
            pose.pushPose();
            pose.translate(tail.x, tail.y, tail.z);
            pose.mulPose(new Quaternionf().rotationTo(0, 0, 1, (float)shaft.x, (float)shaft.y, (float)shaft.z));
            pose.translate(0, -3.32 / 16, 5.0 / 16);
            mc.getItemRenderer().render(model, ItemDisplayContext.NONE, false, pose, buffers, light,
                    OverlayTexture.NO_OVERLAY, mc.getModelManager().getModel(GrappleModels.CLAW));
            pose.popPose();
            drew = true;
        }
        if (drew) buffers.endBatch();
    }

    private static Vec3 origin(Minecraft mc, RenderLevelStageEvent event, Player player,
                               GrappleClientState.Entry e, float pt) {
        var camera = event.getCamera();
        if (camera.getEntity() == player && mc.options.getCameraType().isFirstPerson()) {
            Vector3f v;
            if (player == mc.player && HatterGrappleHookItem.heldHand(player) != null
                    && WonderlandClientConfig.customFirstPersonAnimationsEnabled() && !mc.options.hideGui) {
                v = GrappleHandRenderer.INSTANCE.outlet(new FirstPersonFrame(mc, mc.player, pt), e.rightArm);
                // The item camera is 70° even with the player's world FOV slider or sprint zoom.
                float ratio = 1 / (float)(Math.tan(Math.toRadians(35)) * event.getProjectionMatrix().m11());
                v.mul(ratio, ratio, 1);
            } else {
                v = new Vector3f(e.rightArm ? .32F : -.32F, -.55F, -.36F);
            }
            // Hand space is +X right and -Z forward. Camera's basis is +X left and +Z forward.
            return new Vec3(camera.getLeftVector()).scale(-v.x)
                    .add(new Vec3(camera.getUpVector()).scale(v.y))
                    .add(new Vec3(camera.getLookVector()).scale(-v.z));
        }
        float yaw = Mth.rotLerp(pt, player.yBodyRotO, player.yBodyRot) * Mth.DEG_TO_RAD;
        double side = e.rightArm ? .39 : -.39;
        return player.getPosition(pt).subtract(camera.getPosition())
                .add(-Math.cos(yaw) * side - Math.sin(yaw) * .5, player.getBbHeight() * .51,
                        -Math.sin(yaw) * side + Math.cos(yaw) * .5);
    }

    private static void cord(PoseStack.Pose pose, VertexConsumer vc, Vec3 a, Vec3 b, boolean seat, float tension,
                             HarpoonMotion motion, float age, int headLight, int endLight) {
        Vec3 delta = b.subtract(a);
        double length = delta.length();
        Vec3 axis = delta.normalize();
        Vec3 side = axis.cross(Math.abs(axis.y) > .95 ? EAST : UP).normalize();
        Vec3 top = side.cross(axis);
        Vec3[] ring = new Vec3[SIDES];
        for (int j = 0; j < SIDES; j++) {
            double angle = j * (Math.PI * 2 / SIDES);
            ring[j] = side.scale(Math.cos(angle)).add(top.scale(Math.sin(angle)));
        }
        int segments = Mth.clamp((int)Math.ceil(length * 1.7), 10, 52);
        double sag = Math.min(length * .085, seat ? 1.1 : .24)
                * (1 - Mth.clamp(tension, 0, 1)) * (1 - motion.friction());
        Vec3 prev = a;
        float scroll = motion.friction() * age * .48F;
        float v0 = scroll;
        for (int i = 1; i <= segments; i++) {
            double t = i / (double)segments;
            double arc = 4 * t * (1 - t);
            double whip = Math.min(.12, length * .025) * Math.sin(7 * t - age) * arc * (1 - motion.flight());
            Vec3 next = a.lerp(b, t).add(side.scale(whip)).add(0, -arc * sag, 0);
            float v1 = v0 + (float)prev.distanceTo(next) * 1.36F;
            int light = i * 2 <= segments ? headLight : endLight;
            double r0 = radius(prev), r1 = radius(next);
            for (int j = 0; j < SIDES; j++) {
                Vec3 p = ring[j], q = ring[(j + 1) % SIDES];
                Vec3 n = p.add(q).normalize();
                float u0 = j / (float)SIDES, u1 = (j + 1F) / SIDES;
                int rgb = seat ? 0xff7781 : 0xffdbab;
                vertex(vc, pose, prev.add(p.scale(r0)), n, rgb, u0, v0, light);
                vertex(vc, pose, prev.add(q.scale(r0)), n, rgb, u1, v0, light);
                vertex(vc, pose, next.add(q.scale(r1)), n, rgb, u1, v1, light);
                vertex(vc, pose, next.add(p.scale(r1)), n, rgb, u0, v1, light);
            }
            prev = next;
            v0 = v1;
        }
    }

    private static double radius(Vec3 point) {
        return Math.min(.047, .013 + point.length() * .008);
    }

    private static void vertex(VertexConsumer vc, PoseStack.Pose pose, Vec3 pos, Vec3 n, int rgb, float u, float v, int light) {
        vc.vertex(pose.pose(), (float)pos.x, (float)pos.y, (float)pos.z)
                .color(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, 255).uv(u, v)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light)
                .normal(pose.normal(), (float)n.x, (float)n.y, (float)n.z).endVertex();
    }

    // Render-time, deterministic sparks. They follow the moving guide instead of lingering behind the camera.
    private static void sparks(PoseStack.Pose pose, VertexConsumer vc, Vec3 origin, RenderLevelStageEvent event,
                               float age, float power) {
        Vec3 left = new Vec3(event.getCamera().getLeftVector());
        Vec3 up = new Vec3(event.getCamera().getUpVector());
        Vec3 normal = new Vec3(event.getCamera().getLookVector()).reverse();
        for (int i = 0; i < 13; i++) {
            float t = (age * .37F + i * .618F) % 1;
            float angle = i * 2.4F + Mth.floor(age * .37F + i * .618F) * 1.77F;
            Vec3 dir = left.scale(Mth.cos(angle)).add(up.scale(.5 + .79 * Mth.sin(angle)));
            Vec3 center = origin.add(dir.scale(.034 + t * .17)).add(up.scale(-.075 * t * t));
            Vec3 width = dir.cross(normal).scale(.006 * (1 - t) * power);
            Vec3 tip = center.add(dir.scale(.044 * (1 - t) * power));
            streak(vc, pose, center, tip, width.scale(2.2), 90);
            streak(vc, pose, center, tip, width, 250);
        }
    }

    private static void streak(VertexConsumer vc, PoseStack.Pose pose, Vec3 center, Vec3 tip, Vec3 width, int alpha) {
        spark(vc, pose, center.subtract(width), 83, 15, alpha);
        spark(vc, pose, center.add(width), 142, 36, alpha);
        spark(vc, pose, tip.add(width.scale(.28)), 224, 126, alpha);
        spark(vc, pose, tip.subtract(width.scale(.28)), 224, 126, alpha);
    }

    private static void spark(VertexConsumer vc, PoseStack.Pose pose, Vec3 p, int green, int blue, int alpha) {
        vc.vertex(pose.pose(), (float)p.x, (float)p.y, (float)p.z).color(255, green, blue, alpha).endVertex();
    }

    private GrappleWorldRenderer() {}
}
