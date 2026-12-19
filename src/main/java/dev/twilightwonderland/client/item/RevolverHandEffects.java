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
    private static final ResourceLocation SHOCKWAVE = ResourceLocation.fromNamespaceAndPath(TwilightWonderland.MOD_ID,
            "textures/effects/revolver_shockwave.png");
    private static final ResourceLocation SMOKE_WISP = ResourceLocation.fromNamespaceAndPath(TwilightWonderland.MOD_ID,
            "textures/effects/revolver_smoke_wisp.png");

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
        render(sample, parts, player, event, support, spareEmpty,
                FirearmPose.draw(player, event.getHand(), sample.stack(), event.getPartialTick()),
                GunAttachmentClient.selfPose(player, event.getHand(), event.getPartialTick()), false);
    }

    static void render(FirearmPose.HandFrame sample, Parts parts, LocalPlayer player, RenderHandEvent event,
                       boolean support, boolean spareEmpty, RevolverDraw.Offset draw, float inward, boolean table) {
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
        // Subliminal inward temptation drift when holding the revolver idle at Low SEN / heavy hallucinations
        if (inward < 0.01F && !frame.using() && event.getSwingProgress() <= 0.001F
                && dev.twilightwonderland.config.WonderlandClientConfig.hallucinationMotionScale() > 0.01F) {
            float sev = dev.twilightwonderland.client.hallucination.ClientHallucinationState.effectiveSeverity();
            if (sev >= 0.30F && dev.twilightwonderland.combat.revolver.RevolverItem.chambers(stack) > 0) {
                float motion = dev.twilightwonderland.config.WonderlandClientConfig.hallucinationMotionScale();
                float wave = 0.5F + 0.5F * Mth.sin((player.tickCount + event.getPartialTick()) * 0.042F);
                inward = Mth.clamp(wave * (sev - 0.22F) * 0.065F * motion, 0.0F, 0.045F);
            }
        }
        var rig = new RevolverViewRig(frame, side, fit, draw, sample.recoil(), sample.drum(),
                melee, sample.locomotion(), time, inward);

        float flashPower = Math.max(sample.recoil().flash(), sample.recoil().gapFlash());
        int lit = flashLight(event.getPackedLight(), flashPower);

        pose.pushPose();
        try {
            transform(pose, rig.body);
            draw(renderer, stack, event, parts.body, lit);
            drawPivoted(renderer, stack, event, parts.hammer,
                    RevolverMechanism.HAMMER_PIVOT_X, RevolverMechanism.HAMMER_PIVOT_Y, sample.mechanism().hammerDegrees(), lit);
            drawPivoted(renderer, stack, event, parts.trigger,
                    RevolverMechanism.TRIGGER_PIVOT_X, RevolverMechanism.TRIGGER_PIVOT_Y, sample.mechanism().triggerDegrees(), lit);
            if (frame.open() > 0.001F) drawYoke(renderer, stack, event, parts.yoke, frame.open(), lit);
            float shotRoll = FirearmItem.shotSequence(stack) * 67.0F;
            flash(event, sample.recoil().flash(), sample.recoil().profile(), shotRoll, inward);
            portFlash(event, sample.recoil().flash(), sample.recoil().profile(), shotRoll, inward);
            gapFlash(event, sample.recoil().gapFlash(), sample.recoil().profile(), shotRoll, inward);
            float smokeAge = FirearmItem.shotAge(stack, player.level().getGameTime(), event.getPartialTick());
            if (!frame.using() && smokeAge >= 1.2F && smokeAge < 34.0F) {
                barrelSmoke(event, smokeAge, time, inward, event.getPackedLight());
            }
        } finally {
            pose.popPose();
        }
        pose.pushPose();
        try {
            transform(pose, rig.cylinder);
            draw(renderer, stack, event, parts.cylinder, lit);
            for (int slot = 0; slot < RevolverItem.CAPACITY; slot++) {
                Cartridge type = frame.seatedType(slot, sample.chambers().chamber(slot), sample.loading());
                var p = sample.drum().socket(slot, frame.first());
                if (type != null) {
                    pose.pushPose();
                    pose.translate(p.x(), p.y(), p.z());
                    if (table) drawTableRound(event, type);
                    else drawRound(renderer, event, parts, type, lit);
                    pose.popPose();
                } else if (slot != frame.carriedSlot()) {
                    // Show spent brass casings sliding flush out of empty chambers, then spilling down under view-space gravity.
                    var eject = RevolverMechanism.spentCasing(frame.using(), sample.opening(), frame.press(), slot);
                    if (eject.visible() && eject.viewDropY() == 0.0F) {
                        pose.pushPose();
                        pose.translate(p.x() + eject.slideX(), p.y(), p.z());
                        drawRound(renderer, event, parts, Cartridge.BLANK, lit);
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
                    drawRound(renderer, event, parts, Cartridge.BLANK, lit);
                } finally {
                    pose.popPose();
                }
            }
        }
        pose.pushPose();
        try {
            transform(pose, rig.carrier);
            pose.translate(-RevolverReloadMotion.ROD_TRAVEL * frame.press(), 0, 0);
            draw(renderer, stack, event, parts.rod, lit);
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
                    if (table) drawTableRound(event, sample.loading());
                    else drawRound(renderer, event, parts, sample.loading(), lit);
                } finally {
                    pose.popPose();
                }
            }
        }
        float drawCatch = (1.0F - draw.brace()) * 14.0F * Mth.sin(Mth.PI * draw.brace());
        float firingTwist = frame.pose().grip() + sample.recoil().wrist()
                + sample.locomotion().wrist() + melee.wrist() + drawCatch;
        var grip = rig.grip();
        if (table && draw.brace() > 0 && !frame.using()) {
            float brace = draw.brace();
            grip.add(.014F * side * brace, -.038F * brace, 0);
            target.add(-.045F * side * brace, -.058F * brace, -.04F * brace);
        }
        wrist(event, player, sample.arm(), grip, fit, firingTwist, false, 0.0F, lit);
        if (support && (spareEmpty || gesture.presence() > 0.001F)) {
            float supportTwist = gesture.wristRoll() + sample.recoil().wrist() * 0.35F * (1.0F - gesture.presence());
            wrist(event, player, sample.arm().getOpposite(), target, fit, supportTwist, true, gesture.presence(), lit);
        }
    }

    private static void wrist(RenderHandEvent event, LocalPlayer player, HumanoidArm arm, Vector3f palm,
                              float fit, float twist, boolean support, float reach, int light) {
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
            FirstPersonItemRenderer.wrist(pose, event.getMultiBufferSource(), light, player, arm);
        } finally {
            pose.popPose();
        }
    }

    private static int flashLight(int worldLight, float flash) {
        if (flash <= 0.02F) return worldLight;
        float t = Mth.clamp(flash * 0.92F, 0.0F, 1.0F);
        int block = Math.round(Mth.lerp(t, LightTexture.block(worldLight), 15.0F));
        int sky = Math.round(Mth.lerp(t, LightTexture.sky(worldLight), 15.0F));
        return LightTexture.pack(block, sky);
    }

    private static void transform(PoseStack pose, Matrix4f transform) {
        pose.mulPoseMatrix(transform);
        pose.last().normal().mul(transform.normal(new Matrix3f()));
    }

    private static void drawPivoted(ItemRenderer renderer, ItemStack stack, RenderHandEvent event, BakedModel model,
                                    float pivotX, float pivotY, float degrees, int light) {
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        try {
            if (Math.abs(degrees) > 0.01F) {
                pose.translate(pivotX, pivotY, 0.0F);
                pose.mulPose(Axis.ZP.rotationDegrees(degrees));
                pose.translate(-pivotX, -pivotY, 0.0F);
            }
            draw(renderer, stack, event, model, light);
        } finally {
            pose.popPose();
        }
    }

    private static void drawYoke(ItemRenderer renderer, ItemStack stack, RenderHandEvent event, BakedModel yoke,
                                 float open, int light) {
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        float pivotY = (8.21F - 8.0F) / 16.0F;
        float pivotZ = (7.24F - 8.0F) / 16.0F;
        pose.translate(0.0F, pivotY, pivotZ);
        pose.mulPose(Axis.XP.rotationDegrees(90.0F * (1.0F - open)));
        pose.translate(0.0F, -pivotY, -pivotZ);
        draw(renderer, stack, event, yoke, light);
        pose.popPose();
    }

    private static void draw(ItemRenderer renderer, ItemStack stack, RenderHandEvent event, BakedModel model, int light) {
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        try {
            // These mesh parts and the round use the block atlas. The left view reverses triangle winding.
            pose.translate(-0.5F, -0.5F, -0.5F);
            var vertices = ItemRenderer.getFoilBufferDirect(event.getMultiBufferSource(),
                    RenderType.entityCutoutNoCull(TextureAtlas.LOCATION_BLOCKS), true, stack.hasFoil());
            renderer.renderModelLists(model, stack, light, OverlayTexture.NO_OVERLAY, pose, vertices);
        } finally {
            pose.popPose();
        }
    }

    // The rim is the only part visible down a loaded well. Tint the baked prop, never the inventory item.
    private static void drawTableRound(RenderHandEvent event, Cartridge type) {
        var model = Minecraft.getInstance().getModelManager().getModel(RevolverModels.round(type));
        var pose = event.getPoseStack();
        boolean live = type != Cartridge.BLANK;
        pose.pushPose();
        try {
            pose.translate(-.012F, 0, 0);
            pose.scale(1, 1.28F, 1.28F);
            pose.translate(-.5F, -.5F, -.5F);
            var vertices = event.getMultiBufferSource().getBuffer(RenderType.entityCutoutNoCull(TextureAtlas.LOCATION_BLOCKS));
            for (var quad : model.getQuads(null, null, net.minecraft.util.RandomSource.create(42))) {
                vertices.putBulkData(pose.last(), quad, 1, live ? .16F : .96F, live ? .27F : .79F, 1,
                        LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, true);
            }
        } finally {
            pose.popPose();
        }
    }

    private static void drawRound(ItemRenderer renderer, RenderHandEvent event, Parts parts, Cartridge type, int light) {
        var models = Minecraft.getInstance().getModelManager();
        BakedModel model = type == Cartridge.STANDARD ? parts.round : models.getModel(RevolverModels.round(type));
        draw(renderer, RevolverModels.icon(type), event, model == models.getMissingModel() ? parts.round : model, light);
    }

    /** Additive incandescent muzzle plasma star + forward lance + expanding supersonic shockwave ring. */
    private static void flash(RenderHandEvent event, float flash, RevolverRecoil.Profile profile, float roll, float inward) {
        if (flash <= 0.0F) return;
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        pose.translate((17.75F - 8.0F) / 16.0F, (9.665F - 8.0F) / 16.0F, 0.0F);
        float intensity = Mth.clamp(flash, 0.0F, 1.35F);
        float norm = Mth.clamp(intensity, 0.0F, 1.0F);
        float size = Mth.lerp(1.0F - norm, 0.42F, 0.28F)
                * (0.90F + 0.18F * profile.flash()) * (1.0F - 0.55F * inward);
        // Scale RGB cleanly for additive RenderType.eyes so brightness fades smoothly to zero without murky brown fringe.
        float glow = Mth.sqrt(norm);
        int r = Mth.clamp(Math.round(profile.r() * glow), 0, 255);
        int g = Mth.clamp(Math.round(profile.g() * glow), 0, 255);
        int b = Mth.clamp(Math.round(profile.b() * glow), 0, 255);
        var vertices = event.getMultiBufferSource().getBuffer(RenderType.eyes(FLASH));
        for (int i = 0; i < 3; i++) {
            pose.pushPose();
            pose.mulPose(Axis.XP.rotationDegrees(roll + i * 60.0F));
            front(vertices, pose.last(), size, size * 0.34F, 255, r, g, b);
            pose.popPose();
        }
        // Elongated high-pressure forward muzzle spear
        for (int i = 0; i < 2; i++) {
            pose.pushPose();
            pose.mulPose(Axis.XP.rotationDegrees(roll + i * 90.0F));
            side(vertices, pose.last(), size * 0.78F, 2.75F, 255, r, g, b);
            pose.popPose();
        }

        // Expanding radial supersonic muzzle shockwave ring
        float expand = 1.0F - norm;
        float ringSize = size * Mth.lerp(expand, 0.85F, 2.35F);
        float ringGlow = norm * 0.78F;
        if (ringGlow > 0.04F) {
            var ringBuf = event.getMultiBufferSource().getBuffer(RenderType.eyes(SHOCKWAVE));
            int rr = Mth.clamp(Math.round(profile.r() * ringGlow), 0, 255);
            int rg = Mth.clamp(Math.round(profile.g() * ringGlow), 0, 255);
            int rb = Mth.clamp(Math.round(profile.b() * ringGlow), 0, 255);
            pose.pushPose();
            pose.mulPose(Axis.XP.rotationDegrees(-roll * 0.6F));
            front(ringBuf, pose.last(), ringSize, size * Mth.lerp(expand, 0.14F, 0.42F), 255, rr, rg, rb);
            pose.popPose();
        }
        pose.popPose();
    }

    /** Twin V-shaped compensator flame plumes blasting up out of the ported top barrel rib. */
    private static void portFlash(RenderHandEvent event, float flash, RevolverRecoil.Profile profile, float roll, float inward) {
        if (flash <= 0.08F) return;
        PoseStack pose = event.getPoseStack();
        float intensity = Mth.clamp(flash, 0.0F, 1.35F);
        float glow = Mth.sqrt(Mth.clamp(intensity, 0.0F, 1.0F)) * 0.92F;
        float size = (0.13F + 0.08F * intensity) * (1.0F - 0.50F * inward);
        int r = Mth.clamp(Math.round(profile.r() * glow), 0, 255);
        int g = Mth.clamp(Math.round(profile.g() * glow), 0, 255);
        int b = Mth.clamp(Math.round(profile.b() * glow), 0, 255);
        var vertices = event.getMultiBufferSource().getBuffer(RenderType.eyes(FLASH));
        // Two ported vents along the heavy top rib (body.json x = 15.6 and 13.7, y = 12.15)
        float[] portX = {(15.6F - 8.0F) / 16.0F, (13.7F - 8.0F) / 16.0F};
        float portY = (12.05F - 8.0F) / 16.0F;
        for (int p = 0; p < portX.length; p++) {
            float portScale = p == 0 ? 1.0F : 0.78F;
            for (float dir : new float[]{-1.0F, 1.0F}) {
                pose.pushPose();
                pose.translate(portX[p], portY, dir * 0.03F);
                // Angle forward-upward in a crisp compensator V-pattern
                pose.mulPose(Axis.ZP.rotationDegrees(72.0F));
                pose.mulPose(Axis.YP.rotationDegrees(dir * 32.0F));
                pose.mulPose(Axis.XP.rotationDegrees(roll * 0.35F));
                side(vertices, pose.last(), size * 0.42F * portScale, 2.6F, 255, r, g, b);
                pose.mulPose(Axis.XP.rotationDegrees(90.0F));
                side(vertices, pose.last(), size * 0.36F * portScale, 2.4F, 255, r, g, b);
                pose.popPose();
            }
        }
    }

    /** Crisp sideways gas burst escaping the cylinder-to-barrel gap — signature of a heavy-caliber revolver. */
    private static void gapFlash(RenderHandEvent event, float gap, RevolverRecoil.Profile profile, float roll, float inward) {
        if (gap <= 0.0F) return;
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        pose.translate((8.45F - 8.0F) / 16.0F, RevolverReloadMotion.DRUM_Y, 0.0F);
        float intensity = Mth.clamp(gap, 0.0F, 1.4F);
        float size = (0.16F + 0.10F * intensity) * (1.0F - 0.35F * inward);
        float glow = Mth.sqrt(Mth.clamp(intensity, 0.0F, 1.0F)) * 0.90F;
        int r = Mth.clamp(Math.round(profile.r() * glow), 0, 255);
        int g = Mth.clamp(Math.round(profile.g() * glow), 0, 255);
        int b = Mth.clamp(Math.round(profile.b() * glow), 0, 255);
        var vertices = event.getMultiBufferSource().getBuffer(RenderType.eyes(FLASH));
        // Two thin lateral flame fans shooting left (+Z) and right (-Z) out of the forcing-cone seam.
        for (float dir : new float[]{-1.0F, 1.0F}) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(dir * 90.0F));
            pose.mulPose(Axis.XP.rotationDegrees(roll * 0.5F));
            side(vertices, pose.last(), size * 0.56F, 2.6F, 255, r, g, b);
            pose.mulPose(Axis.XP.rotationDegrees(90.0F));
            side(vertices, pose.last(), size * 0.46F, 2.3F, 255, r, g, b);
            pose.popPose();
        }
        pose.popPose();
    }

    /** Delicate translucent cordite smoke ribbons curling lazily from the hot muzzle crown and cylinder gap. */
    private static void barrelSmoke(RenderHandEvent event, float age, float time, float inward, int packedLight) {
        if (inward > 0.35F) return;
        float t = (age - 1.2F) / 32.8F;
        if (t <= 0.0F || t >= 1.0F) return;
        float fadeIn = Mth.clamp(t / 0.14F, 0.0F, 1.0F);
        float fadeOut = (1.0F - t) * (1.0F - t);
        float baseAlpha = fadeIn * fadeOut * (1.0F - inward * 2.0F);
        if (baseAlpha <= 0.015F) return;

        PoseStack pose = event.getPoseStack();
        var vertices = event.getMultiBufferSource().getBuffer(RenderType.entityTranslucent(SMOKE_WISP));
        float rise = t * 0.24F;
        float sway = Mth.sin(time * 0.22F + age * 0.18F) * 0.032F * t;

        // Primary muzzle crown wisp (two crossed soft vertical ribbons so it has volume without blockiness)
        pose.pushPose();
        pose.translate((17.35F - 8.0F) / 16.0F, (10.35F - 8.0F) / 16.0F + rise * 0.45F, sway);
        float w = 0.095F + t * 0.12F;
        float h = 0.22F + t * 0.28F;
        int alpha = Mth.clamp(Math.round(baseAlpha * 115.0F), 0, 255);
        for (float yaw : new float[]{0.0F, 90.0F}) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(yaw));
            smokeRibbon(vertices, pose.last(), w, h, alpha, packedLight);
            pose.popPose();
        }
        pose.popPose();

        // Subtle secondary wisp escaping the forcing-cone gap
        int gapAlpha = Mth.clamp(Math.round(baseAlpha * 70.0F), 0, 255);
        if (gapAlpha > 4) {
            pose.pushPose();
            pose.translate((8.55F - 8.0F) / 16.0F, (11.2F - 8.0F) / 16.0F + rise * 0.30F, -sway * 0.7F);
            pose.mulPose(Axis.YP.rotationDegrees(25.0F));
            smokeRibbon(vertices, pose.last(), w * 0.72F, h * 0.65F, gapAlpha, packedLight);
            pose.popPose();
        }
    }

    private static void smokeRibbon(VertexConsumer vertices, PoseStack.Pose pose, float halfW, float height,
                                    int alpha, int light) {
        putLit(vertices, pose, -halfW, 0.0F, 0.0F, 0.0F, 1.0F, alpha, 218, 224, 232, light, 0.0F, 1.0F);
        putLit(vertices, pose, halfW, 0.0F, 0.0F, 1.0F, 1.0F, alpha, 218, 224, 232, light, 0.0F, 1.0F);
        putLit(vertices, pose, halfW, height, 0.0F, 1.0F, 0.0F, alpha, 218, 224, 232, light, 0.0F, 1.0F);
        putLit(vertices, pose, -halfW, height, 0.0F, 0.0F, 0.0F, alpha, 218, 224, 232, light, 0.0F, 1.0F);

        putLit(vertices, pose, -halfW, height, 0.0F, 0.0F, 0.0F, alpha, 218, 224, 232, light, 0.0F, -1.0F);
        putLit(vertices, pose, halfW, height, 0.0F, 1.0F, 0.0F, alpha, 218, 224, 232, light, 0.0F, -1.0F);
        putLit(vertices, pose, halfW, 0.0F, 0.0F, 1.0F, 1.0F, alpha, 218, 224, 232, light, 0.0F, -1.0F);
        putLit(vertices, pose, -halfW, 0.0F, 0.0F, 0.0F, 1.0F, alpha, 218, 224, 232, light, 0.0F, -1.0F);
    }

    private static void putLit(VertexConsumer vertices, PoseStack.Pose pose, float x, float y, float z, float u, float v,
                               int alpha, int r, int g, int b, int light, float nx, float nz) {
        vertices.vertex(pose.pose(), x, y, z).color(r, g, b, alpha).uv(u, v)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(pose.normal(), nx, 0.0F, nz).endVertex();
    }

    private static void front(VertexConsumer vertices, PoseStack.Pose pose, float size, float x,
                              int alpha, int r, int g, int b) {
        // Double-sided quad so additive RenderType.eyes stays visible on both right and mirrored left hands.
        put(vertices, pose, x, -size, -size, 0.0F, 1.0F, alpha, r, g, b, 1.0F, 0.0F);
        put(vertices, pose, x, -size, size, 1.0F, 1.0F, alpha, r, g, b, 1.0F, 0.0F);
        put(vertices, pose, x, size, size, 1.0F, 0.0F, alpha, r, g, b, 1.0F, 0.0F);
        put(vertices, pose, x, size, -size, 0.0F, 0.0F, alpha, r, g, b, 1.0F, 0.0F);

        put(vertices, pose, x, size, -size, 0.0F, 0.0F, alpha, r, g, b, -1.0F, 0.0F);
        put(vertices, pose, x, size, size, 1.0F, 0.0F, alpha, r, g, b, -1.0F, 0.0F);
        put(vertices, pose, x, -size, size, 1.0F, 1.0F, alpha, r, g, b, -1.0F, 0.0F);
        put(vertices, pose, x, -size, -size, 0.0F, 1.0F, alpha, r, g, b, -1.0F, 0.0F);
    }

    private static void side(VertexConsumer vertices, PoseStack.Pose pose, float size, float lengthFactor,
                             int alpha, int r, int g, int b) {
        float len = size * lengthFactor;
        put(vertices, pose, 0.0F, -size, 0.0F, 0.0F, 1.0F, alpha, r, g, b, 0.0F, 1.0F);
        put(vertices, pose, len, -size, 0.0F, 1.0F, 1.0F, alpha, r, g, b, 0.0F, 1.0F);
        put(vertices, pose, len, size, 0.0F, 1.0F, 0.0F, alpha, r, g, b, 0.0F, 1.0F);
        put(vertices, pose, 0.0F, size, 0.0F, 0.0F, 0.0F, alpha, r, g, b, 0.0F, 1.0F);

        put(vertices, pose, 0.0F, size, 0.0F, 0.0F, 0.0F, alpha, r, g, b, 0.0F, -1.0F);
        put(vertices, pose, len, size, 0.0F, 1.0F, 0.0F, alpha, r, g, b, 0.0F, -1.0F);
        put(vertices, pose, len, -size, 0.0F, 1.0F, 1.0F, alpha, r, g, b, 0.0F, -1.0F);
        put(vertices, pose, 0.0F, -size, 0.0F, 0.0F, 1.0F, alpha, r, g, b, 0.0F, -1.0F);
    }

    private static void put(VertexConsumer vertices, PoseStack.Pose pose, float x, float y, float z, float u, float v,
                            int alpha, int r, int g, int b, float nx, float nz) {
        vertices.vertex(pose.pose(), x, y, z).color(r, g, b, alpha).uv(u, v)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(pose.normal(), nx, 0.0F, nz).endVertex();
    }

    private RevolverHandEffects() {}
}
