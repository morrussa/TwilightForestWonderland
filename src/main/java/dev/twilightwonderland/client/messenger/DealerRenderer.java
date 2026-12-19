package dev.twilightwonderland.client.messenger;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.client.item.DealerScene;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.dealer.Dealer;
import dev.twilightwonderland.dealer.Roulette.Scene;
import dev.twilightwonderland.sen.ClientSen;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import software.bernie.geckolib.core.animatable.model.CoreGeoBone;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

import java.util.Map;
import java.util.WeakHashMap;

final class DealerRenderer extends GeoEntityRenderer<Dealer> {
    private static final ResourceLocation MODEL = id("geo/dealer.geo.json");
    private static final ResourceLocation MOTION = id("animations/dealer.animation.json");
    private static final ResourceLocation NORMAL = id("textures/entity/dealer.png");
    private static final ResourceLocation WARD = id("textures/entity/dealer_ward.png");

    /** Dynamic bones smoothed across zero-delay phase cuts (excludes pistol/cylinder to preserve crisp grip swaps). */
    private static final String[] BLEND_BONES = {
            "torso", "bowtie", "head", "hat", "hat_card", "jaw",
            "left_arm", "left_sleeve", "left_hand", "left_index", "left_fingers",
            "left_middle", "left_ring", "left_pinky",
            "right_arm", "right_sleeve", "right_hand", "right_index", "right_fingers",
            "right_middle", "right_ring", "right_pinky",
            "tassel_left", "tassel_right", "deck", "chip_1", "chip_2", "chip_3"
    };
    private static final float BLEND_TICKS = 3.2F;
    private static final Map<Dealer, BlendState> BLEND_STATES = new WeakHashMap<>();

    private static final class BlendState {
        int lastPhase = Integer.MIN_VALUE;
        float blendStartTick = -100.0F;
        float phaseStartTick = 0.0F;
        boolean hasLastPose;
        final float[] lastPose = new float[BLEND_BONES.length * 6];
        final float[] fromPose = new float[BLEND_BONES.length * 6];
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(TwilightWonderland.MOD_ID, path);
    }

    DealerRenderer(EntityRendererProvider.Context context) {
        super(context, new GeoModel<>() {
            @Override public ResourceLocation getModelResource(Dealer entity) { return MODEL; }
            @Override public ResourceLocation getAnimationResource(Dealer entity) { return MOTION; }
            @Override public ResourceLocation getTextureResource(Dealer entity) {
                return ClientSen.get() <= WonderlandConfig.LOW_SEN_THRESHOLD.get() ? WARD : NORMAL;
            }

            @Override public void setCustomAnimations(Dealer entity, long id, AnimationState<Dealer> state) {
                // Keep the animation clock running behind the blackout until the sixth candle.
                boolean hidden = entity.scene() == Scene.ARRIVE && entity.tickCount < 18;
                getBone("root").ifPresent(root -> root.setHidden(hidden));
                boolean hideTablePistol = DealerScene.isPlayerHoldingGun(entity.getId());
                getBone("pistol").ifPresent(pistol -> pistol.setHidden(hideTablePistol));
                if (hidden) return;

                float now = entity.tickCount + state.getPartialTick();

                // 1. Layer real-time psychological micro-expressions when the player hovers choices.
                applyHoverReaction(entity, state.getPartialTick(), now);

                // 2. Zero-delay phase-entry pose blending: keeps FIRE_TICK=15 at 0.00 tick offset while
                //    eliminating single-frame cut snaps from arbitrary idle frames into timed scenes.
                BlendState bs = BLEND_STATES.computeIfAbsent(entity, ignored -> new BlendState());
                int phase = entity.phaseToken();
                if (bs.lastPhase != phase) {
                    if (bs.hasLastPose && entity.scene() != Scene.ARRIVE) {
                        System.arraycopy(bs.lastPose, 0, bs.fromPose, 0, bs.lastPose.length);
                        bs.blendStartTick = now;
                    } else {
                        bs.blendStartTick = -100.0F;
                    }
                    bs.phaseStartTick = now;
                    bs.lastPhase = phase;
                }

                // Reveal the bare obsidian/ward clawed inner hands as each white glove slides off during AWAKEN,
                // and hide each discarded empty glove once it has dropped cleanly below the table out of frame.
                boolean awakening = entity.scene() == Scene.AWAKEN;
                float awakenElapsed = awakening ? Math.max(0.0F, now - bs.phaseStartTick) : -1.0F;
                getBone("right_claw_hand").ifPresent(b -> b.setHidden(!awakening || awakenElapsed < 50.0F));
                getBone("left_claw_hand").ifPresent(b -> b.setHidden(!awakening || awakenElapsed < 72.0F));
                getBone("right_hand").ifPresent(b -> b.setHidden(awakening && awakenElapsed >= 67.5F));
                getBone("left_hand").ifPresent(b -> b.setHidden(awakening && awakenElapsed >= 88.5F));

                float elapsed = now - bs.blendStartTick;
                float keep = 0.0F;
                if (elapsed >= 0.0F && elapsed < BLEND_TICKS) {
                    float u = Mth.clamp(elapsed / BLEND_TICKS, 0.0F, 1.0F);
                    float smooth = u * u * (3.0F - 2.0F * u);
                    keep = 1.0F - smooth;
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

            private void applyHoverReaction(Dealer entity, float partial, float now) {
                var cue = DealerScene.hoverCue(entity.getId(), partial);
                float total = cue.self() + cue.other() + cue.danger() + cue.utility();
                if (total <= 0.002F) return;

                float tremor = cue.danger() * Mth.sin(now * 1.15F);
                getBone("torso").ifPresent(b -> {
                    addRotDeg(b, 5.0F * cue.self() + 3.5F * cue.other() - 3.5F * cue.danger() + 2.5F * cue.utility(),
                            2.5F * cue.self() - 2.0F * cue.other() + 3.0F * cue.peek() - 2.5F * cue.rewind(),
                            -1.8F * cue.self() + 1.5F * cue.other());
                    b.setPosY(b.getPosY() + 0.35F * cue.danger() - 0.18F * cue.self());
                    b.setPosZ(b.getPosZ() - 0.75F * cue.self() - 0.45F * cue.other() - 0.40F * cue.danger() - 0.35F * cue.utility());
                });
                getBone("head").ifPresent(b -> addRotDeg(b,
                        -3.5F * cue.other() + 6.5F * cue.danger() + 4.0F * cue.utility() + 1.5F * cue.self(),
                        4.5F * cue.self() - 2.0F * cue.other() - 6.5F * cue.peek() + 5.5F * cue.rewind(),
                        -9.0F * cue.self() + 7.5F * cue.other() - 5.0F * cue.utility() + 1.2F * tremor));
                getBone("hat").ifPresent(b -> addRotDeg(b,
                        -2.2F * cue.other() + 4.5F * cue.danger() + 2.0F * cue.utility(),
                        0.0F,
                        -3.5F * cue.self() + 3.0F * cue.other() - 2.0F * cue.utility()));
                getBone("hat_card").ifPresent(b -> addRotDeg(b,
                        2.5F * tremor, 0.0F, 3.5F * cue.other() - 3.0F * cue.self() + 2.0F * tremor));
                getBone("bowtie").ifPresent(b -> addRotDeg(b,
                        3.0F * cue.self() - 2.5F * cue.danger(), 0.0F, 2.5F * cue.other() - 2.5F * cue.self()));
                getBone("jaw").ifPresent(b -> addRotDeg(b,
                        4.5F * cue.self() + 5.5F * cue.other() - 1.5F * cue.danger() + 2.0F * cue.utility(), 0.0F, 0.0F));
            }
        });
        shadowRadius = .45f;
    }

    /** Adds Bedrock-convention degrees onto a GeckoLib bone's radian Euler angles. */
    private static void addRotDeg(CoreGeoBone bone, float rxDeg, float ryDeg, float rzDeg) {
        bone.setRotX(bone.getRotX() - rxDeg * Mth.DEG_TO_RAD);
        bone.setRotY(bone.getRotY() - ryDeg * Mth.DEG_TO_RAD);
        bone.setRotZ(bone.getRotZ() + rzDeg * Mth.DEG_TO_RAD);
    }

    @Override protected void applyRotations(Dealer dealer, PoseStack pose, float age, float yaw, float partial) {
        pose.mulPose(Axis.YP.rotationDegrees(180 - dealer.getYRot()));
    }
}
