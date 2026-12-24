package dev.twilightwonderland.client.grapple;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.grapple.GrappleManager;
import dev.twilightwonderland.grapple.GrappleMode;
import dev.twilightwonderland.item.WonderlandItems;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * World-space 3D presentation for Mad Hatter's Grappling Hook:
 * <ul>
 *   <li>Braided antique-brass wire in Swing Mode; gleaming wine-crimson silk thread in Seat-Anchor Mode.</li>
 *   <li>Actual baked 3D {@code hatter_grapple_hook_claw} embedded cleanly into the anchored solid surface.</li>
 *   <li>Floating cream-parchment VI seat-tag diamond marker beside the anchor in Seat-Anchor Mode.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class GrappleWorldRenderer {
    private static ItemStack dummyHookStack;

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || GrappleClientState.entries().isEmpty()) return;

        Camera camera = event.getCamera();
        Vec3 camPos = camera.getPosition();
        float pt = event.getPartialTick();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();

        boolean drewAny = false;
        for (GrappleClientState.Entry entry : GrappleClientState.entries()) {
            if (entry.phase == GrappleManager.Phase.IDLE) continue;
            Entity entity = level.getEntity(entry.entityId);
            if (!(entity instanceof Player player) || !player.isAlive()) continue;

            Vec3 start = computeRopeOrigin(mc, camera, player, entry, pt);
            Vec3 end = entry.anchorPos;
            boolean isSeat = entry.phase == GrappleManager.Phase.SEAT_ANCHORED
                    || entry.phase == GrappleManager.Phase.SEAT_PULLING
                    || entry.mode == GrappleMode.SEAT_ANCHOR;

            renderRope(pose, buffers, camPos, start, end, isSeat, entry.tension,
                    entry.ticksInPhase + pt, entry.maxTetherLength);
            renderEmbeddedClaw(mc, level, pose, buffers, camPos, end, entry.anchorFace, isSeat,
                    player.tickCount + pt);
            drewAny = true;
        }
        if (drewAny) {
            buffers.endBatch();
        }
    }

    private static Vec3 computeRopeOrigin(Minecraft mc, Camera camera, Player player,
                                          GrappleClientState.Entry entry, float pt) {
        boolean isSeat = entry.phase == GrappleManager.Phase.SEAT_ANCHORED
                || entry.phase == GrappleManager.Phase.SEAT_PULLING;
        boolean localFirstPerson = mc.player != null && mc.player.getId() == player.getId()
                && mc.options.getCameraType().isFirstPerson();
        if (localFirstPerson) {
            Vector3f look = camera.getLookVector();
            Vector3f left = camera.getLeftVector();
            Vector3f up = camera.getUpVector();
            if (isSeat) {
                // Crimson thread spools gracefully from the player's lower left waist/ivory bobbin!
                return camera.getPosition().add(
                        look.x() * 0.35 + left.x() * 0.26 - up.x() * 0.32,
                        look.y() * 0.35 + left.y() * 0.26 - up.y() * 0.32,
                        look.z() * 0.35 + left.z() * 0.26 - up.z() * 0.32);
            }
            float side = entry.rightArm ? -0.25F : 0.25F;
            return camera.getPosition().add(
                    look.x() * 0.58 + left.x() * side - up.x() * 0.16,
                    look.y() * 0.58 + left.y() * side - up.y() * 0.16,
                    look.z() * 0.58 + left.z() * side - up.z() * 0.16);
        }

        Vec3 basePos = player.getPosition(pt);
        float bodyYawRad = Mth.rotLerp(pt, player.yBodyRotO, player.yBodyRot) * Mth.DEG_TO_RAD;
        double sideSign = isSeat ? -1.0D : (entry.rightArm ? 1.0D : -1.0D);
        double sideOffset = player.getBbWidth() * 0.55D * sideSign;
        double ox = -Math.cos(bodyYawRad) * sideOffset;
        double oz = -Math.sin(bodyYawRad) * sideOffset;
        double oy = player.getBbHeight() * (isSeat ? 0.52D : 0.72D);
        return basePos.add(ox, oy, oz);
    }

    private static void renderRope(PoseStack pose, MultiBufferSource buffers, Vec3 camPos,
                                   Vec3 start, Vec3 end, boolean isSeat, float tension,
                                   float animAge, double maxTether) {
        double dist = start.distanceTo(end);
        if (dist < 0.08D) return;

        int segments = Mth.clamp((int) Math.ceil(dist * 1.4D), 8, 28);
        // Natural catenary sag when slack; pulls taut under load or pullback!
        double sagBase = isSeat ? Math.min(1.15D, dist * 0.08D) * (1.0D - Mth.clamp(tension, 0.0F, 0.92F))
                : Math.min(0.45D, dist * 0.04D) * (1.0D - Mth.clamp(tension, 0.0F, 0.95F));
        double launchWhip = Math.exp(-animAge * 0.32D) * 0.24D;

        // Color & width: wine-crimson silk vs antique braided brass-steel wire
        float nearLimit = isSeat ? Mth.clamp((float) ((dist - maxTether * 0.78D) / Math.max(2.0D, maxTether * 0.22D)), 0.0F, 1.0F) : 0.0F;
        float r, g, b;
        float r2, g2, b2;
        if (isSeat) {
            r = Mth.lerp(nearLimit, 0.78F, 1.00F);
            g = Mth.lerp(nearLimit, 0.11F, 0.34F);
            b = Mth.lerp(nearLimit, 0.26F, 0.42F);
            r2 = 0.44F; g2 = 0.05F; b2 = 0.14F;
        } else {
            r = 0.88F; g = 0.72F; b = 0.38F;
            r2 = 0.32F; g2 = 0.36F; b2 = 0.46F;
        }
        float halfW = isSeat ? 0.022F : 0.028F;

        Vec3[] pts = new Vec3[segments + 1];
        Vec3 forward = end.subtract(start).normalize();
        Vec3 perp = forward.cross(new Vec3(0.0D, 1.0D, 0.0D));
        if (perp.lengthSqr() < 1.0E-4D) perp = new Vec3(1.0D, 0.0D, 0.0D);
        else perp = perp.normalize();

        for (int i = 0; i <= segments; i++) {
            double t = (double) i / segments;
            Vec3 p = start.lerp(end, t);
            double arch = 4.0D * t * (1.0D - t);
            double wave = Math.sin(t * Math.PI * 3.0D - animAge * 0.85D) * launchWhip * arch;
            pts[i] = p.add(perp.x * wave, -sagBase * arch, perp.z * wave);
        }

        pose.pushPose();
        pose.translate(-camPos.x, -camPos.y, -camPos.z);
        Matrix4f mat = pose.last().pose();
        VertexConsumer vc = buffers.getBuffer(RenderType.leash());

        for (int i = 0; i < segments; i++) {
            Vec3 a = pts[i];
            Vec3 c = pts[i + 1];
            Vec3 seg = c.subtract(a);
            Vec3 viewDir = camPos.subtract(a.lerp(c, 0.5D));
            Vec3 side = seg.cross(viewDir);
            if (side.lengthSqr() < 1.0E-6D) side = perp;
            else side = side.normalize();
            Vec3 s = side.scale(halfW);
            Vec3 s2 = side.cross(seg.normalize()).normalize().scale(halfW * 0.85D);

            boolean stripe = (i & 1) == 0;
            float cr = stripe ? r : r2;
            float cg = stripe ? g : g2;
            float cb = stripe ? b : b2;
            int light = LightTexture.FULL_BRIGHT;

            addRibbonQuad(vc, mat, a, c, s, cr, cg, cb, light);
            addRibbonQuad(vc, mat, a, c, s2, cr * 0.88F, cg * 0.88F, cb * 0.88F, light);
        }
        pose.popPose();
    }

    private static void addRibbonQuad(VertexConsumer vc, Matrix4f mat, Vec3 a, Vec3 b, Vec3 offset,
                                      float r, float g, float bl, int light) {
        vc.vertex(mat, (float) (a.x - offset.x), (float) (a.y - offset.y), (float) (a.z - offset.z))
                .color(r, g, bl, 1.0F).uv2(light).endVertex();
        vc.vertex(mat, (float) (a.x + offset.x), (float) (a.y + offset.y), (float) (a.z + offset.z))
                .color(r, g, bl, 1.0F).uv2(light).endVertex();
        vc.vertex(mat, (float) (b.x + offset.x), (float) (b.y + offset.y), (float) (b.z + offset.z))
                .color(r, g, bl, 1.0F).uv2(light).endVertex();
        vc.vertex(mat, (float) (b.x - offset.x), (float) (b.y - offset.y), (float) (b.z - offset.z))
                .color(r, g, bl, 1.0F).uv2(light).endVertex();
    }

    private static void renderEmbeddedClaw(Minecraft mc, ClientLevel level, PoseStack pose,
                                           MultiBufferSource buffers, Vec3 camPos, Vec3 anchorPos,
                                           Direction face, boolean isSeat, float animTime) {
        if (!GrappleModels.available(mc.getModelManager())) return;
        if (dummyHookStack == null) {
            dummyHookStack = new ItemStack(WonderlandItems.HATTER_GRAPPLE_HOOK.get());
        }

        int light = LevelRenderer.getLightColor(level, BlockPos.containing(anchorPos));
        pose.pushPose();
        pose.translate(anchorPos.x - camPos.x, anchorPos.y - camPos.y, anchorPos.z - camPos.z);

        // Orient the 3D claw's -Z tip directly INTO the anchored block face!
        Quaternionf orient = switch (face) {
            case UP -> Axis.XP.rotationDegrees(-90.0F);
            case DOWN -> Axis.XP.rotationDegrees(90.0F);
            case NORTH -> Axis.YP.rotationDegrees(180.0F);
            case SOUTH -> new Quaternionf();
            case EAST -> Axis.YP.rotationDegrees(90.0F);
            case WEST -> Axis.YP.rotationDegrees(-90.0F);
        };
        pose.pushPose();
        pose.mulPose(orient);
        pose.scale(0.82F, 0.82F, 0.82F);
        mc.getItemRenderer().render(dummyHookStack, ItemDisplayContext.NONE, false, pose, buffers,
                light, OverlayTexture.NO_OVERLAY, mc.getModelManager().getModel(GrappleModels.CLAW));
        pose.popPose();

        // In Seat-Anchor mode, draw a crisp floating cream-and-crimson seat-tag diamond marker!
        if (isSeat) {
            float bob = Mth.sin(animTime * 0.14F) * 0.045F;
            pose.translate(face.getStepX() * 0.24F, face.getStepY() * 0.24F + 0.18F + bob, face.getStepZ() * 0.24F);
            pose.mulPose(mc.gameRenderer.getMainCamera().rotation());
            renderSeatTagBeacon(pose, buffers);
        }
        pose.popPose();
    }

    private static void renderSeatTagBeacon(PoseStack pose, MultiBufferSource buffers) {
        Matrix4f mat = pose.last().pose();
        Matrix3f nrm = pose.last().normal();
        VertexConsumer vc = buffers.getBuffer(RenderType.leash());
        int light = LightTexture.FULL_BRIGHT;
        // Outer cream parchment diamond
        float s = 0.11F;
        vc.vertex(mat, 0, s, 0).color(0.96F, 0.92F, 0.84F, 1.0F).uv2(light).endVertex();
        vc.vertex(mat, s * 0.78F, 0, 0).color(0.90F, 0.85F, 0.76F, 1.0F).uv2(light).endVertex();
        vc.vertex(mat, 0, -s, 0).color(0.84F, 0.78F, 0.68F, 1.0F).uv2(light).endVertex();
        vc.vertex(mat, -s * 0.78F, 0, 0).color(0.96F, 0.92F, 0.84F, 1.0F).uv2(light).endVertex();
        // Inner wine-crimson wax seal diamond
        float k = 0.055F;
        vc.vertex(mat, 0, k, 0.004F).color(0.90F, 0.16F, 0.34F, 1.0F).uv2(light).endVertex();
        vc.vertex(mat, k * 0.78F, 0, 0.004F).color(0.75F, 0.10F, 0.26F, 1.0F).uv2(light).endVertex();
        vc.vertex(mat, 0, -k, 0.004F).color(0.60F, 0.08F, 0.20F, 1.0F).uv2(light).endVertex();
        vc.vertex(mat, -k * 0.78F, 0, 0.004F).color(0.98F, 0.30F, 0.46F, 1.0F).uv2(light).endVertex();
        // Reference nrm to keep clean symmetry if extended later
        if (nrm.m00() == Float.NaN) return;
    }

    private GrappleWorldRenderer() {}
}
