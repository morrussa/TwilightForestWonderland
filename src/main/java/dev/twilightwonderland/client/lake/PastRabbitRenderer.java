package dev.twilightwonderland.client.lake;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.client.audio.WonderlandAudioDirector;
import dev.twilightwonderland.client.firstperson.BondSceneRig;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.lake.PastRabbitEntity;
import dev.twilightwonderland.lake.PastRabbitLogic;
import dev.twilightwonderland.sen.ClientSen;
import dev.twilightwonderland.sound.WonderlandSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Client renderer for the mute Past Rabbit ("海兔子 / 过去兔", 23:59):
 * - Strictly renders only for her bound viewer (multiplayer-private).
 * - Matches Time Rabbit's exact 0.76F rig scale so their shared silhouette creates uncanny dread.
 * - Drives a slow, hysteresis-protected over-the-shoulder look-back across Waist + Body + Head
 *   (up to ~146 deg total) so she cleanly turns to look back at a player standing behind her with
 *   zero midline snap-flips, and shifts smoothly into a fearful side-glance when startled/recoiling.
 * - Quietly switches to {@code sea_bunny_peeled.png} after 3 uninterrupted seconds of close low-SEN
 *   face-to-face gaze (faded blush, salt-glazed irises, delicate throat suture, 23:59 dial).
 */
public final class PastRabbitRenderer extends GeoEntityRenderer<PastRabbitEntity> {
    private static final ResourceLocation MODEL =
            new ResourceLocation(TwilightWonderland.MOD_ID, "geo/sea_bunny.geo.json");
    private static final ResourceLocation TEXTURE_NORMAL =
            new ResourceLocation(TwilightWonderland.MOD_ID, "textures/entity/sea_bunny.png");
    private static final ResourceLocation TEXTURE_PEELED =
            new ResourceLocation(TwilightWonderland.MOD_ID, "textures/entity/sea_bunny_peeled.png");
    private static final ResourceLocation ANIMATION =
            new ResourceLocation(TwilightWonderland.MOD_ID, "animations/sea_bunny.animation.json");

    private static final String[] LOOK_BONES = {"Waist", "Body", "Head"};
    private static final Map<PastRabbitEntity, ClientDreadState> VIEW_STATES = new WeakHashMap<>();

    private static final class ClientDreadState {
        long lastFrameNanos;
        int lastTick = -1;
        int gazeTicks;
        int preferredTurnSide = 1;
        float renderYaw;
        float waistYawDeg;
        float bodyYawDeg;
        float headYawDeg;
        float headPitchDeg;
        float recoilShiftX;
        float recoilShiftZ;
        boolean peeled;
        boolean vacuumTriggered;
    }

    public PastRabbitRenderer(EntityRendererProvider.Context context) {
        super(context, new GeoModel<>() {
            @Override
            public ResourceLocation getModelResource(PastRabbitEntity entity) {
                return MODEL;
            }

            @Override
            public ResourceLocation getTextureResource(PastRabbitEntity entity) {
                return entity.clientPeeled() || PastRabbitEmbraceCinematicClient.INSTANCE.revealsSeam(entity)
                        ? TEXTURE_PEELED : TEXTURE_NORMAL;
            }

            @Override
            public ResourceLocation getAnimationResource(PastRabbitEntity entity) {
                return ANIMATION;
            }

            @Override
            public void setCustomAnimations(PastRabbitEntity entity, long instanceId,
                                            AnimationState<PastRabbitEntity> state) {
                LocalPlayer viewer = Minecraft.getInstance().player;
                if (viewer == null || !entity.belongsTo(viewer)) return;
                // Pinned / corpse / dissolving poses are authored whole-body inside the animation or
                // handled by the corpse despawn. Never layer the living look-back twist on top.
                int poseNow = entity.poseState();
                if (entity.inBondScene() || poseNow == PastRabbitEntity.POSE_STRANGLED || poseNow == PastRabbitEntity.POSE_SLAIN_CORPSE
                        || entity.isCorpse() || entity.dissolving()) {
                    return;
                }

                ClientDreadState ds = VIEW_STATES.get(entity);
                if (ds == null) return;

                // Apply smooth, additive underwater twist across Waist + Body + Head (zero 1-frame snaps)
                if (Math.abs(ds.waistYawDeg) > 0.01F) {
                    getBone("Waist").ifPresent(waist ->
                            waist.setRotY(waist.getRotY() - ds.waistYawDeg * Mth.DEG_TO_RAD));
                }
                if (Math.abs(ds.bodyYawDeg) > 0.01F) {
                    getBone("Body").ifPresent(body ->
                            body.setRotY(body.getRotY() - ds.bodyYawDeg * Mth.DEG_TO_RAD));
                }
                if (Math.abs(ds.headYawDeg) > 0.01F || Math.abs(ds.headPitchDeg) > 0.01F) {
                    getBone("Head").ifPresent(head -> {
                        head.setRotY(head.getRotY() - ds.headYawDeg * Mth.DEG_TO_RAD);
                        head.setRotX(head.getRotX() - ds.headPitchDeg * Mth.DEG_TO_RAD);
                    });
                }
            }
        });
        shadowRadius = 0.28F;
    }

    @Override
    protected void applyRotations(PastRabbitEntity entity, PoseStack stack, float age, float yaw, float pt) {
        // GeoEntityRenderer derives yaw from yBodyRot internally, not the yaw argument to render().
        var ds = VIEW_STATES.get(entity);
        super.applyRotations(entity, stack, age, ds == null ? entity.anchorYaw() : ds.renderYaw, pt);
    }

    @Override
    public boolean shouldRender(PastRabbitEntity entity, Frustum frustum, double x, double y, double z) {
        LocalPlayer viewer = Minecraft.getInstance().player;
        return viewer != null && entity.belongsTo(viewer) && super.shouldRender(entity, frustum, x, y, z);
    }

    @Override
    public void render(PastRabbitEntity entity, float yaw, float partialTick, PoseStack pose,
                       MultiBufferSource buffers, int light) {
        LocalPlayer viewer = Minecraft.getInstance().player;
        if (viewer == null || !entity.belongsTo(viewer)) return;

        ClientDreadState ds = updateClientDreadState(entity, viewer);

        float dissolve = entity.dissolving()
                ? Mth.clamp((entity.dissolveTicks() + partialTick) / PastRabbitEntity.DISSOLVE_DURATION_TICKS, 0.0F, 1.0F)
                : 0.0F;
        shadowRadius = 0.28F * (1.0F - dissolve);

        pose.pushPose();
        if (Math.abs(ds.recoilShiftX) > 1.0E-4F || Math.abs(ds.recoilShiftZ) > 1.0E-4F) {
            pose.translate(ds.recoilShiftX, 0.0D, ds.recoilShiftZ);
        }
        pose.scale(BondSceneRig.SCALE, BondSceneRig.SCALE, BondSceneRig.SCALE);
        if (dissolve > 0.0F) {
            float scale = Math.max(0.02F, 1.0F - dissolve * dissolve * 0.65F);
            pose.translate(0.0D, -dissolve * 0.20D, 0.0D);
            pose.scale(scale, scale, scale);
        }
        if (dissolve < 0.94F) {
            // GeoBones are persistent long-lived objects. Adding the look-back offset on top of
            // bone.getRotY() without undoing it makes the offset accumulate every rendered frame
            // (the 360° "spinning head" bug while she cowers). Snapshot the clean animation pose,
            // apply the additive twist for this frame only, then restore it.
            float[] clean = new float[9];
            int idx = 0;
            for (String boneName : LOOK_BONES) {
                GeoBone bone = getGeoModel().getBone(boneName).orElse(null);
                if (bone != null) {
                    clean[idx++] = bone.getRotX();
                    clean[idx++] = bone.getRotY();
                    clean[idx++] = bone.getRotZ();
                } else {
                    idx += 3;
                }
            }
            int poseNowWarm = entity.poseState();
            boolean warmSkin = poseNowWarm == PastRabbitEntity.POSE_STRANGLED
                    || poseNowWarm == PastRabbitEntity.POSE_SLAIN_CORPSE || entity.isCorpse();
            if (warmSkin) {
                float anchor = entity.anchorYaw();
                entity.setYRot(anchor);
                entity.yRotO = anchor;
                entity.yBodyRot = anchor;
                entity.yBodyRotO = anchor;
                entity.yHeadRot = anchor;
                entity.yHeadRotO = anchor;
                float flush = poseNowWarm == PastRabbitEntity.POSE_STRANGLED
                        ? PastRabbitStrangleCinematicClient.currentBlushWarmth()
                        : 0.0F;
                if (flush > 0.01F) {
                    // Warm suffocation flush while her pulse still lingers, fading to pale porcelain on death
                    RenderSystem.setShaderColor(
                            1.0F + flush * 0.11F,
                            1.0F - flush * 0.11F,
                            1.0F - flush * 0.08F,
                            1.0F);
                } else {
                    RenderSystem.setShaderColor(0.96F, 0.98F, 1.02F, 1.0F);
                }
            }
            try {
                super.render(entity, entity.anchorYaw(), partialTick, pose, buffers, light);
                var scene = PastRabbitEmbraceCinematicClient.INSTANCE;
                if (scene.owns(entity)) {
                    var hand = getGeoModel().getBone("LeftHandLocator").orElse(null);
                    var collar = getGeoModel().getBone("Ruffled_Collar").orElse(null);
                    if (hand != null && collar != null) {
                        pose.pushPose();
                        try {
                            float inverse = 1 / BondSceneRig.SCALE;
                            pose.scale(inverse, inverse, inverse);
                            pose.mulPose(Axis.YP.rotationDegrees(-ds.renderYaw));
                            scene.renderGesture(pose, buffers, light, partialTick,
                                    BondSceneRig.point(hand, 0, 0), BondSceneRig.point(collar, 0, -0.65F));
                        } finally {
                            pose.popPose();
                        }
                    }
                }
            } finally {
                if (warmSkin) {
                    RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
                }
                int restore = 0;
                for (String boneName : LOOK_BONES) {
                    GeoBone bone = getGeoModel().getBone(boneName).orElse(null);
                    if (bone != null) {
                        bone.setRotX(clean[restore]);
                        bone.setRotY(clean[restore + 1]);
                        bone.setRotZ(clean[restore + 2]);
                    }
                    restore += 3;
                }
            }
        }
        pose.popPose();
    }

    private static ClientDreadState updateClientDreadState(PastRabbitEntity entity, LocalPlayer viewer) {
        ClientDreadState ds = VIEW_STATES.computeIfAbsent(entity, k -> new ClientDreadState());

        // 1. Frame-rate independent smooth angular tracking (heavy underwater inertia, zero 20Hz stepping)
        long now = System.nanoTime();
        if (ds.lastFrameNanos == 0L) ds.renderYaw = entity.anchorYaw();
        float dt = ds.lastFrameNanos == 0L ? (1.0F / 60.0F)
                : Mth.clamp((now - ds.lastFrameNanos) * 1.0E-9F, 0.0F, 0.08F);
        ds.lastFrameNanos = now;

        int pose = entity.poseState();
        boolean strangling = pose == PastRabbitEntity.POSE_STRANGLED;
        boolean lying = strangling || pose == PastRabbitEntity.POSE_SLAIN_CORPSE || entity.isCorpse();
        if (entity.inBondScene()) {
            ds.renderYaw = entity.sceneYaw();
            ds.waistYawDeg = ds.bodyYawDeg = ds.headYawDeg = ds.headPitchDeg = 0;
            ds.recoilShiftX = ds.recoilShiftZ = 0;
            // Keep the skin she had when the player reached out. No ambient peel cue during the gesture.
            return ds;
        }
        ds.renderYaw = lying ? entity.anchorYaw() : Mth.rotLerp(1 - (float) Math.exp(-1.6F * dt),
                ds.renderYaw, entity.anchorYaw());
        boolean attentive = !lying && (pose == PastRabbitEntity.POSE_SLOW_TURN || pose == PastRabbitEntity.POSE_THROAT_GESTURE);
        boolean fearful = !lying && (pose == PastRabbitEntity.POSE_RECOIL_EMBODIED || pose == PastRabbitEntity.POSE_STARTLED);

        Vec3 eye = entity.getEyePosition();
        Vec3 toViewer = viewer.getEyePosition().subtract(eye);
        double horiz = Math.sqrt(toViewer.x * toViewer.x + toViewer.z * toViewer.z);

        float relYaw = 0.0F;
        float rawPitch = 0.0F;
        if (horiz >= 1.0E-4D) {
            float desiredWorldYaw = (float) (Mth.atan2(toViewer.z, toViewer.x) * Mth.RAD_TO_DEG) - 90.0F;
            relYaw = Mth.wrapDegrees(desiredWorldYaw - ds.renderYaw);
            rawPitch = (float) (-(Mth.atan2(toViewer.y, horiz) * Mth.RAD_TO_DEG));
        }

        PastRabbitLogic.TurnTargets targets = PastRabbitLogic.computeLookBackTargets(
                relYaw, rawPitch, ds.preferredTurnSide, attentive, fearful);
        ds.preferredTurnSide = targets.turnSide();

        // Faster startled flinch response (~4.5/s), slow underwater resistance for normal look-back (~1.8/s)
        float turnRate = fearful ? 4.4F : (entity.dissolving() ? 3.2F : 1.85F);
        float alpha = 1.0F - (float) Math.exp(-turnRate * dt);
        ds.waistYawDeg = Mth.lerp(alpha, ds.waistYawDeg, targets.waistYawDeg());
        ds.bodyYawDeg = Mth.lerp(alpha, ds.bodyYawDeg, targets.bodyYawDeg());
        ds.headYawDeg = Mth.lerp(alpha, ds.headYawDeg, targets.headYawDeg());
        ds.headPitchDeg = Mth.lerp(alpha, ds.headPitchDeg, targets.headPitchDeg());

        // Subtle world-space shrink away from the viewer when startled or recoiling from White Rabbit's vessel
        float targetShiftX = 0.0F;
        float targetShiftZ = 0.0F;
        if (fearful && horiz >= 1.0E-4D) {
            float pullDist = pose == PastRabbitEntity.POSE_RECOIL_EMBODIED ? 0.16F : 0.09F;
            targetShiftX = (float) (-(toViewer.x / horiz) * pullDist);
            targetShiftZ = (float) (-(toViewer.z / horiz) * pullDist);
        }
        float shiftAlpha = 1.0F - (float) Math.exp(-5.0F * dt);
        ds.recoilShiftX = Mth.lerp(shiftAlpha, ds.recoilShiftX, targetShiftX);
        ds.recoilShiftZ = Mth.lerp(shiftAlpha, ds.recoilShiftZ, targetShiftZ);

        // Force sea_bunny_peeled.png reveal at the exact cognitive-peel beat during strangulation
        if (lying) {
            int peelTick = Math.round(PastRabbitStrangleTimeline.BEAT2_PEEL_SEC * 20.0F);
            if (strangling && (PastRabbitStrangleCinematicClient.isForcePeeled() || entity.strangleTicks() >= peelTick)) {
                ds.peeled = true;
                entity.setClientPeeled(true);
            }
            return ds;
        }

        // 2. Per-tick audio silence & Low-SEN cognitive peel checks
        if (ds.lastTick == entity.tickCount) return ds;
        ds.lastTick = entity.tickCount;

        double distSq = entity.distanceToSqr(viewer);

        // Trigger a quiet 3-second vacuum silence on first close approach (zero jumpscare)
        if (!ds.vacuumTriggered && !entity.dissolving() && distSq <= 5.0D * 5.0D) {
            ds.vacuumTriggered = true;
            WonderlandAudioDirector.triggerVacuumSilence(60);
        }

        // Sustained close Low-SEN gaze peels away the rosy fairytale overlay only while her face is visible
        int sen = ClientSen.get();
        int threshold = WonderlandConfig.SPEC.isLoaded() ? WonderlandConfig.LOW_SEN_THRESHOLD.get() : 30;
        boolean lookingCloseAtFace = false;
        if (!entity.dissolving() && distSq <= PastRabbitLogic.PEEL_MAX_DIST_SQ && sen <= threshold && horiz >= 1.0E-4D) {
            Vec3 toEntity = eye.subtract(viewer.getEyePosition()).normalize();
            double viewerLookDot = viewer.getLookAngle().normalize().dot(toEntity);
            float currentFaceYaw = ds.renderYaw + ds.waistYawDeg + ds.bodyYawDeg + ds.headYawDeg;
            Vec3 faceForward = Vec3.directionFromRotation(0.0F, currentFaceYaw);
            Vec3 toViewerHoriz = new Vec3(toViewer.x / horiz, 0.0D, toViewer.z / horiz);
            double faceDot = faceForward.dot(toViewerHoriz);
            lookingCloseAtFace = viewerLookDot >= 0.72D && faceDot >= 0.15D;
        }
        if (lookingCloseAtFace) {
            ds.gazeTicks = Math.min(PastRabbitLogic.PEEL_GAZE_TICKS + 40, ds.gazeTicks + 1);
        } else {
            ds.gazeTicks = Math.max(0, ds.gazeTicks - 2);
        }

        boolean shouldPeel = PastRabbitLogic.shouldPeelTexture(sen, threshold, ds.gazeTicks, distSq);
        if (shouldPeel && !ds.peeled) {
            ds.peeled = true;
            Minecraft mc = Minecraft.getInstance();
            if (mc.level != null && WonderlandSounds.WET_SQUELCH.isPresent()) {
                mc.getSoundManager().play(new SimpleSoundInstance(
                        WonderlandSounds.WET_SQUELCH.get(), SoundSource.AMBIENT,
                        0.24F, 0.76F, mc.level.random,
                        entity.getX(), entity.getY() + 0.75D, entity.getZ()));
            }
        } else if (!shouldPeel && sen > threshold + 10) {
            ds.peeled = false;
        }
        entity.setClientPeeled(ds.peeled);
        return ds;
    }
}
