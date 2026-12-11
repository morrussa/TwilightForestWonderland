package dev.twilightwonderland.client.item;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.client.firstperson.FirstPersonItemRenderer;
import dev.twilightwonderland.client.revolver.GunAttachmentClient;
import dev.twilightwonderland.combat.revolver.Cartridge;
import dev.twilightwonderland.combat.revolver.FirearmItem;
import dev.twilightwonderland.combat.revolver.RevolverItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.event.RenderHandEvent;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

final class RevolverHandEffects {
    private static final ResourceLocation FLASH = ResourceLocation.fromNamespaceAndPath(TwilightWonderland.MOD_ID,
            "textures/effects/revolver_flash.png");

    static Parts parts(ItemStack stack) {
        var models = Minecraft.getInstance().getModelManager();
        BakedModel body = models.getModel(RevolverItem.hasScalpel(stack) ? RevolverModels.TIED_BODY : RevolverModels.BODY);
        BakedModel cylinder = models.getModel(RevolverModels.CYLINDER);
        BakedModel yoke = models.getModel(RevolverModels.OPEN_YOKE);
        BakedModel rod = models.getModel(RevolverModels.EJECTOR_ROD);
        BakedModel hammer = models.getModel(RevolverModels.HAMMER);
        BakedModel trigger = models.getModel(RevolverModels.TRIGGER);
        BakedModel round = models.getModel(RevolverModels.ROUND);
        BakedModel missing = models.getMissingModel();
        return body == missing || cylinder == missing || yoke == missing || rod == missing
                || hammer == missing || trigger == missing || round == missing
                ? null : new Parts(body, cylinder, yoke, rod, hammer, trigger, round);
    }

    record Parts(BakedModel body, BakedModel cylinder, BakedModel yoke, BakedModel rod,
                 BakedModel hammer, BakedModel trigger, BakedModel round) {}

    static void render(FirearmPose.HandFrame sample, Parts parts, LocalPlayer player, RenderHandEvent event,
                       boolean support, boolean spareEmpty) {
        Minecraft mc = Minecraft.getInstance();
        ItemRenderer renderer = mc.getItemRenderer();
        PoseStack pose = event.getPoseStack();
        ItemStack stack = sample.stack();
        var frame = sample.reload();
        float side = sample.arm() == HumanoidArm.RIGHT ? 1.0F : -1.0F;
        float aspect = (float) mc.getWindow().getWidth() / Math.max(1, mc.getWindow().getHeight());
        float fit = Mth.clamp(aspect * 9.0F / 16.0F, 0.55F, 1.0F);
        var melee = RevolverLocomotion.Melee.sample(event.getSwingProgress(), RevolverItem.hasScalpel(stack));
        float time = player.level().getGameTime() % 128 + event.getPartialTick();
        var draw = FirearmPose.draw(player, event.getHand(), stack, event.getPartialTick());
        float inward = GunAttachmentClient.selfPose(player, event.getHand(), event.getPartialTick());
        var rig = new RevolverViewRig(frame, side, fit, draw, sample.recoil(), sample.drum(),
                melee, sample.locomotion(), time, inward);

        pose.pushPose();
        try {
            transform(pose, rig.body);
            draw(renderer, stack, event, parts.body);
            drawPivoted(renderer, stack, event, parts.hammer,
                    RevolverMechanism.HAMMER_PIVOT_X, RevolverMechanism.HAMMER_PIVOT_Y, sample.mechanism().hammerDegrees());
            drawPivoted(renderer, stack, event, parts.trigger,
                    RevolverMechanism.TRIGGER_PIVOT_X, RevolverMechanism.TRIGGER_PIVOT_Y, sample.mechanism().triggerDegrees());
            if (frame.open() > 0.001F) drawYoke(renderer, stack, event, parts.yoke, frame.open());
            float shotRoll = FirearmItem.shotSequence(stack) * 67.0F;
            flash(event, sample.recoil().flash(), sample.recoil().profile(), shotRoll, inward);
            gapFlash(event, sample.recoil().gapFlash(), sample.recoil().profile(), shotRoll, inward);
        } finally {
            pose.popPose();
        }
        pose.pushPose();
        try {
            transform(pose, rig.cylinder);
            draw(renderer, stack, event, parts.cylinder);
            for (int slot = 0; slot < RevolverItem.CAPACITY; slot++) {
                Cartridge type = frame.seatedType(slot, sample.chambers().chamber(slot), sample.loading());
                var p = sample.drum().socket(slot, frame.first());
                if (type != null) {
                    pose.pushPose();
                    pose.translate(p.x(), p.y(), p.z());
                    drawRound(renderer, event, parts, type);
                    pose.popPose();
                } else if (slot != frame.carriedSlot()) {
                    // Show spent brass casings sliding flush out of empty chambers, then spilling down under view-space gravity.
                    var eject = RevolverMechanism.spentCasing(frame.using(), sample.opening(), frame.press(), slot);
                    if (eject.visible() && eject.viewDropY() == 0.0F) {
                        pose.pushPose();
                        pose.translate(p.x() + eject.slideX(), p.y(), p.z());
                        drawRound(renderer, event, parts, Cartridge.BLANK);
                        pose.popPose();
                    }
                }
            }
        } finally {
            pose.popPose();
        }
        // Render detached falling brass casings in view space so gravity always pulls them straight down clear of the grip.
        if (frame.using() && sample.opening() > 0.645F && sample.opening() < 0.90F) {
            for (int slot = 0; slot < RevolverItem.CAPACITY; slot++) {
                Cartridge type = frame.seatedType(slot, sample.chambers().chamber(slot), sample.loading());
                if (type != null || slot == frame.carriedSlot()) continue;
                var eject = RevolverMechanism.spentCasing(true, sample.opening(), frame.press(), slot);
                if (!eject.visible() || eject.viewDropY() == 0.0F) continue;
                var p = sample.drum().socket(slot, frame.first());
                Vector3f pos = rig.cylinder.transformPosition(p.x() + eject.slideX(), p.y(), p.z(), new Vector3f())
                        .add(eject.viewDriftX() * side * fit, eject.viewDropY(), 0.0F);
                pose.pushPose();
                try {
                    transform(pose, new Matrix4f(rig.carrier).setTranslation(pos));
                    pose.mulPose(Axis.ZP.rotationDegrees(eject.tumbleDegrees()));
                    drawRound(renderer, event, parts, Cartridge.BLANK);
                } finally {
                    pose.popPose();
                }
            }
        }
        pose.pushPose();
        try {
            transform(pose, rig.carrier);
            pose.translate(-RevolverReloadMotion.ROD_TRAVEL * frame.press(), 0, 0);
            draw(renderer, stack, event, parts.rod);
        } finally {
            pose.popPose();
        }

        var gesture = frame.support();
        Vector3f target = rig.support(gesture, spareEmpty);
        if (frame.carriedSlot() >= 0) {
            // When returning from an interrupted reload into a two-handed grip, drop the unseated round clear before reaching the handle.
            float stow = !frame.using() && spareEmpty ? Mth.clamp(1.0F - gesture.presence(), 0.0F, 1.0F) : 0.0F;
            if (stow < 0.35F) {
                Vector3f roundPos = stow > 0.0F ? new Vector3f(target).add(0.0F, -0.24F * stow, 0.06F * stow) : target;
                pose.pushPose();
                try {
                    // Use rig.carrier (unrotated by cumulative drum.degrees()) and canonical mirrored tilt (no duplicate * side).
                    transform(pose, new Matrix4f(rig.carrier).setTranslation(roundPos));
                    pose.mulPose(Axis.YP.rotationDegrees(-25.0F * gesture.tilt()));
                    pose.mulPose(Axis.ZP.rotationDegrees(20.0F * gesture.tilt()));
                    drawRound(renderer, event, parts, sample.loading());
                } finally {
                    pose.popPose();
                }
            }
        }
        float drawCatch = (1.0F - draw.brace()) * 14.0F * Mth.sin(Mth.PI * draw.brace());
        float firingTwist = frame.pose().grip() + sample.recoil().wrist()
                + sample.locomotion().wrist() + melee.wrist() + drawCatch;
        wrist(event, player, sample.arm(), rig.grip(), fit, firingTwist, false, 0.0F);
        if (support && (spareEmpty || gesture.presence() > 0.001F)) {
            float supportTwist = gesture.wristRoll() + sample.recoil().wrist() * 0.35F * (1.0F - gesture.presence());
            wrist(event, player, sample.arm().getOpposite(), target, fit, supportTwist, true, gesture.presence());
        }
    }

    private static void wrist(RenderHandEvent event, LocalPlayer player, HumanoidArm arm, Vector3f palm,
                              float fit, float twist, boolean support, float reach) {
        float side = arm == HumanoidArm.RIGHT ? 1.0F : -1.0F;
        Vector3f axis = new Vector3f(palm)
                .sub(side * (support ? RevolverViewRig.SUPPORT_ELBOW_X : RevolverViewRig.ELBOW_X) * fit,
                        support ? RevolverViewRig.SUPPORT_ELBOW_Y : RevolverViewRig.ELBOW_Y,
                        support ? RevolverViewRig.SUPPORT_ELBOW_Z : RevolverViewRig.ELBOW_Z)
                .normalize();
        Quaternionf turn = new Quaternionf().rotationTo(0, 1, 0, axis.x, axis.y, axis.z)
                .rotateY(side * (twist + (support ? 24.0F : -18.0F)) * Mth.DEG_TO_RAD);
        float width = 0.82F;
        if (reach > 0.0F) {
            // Place the inside edge of the distal skin face on the socket, leaving the prop outside the palm.
            Vector3f inward = turn.transformInverse(new Vector3f(-side, 0.08F, 0.0F));
            float halfX = (player.getModelName().equals("slim") ? 1.5F : 2.0F) / 16.0F;
            Vector3f edge = new Vector3f(halfX * Mth.clamp(inward.x * 6.0F, -1.0F, 1.0F), 0.0F,
                    0.125F * Mth.clamp(inward.z * 6.0F, -1.0F, 1.0F));
            palm.sub(turn.transform(edge).mul(width * reach));
        }
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        try {
            pose.translate(palm.x, palm.y, palm.z);
            pose.mulPose(turn);
            pose.scale(width, 1.0F, width);
            FirstPersonItemRenderer.wrist(pose, event, player, arm);
        } finally {
            pose.popPose();
        }
    }

    private static void transform(PoseStack pose, Matrix4f transform) {
        pose.mulPoseMatrix(transform);
        pose.last().normal().mul(transform.normal(new Matrix3f()));
    }

    private static void drawPivoted(ItemRenderer renderer, ItemStack stack, RenderHandEvent event, BakedModel model,
                                    float pivotX, float pivotY, float degrees) {
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        try {
            if (Math.abs(degrees) > 0.01F) {
                pose.translate(pivotX, pivotY, 0.0F);
                pose.mulPose(Axis.ZP.rotationDegrees(degrees));
                pose.translate(-pivotX, -pivotY, 0.0F);
            }
            draw(renderer, stack, event, model);
        } finally {
            pose.popPose();
        }
    }

    private static void drawYoke(ItemRenderer renderer, ItemStack stack, RenderHandEvent event, BakedModel yoke, float open) {
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        float pivotY = (8.21F - 8.0F) / 16.0F;
        float pivotZ = (7.24F - 8.0F) / 16.0F;
        pose.translate(0.0F, pivotY, pivotZ);
        pose.mulPose(Axis.XP.rotationDegrees(90.0F * (1.0F - open)));
        pose.translate(0.0F, -pivotY, -pivotZ);
        draw(renderer, stack, event, yoke);
        pose.popPose();
    }

    private static void draw(ItemRenderer renderer, ItemStack stack, RenderHandEvent event, BakedModel model) {
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        try {
            // These mesh parts and the round use the block atlas. The left view reverses triangle winding.
            pose.translate(-0.5F, -0.5F, -0.5F);
            var vertices = ItemRenderer.getFoilBufferDirect(event.getMultiBufferSource(),
                    RenderType.entityCutoutNoCull(TextureAtlas.LOCATION_BLOCKS), true, stack.hasFoil());
            renderer.renderModelLists(model, stack, event.getPackedLight(), OverlayTexture.NO_OVERLAY, pose, vertices);
        } finally {
            pose.popPose();
        }
    }

    private static void drawRound(ItemRenderer renderer, RenderHandEvent event, Parts parts, Cartridge type) {
        var models = Minecraft.getInstance().getModelManager();
        BakedModel model = type == Cartridge.STANDARD ? parts.round : models.getModel(RevolverModels.round(type));
        draw(renderer, RevolverModels.icon(type), event, model == models.getMissingModel() ? parts.round : model);
    }

    private static void flash(RenderHandEvent event, float flash, RevolverRecoil.Profile profile, float roll, float inward) {
        if (flash <= 0.0F) return;
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        pose.translate((17.665F - 8.0F) / 16.0F, (9.665F - 8.0F) / 16.0F, 0.0F);
        float intensity = Mth.clamp(flash, 0.0F, 1.35F);
        // The star opens fast and holds while it fades, so the first frames read as a high-pressure blast, not a puff.
        float size = Mth.lerp(1.0F - Mth.clamp(intensity, 0.0F, 1.0F), 0.44F, 0.30F)
                * (0.86F + 0.16F * profile.flash()) * (1.0F - 0.55F * inward);
        int alpha = Mth.clamp(Mth.ceil(255.0F * Mth.sqrt(Math.min(1.0F, intensity))), 0, 255);
        int r = profile.r(), g = profile.g(), b = profile.b();
        var vertices = event.getMultiBufferSource().getBuffer(RenderType.entityTranslucentEmissive(FLASH));
        for (int i = 0; i < 3; i++) {
            pose.pushPose();
            pose.mulPose(Axis.XP.rotationDegrees(roll + i * 60.0F));
            front(vertices, pose.last(), size, size * 0.48F, alpha, r, g, b);
            pose.popPose();
        }
        for (int i = 0; i < 2; i++) {
            pose.pushPose();
            pose.mulPose(Axis.XP.rotationDegrees(roll + i * 90.0F));
            side(vertices, pose.last(), size * 0.82F, alpha, r, g, b);
            pose.popPose();
        }
        // Keep the outer glow anchored right at the muzzle crown instead of pushing it far forward.
        front(vertices, pose.last(), size * 1.95F, size * 0.22F, Mth.ceil(alpha * 0.34F), r, g, b);
        pose.popPose();
    }

    /** Crisp sideways gas burst escaping the cylinder-to-barrel gap — signature of a heavy-caliber revolver. */
    private static void gapFlash(RenderHandEvent event, float gap, RevolverRecoil.Profile profile, float roll, float inward) {
        if (gap <= 0.0F) return;
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        pose.translate((8.45F - 8.0F) / 16.0F, RevolverReloadMotion.DRUM_Y, 0.0F);
        float intensity = Mth.clamp(gap, 0.0F, 1.4F);
        float size = (0.14F + 0.09F * intensity) * (1.0F - 0.35F * inward);
        int alpha = Mth.clamp(Mth.ceil(220.0F * Mth.sqrt(Math.min(1.0F, intensity))), 0, 255);
        int r = profile.r(), g = profile.g(), b = profile.b();
        var vertices = event.getMultiBufferSource().getBuffer(RenderType.entityTranslucentEmissive(FLASH));
        // Two thin lateral flame fans shooting left (+Z) and right (-Z) out of the forcing-cone seam.
        for (float dir : new float[]{-1.0F, 1.0F}) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(dir * 90.0F));
            pose.mulPose(Axis.XP.rotationDegrees(roll * 0.5F));
            side(vertices, pose.last(), size * 0.52F, alpha, r, g, b);
            pose.mulPose(Axis.XP.rotationDegrees(90.0F));
            side(vertices, pose.last(), size * 0.44F, Mth.ceil(alpha * 0.72F), r, g, b);
            pose.popPose();
        }
        pose.popPose();
    }

    private static void front(VertexConsumer vertices, PoseStack.Pose pose, float size, float x,
                              int alpha, int r, int g, int b) {
        put(vertices, pose, x, -size, -size, 0.0F, 1.0F, alpha, r, g, b, 1.0F, 0.0F);
        put(vertices, pose, x, -size, size, 1.0F, 1.0F, alpha, r, g, b, 1.0F, 0.0F);
        put(vertices, pose, x, size, size, 1.0F, 0.0F, alpha, r, g, b, 1.0F, 0.0F);
        put(vertices, pose, x, size, -size, 0.0F, 0.0F, alpha, r, g, b, 1.0F, 0.0F);
    }

    private static void side(VertexConsumer vertices, PoseStack.Pose pose, float size,
                             int alpha, int r, int g, int b) {
        put(vertices, pose, 0.0F, -size, 0.0F, 0.0F, 1.0F, alpha, r, g, b, 0.0F, 1.0F);
        put(vertices, pose, size * 2.4F, -size, 0.0F, 1.0F, 1.0F, alpha, r, g, b, 0.0F, 1.0F);
        put(vertices, pose, size * 2.4F, size, 0.0F, 1.0F, 0.0F, alpha, r, g, b, 0.0F, 1.0F);
        put(vertices, pose, 0.0F, size, 0.0F, 0.0F, 0.0F, alpha, r, g, b, 0.0F, 1.0F);
    }

    private static void put(VertexConsumer vertices, PoseStack.Pose pose, float x, float y, float z, float u, float v,
                            int alpha, int r, int g, int b, float nx, float nz) {
        vertices.vertex(pose.pose(), x, y, z).color(r, g, b, alpha).uv(u, v)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(pose.normal(), nx, 0.0F, nz).endVertex();
    }

    private RevolverHandEffects() {}
}
