package dev.twilightwonderland.client.messenger;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.dealer.DealerBoss;
import dev.twilightwonderland.dealer.DealerBossAction;
import dev.twilightwonderland.dealer.DealerBossCombat;
import dev.twilightwonderland.sen.ClientSen;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import software.bernie.geckolib.core.animatable.model.CoreGeoBone;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Renders {@link DealerBoss} with dual-SEN textures (grinning void vs. 115 Ward bandaged face),
 * zero-snap procedural bone blending, live aim-pitch tracking, orbiting 6-chamber brass/crimson
 * revolver halo, muzzle-anchored dual-layer telegraph beams, bare-claw slash arc ribbons,
 * and the Phase 2 Devil's Wager spinning floor roulette wheel.
 */
final class DealerBossRenderer extends GeoEntityRenderer<DealerBoss> {
    private static final ResourceLocation MODEL = id("geo/dealer_boss.geo.json");
    private static final ResourceLocation MOTION = id("animations/dealer_boss.animation.json");
    private static final ResourceLocation NORMAL = id("textures/entity/dealer.png");
    private static final ResourceLocation WARD = id("textures/entity/dealer_ward.png");
    private static final ResourceLocation WHITE = ResourceLocation.fromNamespaceAndPath("minecraft", "textures/misc/white.png");

    /** Dynamic bones smoothed across action transitions (keeps pistol/card_fan scale switches crisp). */
    private static final String[] BLEND_BONES = {
            "hips", "right_leg", "right_shin", "left_leg", "left_shin",
            "torso", "bowtie", "head", "jaw", "hat", "hat_card",
            "coat_tail_back", "coat_tail_left", "coat_tail_right",
            "right_arm", "right_forearm", "right_hand",
            "left_arm", "left_forearm", "left_hand"
    };
    private static final float BLEND_TICKS = 3.5F;
    private static final Map<DealerBoss, BlendState> BLEND_STATES = new WeakHashMap<>();

    private static final class BlendState {
        int lastSequence = Integer.MIN_VALUE;
        DealerBossAction lastAction = DealerBossAction.IDLE;
        boolean lastStrafing;
        boolean lastMoving;
        float blendStartTick = -100.0F;
        boolean hasLastPose;
        final float[] lastPose = new float[BLEND_BONES.length * 6];
        final float[] fromPose = new float[BLEND_BONES.length * 6];
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(TwilightWonderland.MOD_ID, path);
    }

    DealerBossRenderer(EntityRendererProvider.Context context) {
        super(context, new GeoModel<>() {
            @Override public ResourceLocation getModelResource(DealerBoss entity) { return MODEL; }
            @Override public ResourceLocation getAnimationResource(DealerBoss entity) { return MOTION; }
            @Override public ResourceLocation getTextureResource(DealerBoss entity) {
                return ClientSen.get() <= WonderlandConfig.LOW_SEN_THRESHOLD.get() ? WARD : NORMAL;
            }

            @Override
            public void setCustomAnimations(DealerBoss boss, long instanceId, AnimationState<DealerBoss> state) {
                float now = boss.tickCount + state.getPartialTick();
                DealerBossCombat combat = boss.combat();
                DealerBossAction act = boss.isDeadOrDying() ? DealerBossAction.DEATH : combat.action();

                // 1. Live aim-pitch tracking on gun arm & head during aiming windows so elevation shots read cleanly.
                if (combat.isAiming() && act.isAimingAction()) {
                    float pitchDeg = Mth.clamp(combat.aimPitch(), -32.0F, 32.0F);
                    getBone("right_arm").ifPresent(b -> addRotDeg(b, pitchDeg * 0.85F, 0.0F, 0.0F));
                    getBone("head").ifPresent(b -> addRotDeg(b, pitchDeg * 0.55F, 0.0F, 0.0F));
                }

                // 2. Phase 2 subtle predatory tremor on hat_card and wider grin during high tension.
                if (combat.phase() >= 2 && boss.isAlive() && act != DealerBossAction.STAGGER) {
                    float vib = Mth.sin(now * 0.95F);
                    getBone("hat_card").ifPresent(b -> addRotDeg(b, 0.0F, 0.0F, 2.2F * vib));
                }

                // 3. Zero-delay procedural pose blending across action / locomotion transitions.
                BlendState bs = BLEND_STATES.computeIfAbsent(boss, ignored -> new BlendState());
                boolean moving = state.isMoving();
                boolean strafing = combat.isStrafing();
                boolean changed = bs.lastSequence != combat.sequence()
                        || bs.lastAction != act
                        || (act == DealerBossAction.IDLE && (bs.lastStrafing != strafing || bs.lastMoving != moving));
                if (changed) {
                    if (bs.hasLastPose && act != DealerBossAction.EMERGE) {
                        System.arraycopy(bs.lastPose, 0, bs.fromPose, 0, bs.lastPose.length);
                        bs.blendStartTick = now;
                    } else {
                        bs.blendStartTick = -100.0F;
                    }
                    bs.lastSequence = combat.sequence();
                    bs.lastAction = act;
                    bs.lastStrafing = strafing;
                    bs.lastMoving = moving;
                }

                float elapsed = now - bs.blendStartTick;
                float keep = 0.0F;
                if (elapsed >= 0.0F && elapsed < BLEND_TICKS) {
                    float u = Mth.clamp(elapsed / BLEND_TICKS, 0.0F, 1.0F);
                    keep = 1.0F - (u * u * (3.0F - 2.0F * u));
                }

                for (int i = 0; i < BLEND_BONES.length; i++) {
                    final int base = i * 6;
                    final float k = keep;
                    getBone(BLEND_BONES[i]).ifPresent(bone -> {
                        if (k > 0.001F) {
                            bone.setRotX(Mth.lerp(k, bone.getRotX(), bs.fromPose[base]));
                            bone.setRotY(Mth.lerp(k, bone.getRotY(), bs.fromPose[base + 1]));
                            bone.setRotZ(Mth.lerp(k, bone.getRotZ(), bs.fromPose[base + 2]));
                            bone.setPosX(Mth.lerp(k, bone.getPosX(), bs.fromPose[base + 3]));
                            bone.setPosY(Mth.lerp(k, bone.getPosY(), bs.fromPose[base + 4]));
                            bone.setPosZ(Mth.lerp(k, bone.getPosZ(), bs.fromPose[base + 5]));
                        }
                        bs.lastPose[base] = bone.getRotX();
                        bs.lastPose[base + 1] = bone.getRotY();
                        bs.lastPose[base + 2] = bone.getRotZ();
                        bs.lastPose[base + 3] = bone.getPosX();
                        bs.lastPose[base + 4] = bone.getPosY();
                        bs.lastPose[base + 5] = bone.getPosZ();
                    });
                }
                bs.hasLastPose = true;
            }
        });
        this.shadowRadius = 0.55F;
    }

    /** Adds Bedrock-convention degrees onto a GeckoLib bone's radian Euler angles. */
    private static void addRotDeg(CoreGeoBone bone, float rxDeg, float ryDeg, float rzDeg) {
        bone.setRotX(bone.getRotX() - rxDeg * Mth.DEG_TO_RAD);
        bone.setRotY(bone.getRotY() - ryDeg * Mth.DEG_TO_RAD);
        bone.setRotZ(bone.getRotZ() + rzDeg * Mth.DEG_TO_RAD);
    }

    @Override
    public void render(DealerBoss boss, float entityYaw, float partialTick, PoseStack pose,
                       MultiBufferSource buffers, int packedLight) {
        super.render(boss, entityYaw, partialTick, pose, buffers, packedLight);
        if (!boss.isAlive()) return;
        DealerBossCombat combat = boss.combat();
        float time = boss.tickCount + partialTick;
        float bodyYaw = Mth.lerp(partialTick, boss.yBodyRotO, boss.yBodyRot);

        // 1. Orbiting 6-chamber brass/crimson halo behind shoulders (with outer roulette bezel + spent-slot tracking)
        renderChamberHalo(bodyYaw, combat, time, pose, buffers);

        // 2. Dual-layer muzzle-anchored telegraph sight beam when aiming a draw, fan, or Devil's Wager
        if (combat.isAiming()) {
            renderAimBeam(bodyYaw, combat, time, pose, buffers);
        }

        // 3. Crimson bare-claw slash arc ribbons synced to CLAW_COMBO and CLAW_LUNGE active windows
        renderClawSlashRibbons(bodyYaw, combat, partialTick, pose, buffers);

        // 4. Vulnerable reload / stagger golden-crimson punish halo cue
        if (combat.action() == DealerBossAction.RELOAD || combat.action() == DealerBossAction.STAGGER) {
            renderVulnerabilityRing(combat.action() == DealerBossAction.STAGGER, time, pose, buffers);
        }

        // 5. Phase 2 Devil's Wager rotating 6-slot crimson-gold roulette wheel on the floor
        if (combat.action() == DealerBossAction.DEVILS_WAGER && combat.wagerProgress() > 0.01F) {
            renderWagerRing(combat.wagerProgress(), time, pose, buffers);
        }
    }

    private void renderChamberHalo(float bodyYaw, DealerBossCombat combat, float time,
                                   PoseStack pose, MultiBufferSource buffers) {
        int remaining = combat.remainingChambers();
        int phase = combat.phase();
        boolean reloading = combat.action() == DealerBossAction.RELOAD;
        VertexConsumer vc = buffers.getBuffer(RenderType.entityTranslucent(WHITE));
        pose.pushPose();
        pose.translate(0.0, 1.92, 0.0);
        pose.mulPose(Axis.YP.rotationDegrees(-bodyYaw));
        pose.translate(0.0, 0.0, -0.58);

        float spin = time * (reloading ? 0.24F : (phase >= 2 ? 0.075F : 0.045F));
        float ringR = 0.54F;

        // Subtle dark-brass connecting halo ring behind the 6 chamber slots
        Matrix4f ringMat = pose.last().pose();
        Matrix3f ringNorm = pose.last().normal();
        int rimR = phase >= 2 ? 225 : 196;
        int rimG = phase >= 2 ? 68 : 154;
        int rimB = phase >= 2 ? 68 : 74;
        drawVerticalRing(vc, ringMat, ringNorm, ringR - 0.022F, ringR + 0.022F, 24, rimR, rimG, rimB, 92);

        for (int i = 0; i < 6; i++) {
            boolean loaded = i < remaining;
            float angle = spin + (float) (i * (Math.PI * 2.0 / 6.0));
            float x = Mth.cos(angle) * ringR;
            float y = Mth.sin(angle) * ringR;
            pose.pushPose();
            pose.translate(x, y, 0.01);
            pose.mulPose(Axis.ZP.rotationDegrees(time * (loaded ? 3.5F : 1.5F) + i * 60.0F));
            float pulse = loaded ? (0.92F + 0.14F * Mth.sin(time * 0.28F + i)) : 1.0F;
            float r = (loaded ? 0.088F : 0.042F) * pulse;
            int cr = loaded ? (phase >= 2 ? 255 : 246) : 92;
            int cg = loaded ? (phase >= 2 ? 116 : 204) : 24;
            int cb = loaded ? (phase >= 2 ? 68 : 112) : 40;
            int ca = loaded ? 235 : 105;
            drawDoubleSidedDiamond(pose, vc, r, cr, cg, cb, ca);
            if (loaded) {
                pose.translate(0.0, 0.0, 0.004);
                drawDoubleSidedDiamond(pose, vc, r * 0.45F, 255, 248, 224, 245);
            }
            pose.popPose();
        }
        pose.popPose();
    }

    private void renderAimBeam(float bodyYaw, DealerBossCombat combat, float time,
                               PoseStack pose, MultiBufferSource buffers) {
        boolean wager = combat.action() == DealerBossAction.DEVILS_WAGER;
        boolean fan = combat.action() == DealerBossAction.FAN_HAMMER;
        Vec3 dir = Vec3.directionFromRotation(combat.aimPitch(), combat.aimYaw()).normalize();
        Vec3 forward = Vec3.directionFromRotation(0.0F, bodyYaw);
        Vec3 right = new Vec3(-forward.z, 0.0, forward.x);

        // Anchor directly at the extended right-hand revolver muzzle position (right = (-fwd.z, 0, fwd.x) points to boss's right!)
        Vec3 origin = new Vec3(0.0, fan ? 1.38 : 1.62, 0.0)
                .add(forward.scale(1.18))
                .add(right.scale(0.32));

        float length = wager ? 22.0F : 16.0F;
        float progress = wager ? combat.wagerProgress() : 0.5F;
        boolean finalLock = wager && progress > 0.80F;
        float pulse = 0.76F + 0.24F * Mth.sin(time * (finalLock ? 1.35F : (wager ? 0.85F : 0.50F)));
        float outerW = (wager ? 0.055F : 0.028F) * (finalLock ? 1.75F : 1.0F);
        float coreW = outerW * 0.38F;

        int cr = 255;
        int cg = wager ? (finalLock ? 245 : 190) : 64;
        int cb = wager ? (finalLock ? 185 : 78) : 84;
        int ca = Mth.clamp(Math.round(pulse * (wager ? 215 : 155)), 45, 235);

        VertexConsumer vc = buffers.getBuffer(RenderType.entityTranslucent(WHITE));
        pose.pushPose();
        pose.translate(origin.x, origin.y, origin.z);
        Vec3 end = dir.scale(length);
        Vec3 perp1 = dir.cross(new Vec3(0, 1, 0));
        if (perp1.lengthSqr() < 1e-4) perp1 = new Vec3(1, 0, 0);
        perp1 = perp1.normalize();
        Vec3 perp2 = dir.cross(perp1).normalize();
        Matrix4f mat = pose.last().pose();
        Matrix3f norm = pose.last().normal();

        // Outer crimson/gold aura beam
        drawRibbon(vc, mat, norm, Vec3.ZERO, end, perp1.scale(outerW), cr, cg, cb, ca);
        drawRibbon(vc, mat, norm, Vec3.ZERO, end, perp2.scale(outerW), cr, cg, cb, ca);
        // Inner white-hot core sight line
        drawRibbon(vc, mat, norm, Vec3.ZERO, end, perp1.scale(coreW), 255, 248, 232, Math.min(255, ca + 35));
        drawRibbon(vc, mat, norm, Vec3.ZERO, end, perp2.scale(coreW), 255, 248, 232, Math.min(255, ca + 35));

        // Muzzle reticle glint at barrel tip
        float glintR = (wager ? 0.16F : 0.09F) * pulse * (finalLock ? 1.4F : 1.0F);
        pose.mulPose(Axis.YP.rotationDegrees(-combat.aimYaw()));
        pose.mulPose(Axis.XP.rotationDegrees(combat.aimPitch()));
        pose.mulPose(Axis.ZP.rotationDegrees(time * (wager ? 14.0F : 7.0F)));
        drawDoubleSidedDiamond(pose, vc, glintR, 255, wager ? 235 : 140, wager ? 150 : 145, 230);
        pose.popPose();
    }

    private void renderClawSlashRibbons(float bodyYaw, DealerBossCombat combat, float partialTick,
                                         PoseStack pose, MultiBufferSource buffers) {
        DealerBossAction act = combat.action();
        float tick = combat.actionTick() + partialTick;
        float progress = -1.0F;
        boolean heavy = false;
        float tiltDeg = 0.0F;
        boolean rightToLeft = false;

        if (act == DealerBossAction.CLAW_COMBO) {
            if (tick >= 10.0F && tick <= 16.0F) {
                progress = (tick - 10.0F) / 6.0F;
                tiltDeg = -18.0F;
                rightToLeft = true; // Left claw sweeps from boss-left (screen right) to boss-right (screen left)
            } else if (tick >= 25.0F && tick <= 32.0F) {
                progress = (tick - 25.0F) / 7.0F;
                heavy = true;
                tiltDeg = 22.0F;
                rightToLeft = false; // Heavy right claw sweeps from boss-right (screen left) to boss-left (screen right)
            }
        } else if (act == DealerBossAction.CLAW_LUNGE) {
            if (tick >= 9.0F && tick <= 16.0F) {
                progress = (tick - 9.0F) / 7.0F;
                heavy = true;
                tiltDeg = -22.0F;
                rightToLeft = true;
            }
        }
        if (progress < 0.0F || progress > 1.0F) return;

        float fade = Mth.sin(progress * Mth.PI);
        int alpha = Mth.clamp(Math.round(fade * (heavy ? 230 : 195)), 0, 240);
        if (alpha < 8) return;

        VertexConsumer vc = buffers.getBuffer(RenderType.entityTranslucent(WHITE));
        pose.pushPose();
        pose.translate(0.0, heavy ? 1.32 : 1.42, 0.0);
        pose.mulPose(Axis.YP.rotationDegrees(-bodyYaw));
        pose.mulPose(Axis.ZP.rotationDegrees(tiltDeg));
        Matrix4f mat = pose.last().pose();
        Matrix3f norm = pose.last().normal();

        float outerR = heavy ? 2.65F : 2.15F;
        float innerR = heavy ? 1.45F : 1.25F;
        float span = heavy ? 135.0F : 108.0F;
        float startDeg = rightToLeft ? (90.0F - span * 0.5F) : (90.0F + span * 0.5F);
        float sweepDir = rightToLeft ? 1.0F : -1.0F;
        int segs = 14;
        float headFrac = Mth.clamp(progress * 1.35F, 0.05F, 1.0F);
        float tailFrac = Mth.clamp(progress * 1.35F - 0.55F, 0.0F, headFrac - 0.02F);

        for (int i = 0; i < segs; i++) {
            float f0 = Mth.lerp(i / (float) segs, tailFrac, headFrac);
            float f1 = Mth.lerp((i + 1) / (float) segs, tailFrac, headFrac);
            float a0 = (startDeg + sweepDir * span * f0) * Mth.DEG_TO_RAD;
            float a1 = (startDeg + sweepDir * span * f1) * Mth.DEG_TO_RAD;
            float segAlpha = (i + 1) / (float) segs;
            int a = Mth.clamp(Math.round(alpha * segAlpha), 0, 240);

            // Outer crimson claw arc
            quadXZDoubleSided(vc, mat, norm,
                    Mth.cos(a0) * innerR, Mth.sin(a0) * innerR,
                    Mth.cos(a0) * outerR, Mth.sin(a0) * outerR,
                    Mth.cos(a1) * outerR, Mth.sin(a1) * outerR,
                    Mth.cos(a1) * innerR, Mth.sin(a1) * innerR,
                    heavy ? 245 : 215, heavy ? 42 : 28, heavy ? 62 : 48, a);

            // Razor-thin pale ivory/gold leading claw edge
            float edgeIn = outerR - 0.16F;
            quadXZDoubleSided(vc, mat, norm,
                    Mth.cos(a0) * edgeIn, Mth.sin(a0) * edgeIn,
                    Mth.cos(a0) * (outerR + 0.06F), Mth.sin(a0) * (outerR + 0.06F),
                    Mth.cos(a1) * (outerR + 0.06F), Mth.sin(a1) * (outerR + 0.06F),
                    Mth.cos(a1) * edgeIn, Mth.sin(a1) * edgeIn,
                    255, heavy ? 228 : 210, heavy ? 150 : 195, Math.min(255, a + 20));
        }
        pose.popPose();
    }

    private void renderVulnerabilityRing(boolean stagger, float time, PoseStack pose, MultiBufferSource buffers) {
        VertexConsumer vc = buffers.getBuffer(RenderType.entityTranslucent(WHITE));
        pose.pushPose();
        pose.translate(0.0, 0.05, 0.0);
        pose.mulPose(Axis.YP.rotationDegrees(time * (stagger ? -5.0F : 3.5F)));
        Matrix4f mat = pose.last().pose();
        Matrix3f norm = pose.last().normal();
        float pulse = 0.65F + 0.35F * Mth.sin(time * (stagger ? 0.55F : 0.35F));
        int alpha = Mth.clamp(Math.round(pulse * (stagger ? 185 : 135)), 30, 210);
        float rOut = stagger ? 1.55F : 1.28F;
        float rIn = rOut - 0.10F;
        int segs = 18;
        for (int i = 0; i < segs; i++) {
            if (i % 3 == 2) continue; // Dashed tactical interrupt indicator
            float a0 = (float) (i * Math.PI * 2.0 / segs);
            float a1 = (float) ((i + 1) * Math.PI * 2.0 / segs);
            quadXZDoubleSided(vc, mat, norm,
                    Mth.cos(a0) * rIn, Mth.sin(a0) * rIn,
                    Mth.cos(a0) * rOut, Mth.sin(a0) * rOut,
                    Mth.cos(a1) * rOut, Mth.sin(a1) * rOut,
                    Mth.cos(a1) * rIn, Mth.sin(a1) * rIn,
                    255, stagger ? 215 : 178, stagger ? 92 : 76, alpha);
        }
        pose.popPose();
    }

    private void renderWagerRing(float progress, float time, PoseStack pose, MultiBufferSource buffers) {
        VertexConsumer vc = buffers.getBuffer(RenderType.entityTranslucent(WHITE));
        pose.pushPose();
        pose.translate(0.0, 0.06, 0.0);
        pose.mulPose(Axis.YP.rotationDegrees(time * (3.0F + progress * 9.5F)));
        Matrix4f mat = pose.last().pose();
        Matrix3f norm = pose.last().normal();
        float outerR = 2.75F;
        float innerR = 2.48F;
        int segs = 24;
        int alpha = Mth.clamp(Math.round((0.48F + 0.48F * progress) * 235), 40, 240);
        for (int i = 0; i < segs; i++) {
            float a0 = (float) (i * Math.PI * 2.0 / segs);
            float a1 = (float) ((i + 1) * Math.PI * 2.0 / segs);
            boolean slot = (i % 4 == 0);
            int cr = slot ? 255 : 195;
            int cg = slot ? 210 : 28;
            int cb = slot ? 98 : 52;
            quadXZDoubleSided(vc, mat, norm,
                    Mth.cos(a0) * innerR, Mth.sin(a0) * innerR,
                    Mth.cos(a0) * outerR, Mth.sin(a0) * outerR,
                    Mth.cos(a1) * outerR, Mth.sin(a1) * outerR,
                    Mth.cos(a1) * innerR, Mth.sin(a1) * innerR,
                    cr, cg, cb, alpha);
        }

        // 6 radial golden chamber spokes converging inward as the wager nears discharge
        float spokeIn = Mth.lerp(progress, 1.95F, 0.72F);
        for (int i = 0; i < 6; i++) {
            float a = (float) (i * Math.PI * 2.0 / 6.0);
            float ca = Mth.cos(a), sa = Mth.sin(a);
            float px = -sa * 0.035F, pz = ca * 0.035F;
            quadXZDoubleSided(vc, mat, norm,
                    ca * spokeIn - px, sa * spokeIn - pz,
                    ca * innerR - px, sa * innerR - pz,
                    ca * innerR + px, sa * innerR + pz,
                    ca * spokeIn + px, sa * spokeIn + pz,
                    255, 205, 96, Mth.clamp(Math.round(alpha * 0.75F), 30, 210));
        }

        // Inner contracting countdown ring
        float countR = Mth.lerp(progress, 2.30F, 0.72F);
        for (int i = 0; i < 18; i++) {
            float a0 = (float) (i * Math.PI * 2.0 / 18);
            float a1 = (float) ((i + 1) * Math.PI * 2.0 / 18);
            quadXZDoubleSided(vc, mat, norm,
                    Mth.cos(a0) * (countR - 0.05F), Mth.sin(a0) * (countR - 0.05F),
                    Mth.cos(a0) * countR, Mth.sin(a0) * countR,
                    Mth.cos(a1) * countR, Mth.sin(a1) * countR,
                    Mth.cos(a1) * (countR - 0.05F), Mth.sin(a1) * (countR - 0.05F),
                    255, progress > 0.80F ? 245 : 180, progress > 0.80F ? 185 : 86, alpha);
        }
        pose.popPose();
    }

    private static void drawVerticalRing(VertexConsumer vc, Matrix4f mat, Matrix3f norm,
                                         float rIn, float rOut, int segs, int cr, int cg, int cb, int ca) {
        for (int i = 0; i < segs; i++) {
            float a0 = (float) (i * Math.PI * 2.0 / segs);
            float a1 = (float) ((i + 1) * Math.PI * 2.0 / segs);
            float x0i = Mth.cos(a0) * rIn, y0i = Mth.sin(a0) * rIn;
            float x0o = Mth.cos(a0) * rOut, y0o = Mth.sin(a0) * rOut;
            float x1o = Mth.cos(a1) * rOut, y1o = Mth.sin(a1) * rOut;
            float x1i = Mth.cos(a1) * rIn, y1i = Mth.sin(a1) * rIn;
            vc.vertex(mat, x0i, y0i, 0).color(cr, cg, cb, ca).uv(0, 0).overlayCoords(OverlayTexture.NO_OVERLAY)
                    .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 0, 1).endVertex();
            vc.vertex(mat, x0o, y0o, 0).color(cr, cg, cb, ca).uv(1, 0).overlayCoords(OverlayTexture.NO_OVERLAY)
                    .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 0, 1).endVertex();
            vc.vertex(mat, x1o, y1o, 0).color(cr, cg, cb, ca).uv(1, 1).overlayCoords(OverlayTexture.NO_OVERLAY)
                    .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 0, 1).endVertex();
            vc.vertex(mat, x1i, y1i, 0).color(cr, cg, cb, ca).uv(0, 1).overlayCoords(OverlayTexture.NO_OVERLAY)
                    .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 0, 1).endVertex();

            vc.vertex(mat, x0i, y0i, 0).color(cr, cg, cb, ca).uv(0, 0).overlayCoords(OverlayTexture.NO_OVERLAY)
                    .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 0, -1).endVertex();
            vc.vertex(mat, x1i, y1i, 0).color(cr, cg, cb, ca).uv(0, 1).overlayCoords(OverlayTexture.NO_OVERLAY)
                    .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 0, -1).endVertex();
            vc.vertex(mat, x1o, y1o, 0).color(cr, cg, cb, ca).uv(1, 1).overlayCoords(OverlayTexture.NO_OVERLAY)
                    .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 0, -1).endVertex();
            vc.vertex(mat, x0o, y0o, 0).color(cr, cg, cb, ca).uv(1, 0).overlayCoords(OverlayTexture.NO_OVERLAY)
                    .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 0, -1).endVertex();
        }
    }

    private static void drawDoubleSidedDiamond(PoseStack pose, VertexConsumer vc, float r, int cr, int cg, int cb, int ca) {
        Matrix4f mat = pose.last().pose();
        Matrix3f norm = pose.last().normal();
        vc.vertex(mat, 0, r, 0).color(cr, cg, cb, ca).uv(0.5F, 0).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 0, 1).endVertex();
        vc.vertex(mat, r, 0, 0).color(cr, cg, cb, ca).uv(1, 0.5F).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 0, 1).endVertex();
        vc.vertex(mat, 0, -r, 0).color(cr, cg, cb, ca).uv(0.5F, 1).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 0, 1).endVertex();
        vc.vertex(mat, -r, 0, 0).color(cr, cg, cb, ca).uv(0, 0.5F).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 0, 1).endVertex();

        vc.vertex(mat, 0, r, 0).color(cr, cg, cb, ca).uv(0.5F, 0).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 0, -1).endVertex();
        vc.vertex(mat, -r, 0, 0).color(cr, cg, cb, ca).uv(0, 0.5F).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 0, -1).endVertex();
        vc.vertex(mat, 0, -r, 0).color(cr, cg, cb, ca).uv(0.5F, 1).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 0, -1).endVertex();
        vc.vertex(mat, r, 0, 0).color(cr, cg, cb, ca).uv(1, 0.5F).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 0, -1).endVertex();
    }

    private static void drawRibbon(VertexConsumer vc, Matrix4f mat, Matrix3f norm,
                                   Vec3 a, Vec3 b, Vec3 half, int cr, int cg, int cb, int ca) {
        Vec3 a1 = a.add(half), a2 = a.subtract(half);
        Vec3 b1 = b.add(half), b2 = b.subtract(half);
        vc.vertex(mat, (float) a1.x, (float) a1.y, (float) a1.z).color(cr, cg, cb, ca).uv(0, 0)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 1, 0).endVertex();
        vc.vertex(mat, (float) a2.x, (float) a2.y, (float) a2.z).color(cr, cg, cb, ca).uv(0, 1)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 1, 0).endVertex();
        vc.vertex(mat, (float) b2.x, (float) b2.y, (float) b2.z).color(cr, cg, cb, ca / 5).uv(1, 1)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 1, 0).endVertex();
        vc.vertex(mat, (float) b1.x, (float) b1.y, (float) b1.z).color(cr, cg, cb, ca / 5).uv(1, 0)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 1, 0).endVertex();

        vc.vertex(mat, (float) a1.x, (float) a1.y, (float) a1.z).color(cr, cg, cb, ca).uv(0, 0)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, -1, 0).endVertex();
        vc.vertex(mat, (float) b1.x, (float) b1.y, (float) b1.z).color(cr, cg, cb, ca / 5).uv(1, 0)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, -1, 0).endVertex();
        vc.vertex(mat, (float) b2.x, (float) b2.y, (float) b2.z).color(cr, cg, cb, ca / 5).uv(1, 1)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, -1, 0).endVertex();
        vc.vertex(mat, (float) a2.x, (float) a2.y, (float) a2.z).color(cr, cg, cb, ca).uv(0, 1)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, -1, 0).endVertex();
    }

    private static void quadXZDoubleSided(VertexConsumer vc, Matrix4f mat, Matrix3f norm,
                                          float x0, float z0, float x1, float z1, float x2, float z2, float x3, float z3,
                                          int cr, int cg, int cb, int ca) {
        vc.vertex(mat, x0, 0, z0).color(cr, cg, cb, ca).uv(0, 0).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 1, 0).endVertex();
        vc.vertex(mat, x1, 0, z1).color(cr, cg, cb, ca).uv(1, 0).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 1, 0).endVertex();
        vc.vertex(mat, x2, 0, z2).color(cr, cg, cb, ca).uv(1, 1).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 1, 0).endVertex();
        vc.vertex(mat, x3, 0, z3).color(cr, cg, cb, ca).uv(0, 1).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, 1, 0).endVertex();

        vc.vertex(mat, x0, 0, z0).color(cr, cg, cb, ca).uv(0, 0).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, -1, 0).endVertex();
        vc.vertex(mat, x3, 0, z3).color(cr, cg, cb, ca).uv(0, 1).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, -1, 0).endVertex();
        vc.vertex(mat, x2, 0, z2).color(cr, cg, cb, ca).uv(1, 1).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, -1, 0).endVertex();
        vc.vertex(mat, x1, 0, z1).color(cr, cg, cb, ca).uv(1, 0).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(norm, 0, -1, 0).endVertex();
    }
}
