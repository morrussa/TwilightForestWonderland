package dev.twilightwonderland.client.companion;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.config.WonderlandClientConfig;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ShieldItem;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderArmEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.core.animatable.GeoAnimatable;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.Animation;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.core.object.PlayState;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoObjectRenderer;
import software.bernie.geckolib.renderer.layer.BlockAndItemGeoLayer;
import software.bernie.geckolib.util.GeckoLibUtil;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * OpenYSM-style Full Model Mode player renderer using the live rabbit_messenger_maiden Geo model,
 * animations, and extracted first-person arm model (rabbit_messenger_maiden_arm.geo.json).
 * Active only when the player inhabits the White Rabbit's body AND client config renderMode == FULL_MODEL.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class RabbitPlayerGeoRenderer {
    private static final ResourceLocation MAIN_MODEL =
            new ResourceLocation(TwilightWonderland.MOD_ID, "geo/rabbit_messenger_maiden.geo.json");
    private static final ResourceLocation ARM_MODEL =
            new ResourceLocation(TwilightWonderland.MOD_ID, "geo/rabbit_messenger_maiden_arm.geo.json");
    private static final ResourceLocation TEXTURE =
            new ResourceLocation(TwilightWonderland.MOD_ID, "textures/entity/rabbit_messenger_maiden.png");
    private static final ResourceLocation ANIMATION =
            new ResourceLocation(TwilightWonderland.MOD_ID, "animations/rabbit_messenger_maiden.animation.json");

    private static final String RIGHT_HAND_BONE = "RightHandLocator";
    private static final String LEFT_HAND_BONE = "LeftHandLocator";

    private static final Map<UUID, PlayerRabbitAnimatable> ANIMATABLES = new ConcurrentHashMap<>();
    @Nullable private static BodyRenderer bodyRenderer;
    @Nullable private static ArmRenderer armRenderer;
    @Nullable private static ArmAnimatable armAnimatable;

    public static void clearCache() {
        ANIMATABLES.clear();
    }

    private static BodyRenderer bodyRenderer() {
        if (bodyRenderer == null) {
            bodyRenderer = new BodyRenderer();
        }
        return bodyRenderer;
    }

    private static ArmRenderer armRenderer() {
        if (armRenderer == null) {
            armRenderer = new ArmRenderer();
            armAnimatable = new ArmAnimatable();
        }
        return armRenderer;
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onRenderPlayerPre(RenderPlayerEvent.Pre event) {
        if (event.isCanceled()) return;
        if (WonderlandClientConfig.rabbitBodyRenderMode() != WonderlandClientConfig.RabbitBodyRenderMode.FULL_MODEL) {
            return;
        }
        if (!(event.getEntity() instanceof AbstractClientPlayer player)) return;
        if (!ClientRabbitBodyState.isEmbodied(player) || player.isSpectator()) return;

        event.setCanceled(true);
        if (player.isInvisible()) return;

        PlayerRabbitAnimatable animatable = ANIMATABLES.computeIfAbsent(
                player.getUUID(), id -> new PlayerRabbitAnimatable());
        float partialTick = event.getPartialTick();
        animatable.sync(player, partialTick);

        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        try {
            float bodyYaw = Mth.rotLerp(partialTick, player.yBodyRotO, player.yBodyRot);
            if (player.hasPose(Pose.SLEEPING) && player.getBedOrientation() != null) {
                bodyYaw = player.getBedOrientation().toYRot();
            }
            pose.mulPose(Axis.YP.rotationDegrees(180.0F - bodyYaw));
            pose.scale(0.76F, 0.76F, 0.76F);

            BodyRenderer renderer = bodyRenderer();
            RenderType renderType = RenderType.entityTranslucent(TEXTURE);
            VertexConsumer buffer = event.getMultiBufferSource().getBuffer(renderType);
            renderer.render(pose, animatable, event.getMultiBufferSource(), renderType, buffer, event.getPackedLight());
        } finally {
            pose.popPose();
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onRenderArm(RenderArmEvent event) {
        if (event.isCanceled()) return;
        if (WonderlandClientConfig.rabbitBodyRenderMode() != WonderlandClientConfig.RabbitBodyRenderMode.FULL_MODEL) {
            return;
        }
        if (!WonderlandClientConfig.rabbitBodyFirstPersonHandEnabled()) return;
        AbstractClientPlayer player = event.getPlayer();
        if (!ClientRabbitBodyState.isEmbodied(player) || player.isInvisible()) return;

        event.setCanceled(true);
        ArmRenderer renderer = armRenderer();
        if (armAnimatable == null) return;
        armAnimatable.activeArm = event.getArm();
        armAnimatable.player = player;

        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        try {
            float side = event.getArm() == HumanoidArm.RIGHT ? 1.0F : -1.0F;
            // Match vanilla PlayerModel slim arm bounds exactly:
            //   rightArm center x=-5.5/16, y=+0.5/16 (shoulder) .. +12.5/16 (wrist/hand tip), front=-Z
            //   leftArm  center x=+5.5/16, y=+0.5/16 (shoulder) .. +12.5/16 (wrist/hand tip), front=-Z
            // Our origin-normalized arm.geo.json runs straight down -Y (y=0..-12.0/16) with front=-Z.
            // Rotating ZP(180) (det=+1, zero inverted winding) maps -Y -> +Y and keeps front=-Z while mirroring X
            // (so ArmRenderer displays Geo LeftArm for RIGHT and Geo RightArm for LEFT, keeping thumb & cuff clasp anatomically exact).
            // Because this aligns identically with vanilla ModelPart arm space, bare hand, Pocket Watch wrist, and
            // Sedative Syringe / Tablets dual-hand rigs all render the real White Rabbit lace-cuffed arm seamlessly!
            pose.translate(-side * 5.5F / 16.0F, 0.5F / 16.0F, 0.0F);
            pose.mulPose(Axis.ZP.rotationDegrees(180.0F));
            RenderType renderType = RenderType.entityTranslucent(TEXTURE);
            VertexConsumer buffer = event.getMultiBufferSource().getBuffer(renderType);
            renderer.render(pose, armAnimatable, event.getMultiBufferSource(), renderType, buffer, event.getPackedLight());
        } finally {
            pose.popPose();
        }
    }

    static final class PlayerRabbitAnimatable implements GeoAnimatable {
        private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
        @Nullable AbstractClientPlayer player;
        float partialTick;
        float netHeadYaw;
        float headPitch;
        boolean moving;
        boolean sprinting;
        boolean crouching;
        boolean airborne;
        boolean swimming;
        boolean flying;
        boolean riding;
        boolean swinging;
        boolean usingMain;
        boolean usingOff;
        boolean hurt;
        int timeStopCastTicks;

        void sync(AbstractClientPlayer p, float pt) {
            this.player = p;
            this.partialTick = pt;
            float bodyYaw = Mth.rotLerp(pt, p.yBodyRotO, p.yBodyRot);
            float headYaw = Mth.rotLerp(pt, p.yHeadRotO, p.yHeadRot);
            this.netHeadYaw = Mth.wrapDegrees(headYaw - bodyYaw);
            this.headPitch = Mth.lerp(pt, p.xRotO, p.getXRot());
            double dx = p.getX() - p.xo;
            double dz = p.getZ() - p.zo;
            double horizSqr = dx * dx + dz * dz;
            this.moving = horizSqr > 0.0004 || p.walkAnimation.speed(pt) > 0.05F;
            this.sprinting = p.isSprinting() && moving;
            this.crouching = p.isCrouching();
            this.airborne = !p.onGround() && !p.isInWater() && !p.isPassenger() && !p.getAbilities().flying;
            this.swimming = p.isVisuallySwimming() || p.isInWater() && moving && !p.onGround();
            this.flying = p.getAbilities().flying || p.isFallFlying();
            this.riding = p.isPassenger();
            this.swinging = p.swinging && p.swingTime >= 0;
            this.usingMain = p.isUsingItem() && p.getUsedItemHand() == InteractionHand.MAIN_HAND;
            this.usingOff = p.isUsingItem() && p.getUsedItemHand() == InteractionHand.OFF_HAND;
            this.hurt = p.hurtTime > 0;
            this.timeStopCastTicks = ClientRabbitBodyState.timeStopCastTicks(p.getUUID());
        }

        @Override
        public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
            controllers.add(new AnimationController<>(this, "motion", 3, state -> {
                if (timeStopCastTicks > 0) {
                    return state.setAndContinue(RawAnimation.begin()
                            .then("animation.rabbit_messenger.timestop_cast", Animation.LoopType.PLAY_ONCE));
                }
                if (hurt) {
                    return state.setAndContinue(RawAnimation.begin()
                            .then("animation.rabbit_messenger.hurt", Animation.LoopType.PLAY_ONCE));
                }
                if (swimming) {
                    return state.setAndContinue(RawAnimation.begin().thenLoop("animation.rabbit_messenger.swim"));
                }
                if (flying) {
                    return state.setAndContinue(RawAnimation.begin().thenLoop("animation.rabbit_messenger.fly"));
                }
                if (riding) {
                    return state.setAndContinue(RawAnimation.begin().thenLoop("animation.rabbit_messenger.sit"));
                }
                if (airborne) {
                    return state.setAndContinue(RawAnimation.begin().thenLoop("animation.rabbit_messenger.jump"));
                }
                if (crouching) {
                    return state.setAndContinue(RawAnimation.begin().thenLoop(
                            moving ? "animation.rabbit_messenger.sneak_walk" : "animation.rabbit_messenger.sneak"));
                }
                if (sprinting) {
                    return state.setAndContinue(RawAnimation.begin().thenLoop("animation.rabbit_messenger.run"));
                }
                if (moving) {
                    return state.setAndContinue(RawAnimation.begin().thenLoop("animation.rabbit_messenger.walk"));
                }
                return state.setAndContinue(RawAnimation.begin().thenLoop("animation.rabbit_messenger.idle"));
            }));

            controllers.add(new AnimationController<>(this, "hands", 2, state -> {
                if (swinging) {
                    return state.setAndContinue(RawAnimation.begin()
                            .then("animation.rabbit_messenger.swing_hand", Animation.LoopType.PLAY_ONCE));
                }
                if (usingMain) {
                    return state.setAndContinue(RawAnimation.begin().thenLoop("animation.rabbit_messenger.use_mainhand"));
                }
                if (usingOff) {
                    return state.setAndContinue(RawAnimation.begin().thenLoop("animation.rabbit_messenger.use_offhand"));
                }
                state.getController().forceAnimationReset();
                return PlayState.STOP;
            }));

            controllers.add(new AnimationController<>(this, "blink", 1, state ->
                    state.setAndContinue(RawAnimation.begin().thenLoop("animation.rabbit_messenger.blink"))));

            controllers.add(new AnimationController<>(this, "expression", 2, state ->
                    state.setAndContinue(RawAnimation.begin().thenLoop("animation.rabbit_messenger.expr_neutral"))));
        }

        @Override
        public AnimatableInstanceCache getAnimatableInstanceCache() {
            return cache;
        }

        @Override
        public double getTick(Object object) {
            return player != null ? player.tickCount + partialTick : 0.0;
        }
    }

    private static final class BodyRenderer extends GeoObjectRenderer<PlayerRabbitAnimatable> {
        BodyRenderer() {
            super(new GeoModel<>() {
                @Override public ResourceLocation getModelResource(PlayerRabbitAnimatable a) { return MAIN_MODEL; }
                @Override public ResourceLocation getTextureResource(PlayerRabbitAnimatable a) { return TEXTURE; }
                @Override public ResourceLocation getAnimationResource(PlayerRabbitAnimatable a) { return ANIMATION; }

                @Override
                public void setCustomAnimations(PlayerRabbitAnimatable animatable, long id,
                                                AnimationState<PlayerRabbitAnimatable> state) {
                    super.setCustomAnimations(animatable, id, state);
                    // Locomotion & expression animations drive AllHead; Head is dedicated to player look so
                    // AllHead * Head compose cleanly without frame-to-frame accumulation on persistent GeoBones.
                    getBone("Head").ifPresent(head -> {
                        head.setRotX(-animatable.headPitch * Mth.DEG_TO_RAD);
                        head.setRotY(-animatable.netHeadYaw * Mth.DEG_TO_RAD);
                    });
                }
            });
            addRenderLayer(new BlockAndItemGeoLayer<>(this) {
                @Nullable
                @Override
                protected ItemStack getStackForBone(GeoBone bone, PlayerRabbitAnimatable animatable) {
                    AbstractClientPlayer p = animatable.player;
                    if (p == null) return null;
                    return switch (bone.getName()) {
                        case RIGHT_HAND_BONE -> p.getMainHandItem();
                        case LEFT_HAND_BONE -> p.getOffhandItem();
                        default -> null;
                    };
                }

                @Override
                protected ItemDisplayContext getTransformTypeForStack(GeoBone bone, ItemStack stack,
                                                                      PlayerRabbitAnimatable animatable) {
                    return switch (bone.getName()) {
                        case RIGHT_HAND_BONE -> ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
                        case LEFT_HAND_BONE -> ItemDisplayContext.THIRD_PERSON_LEFT_HAND;
                        default -> ItemDisplayContext.NONE;
                    };
                }

                @Override
                protected void renderStackForBone(PoseStack poseStack, GeoBone bone, ItemStack stack,
                                                  PlayerRabbitAnimatable animatable, MultiBufferSource bufferSource,
                                                  float partialTick, int packedLight, int packedOverlay) {
                    if (stack.isEmpty()) return;
                    poseStack.pushPose();
                    if (RIGHT_HAND_BONE.equals(bone.getName())) {
                        poseStack.mulPose(Axis.XP.rotationDegrees(-82.0F));
                        poseStack.mulPose(Axis.ZP.rotationDegrees(-8.0F));
                        poseStack.translate(0.0, 0.06, -0.02);
                    } else if (LEFT_HAND_BONE.equals(bone.getName())) {
                        poseStack.mulPose(Axis.XP.rotationDegrees(stack.getItem() instanceof ShieldItem ? -20.0F : -82.0F));
                        poseStack.mulPose(Axis.ZP.rotationDegrees(8.0F));
                        poseStack.translate(0.0, 0.06, -0.02);
                    }
                    super.renderStackForBone(poseStack, bone, stack, animatable, bufferSource,
                            partialTick, packedLight, packedOverlay);
                    poseStack.popPose();
                }
            });
        }

        @Override
        public void preRender(PoseStack poseStack, PlayerRabbitAnimatable animatable, BakedGeoModel model,
                              MultiBufferSource bufferSource, VertexConsumer buffer, boolean isReRender,
                              float partialTick, int packedLight, int packedOverlay,
                              float red, float green, float blue, float alpha) {
            this.objectRenderTranslations = new Matrix4f(poseStack.last().pose());
            scaleModelForRender(this.scaleWidth, this.scaleHeight, poseStack, animatable, model, isReRender,
                    partialTick, packedLight, packedOverlay);
        }

        @Override
        public int getPackedOverlay(PlayerRabbitAnimatable animatable, float u) {
            return animatable.player != null
                    ? LivingEntityRenderer.getOverlayCoords(animatable.player, 0.0F)
                    : super.getPackedOverlay(animatable, u);
        }
    }

    static final class ArmAnimatable implements GeoAnimatable {
        private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
        HumanoidArm activeArm = HumanoidArm.RIGHT;
        @Nullable AbstractClientPlayer player;

        @Override
        public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
            // Static arm pose controlled via bone visibility in ArmRenderer
        }

        @Override
        public AnimatableInstanceCache getAnimatableInstanceCache() {
            return cache;
        }

        @Override
        public double getTick(Object object) {
            return player != null ? player.tickCount : 0.0;
        }
    }

    private static final class ArmRenderer extends GeoObjectRenderer<ArmAnimatable> {
        ArmRenderer() {
            super(new GeoModel<>() {
                @Override public ResourceLocation getModelResource(ArmAnimatable a) { return ARM_MODEL; }
                @Override public ResourceLocation getTextureResource(ArmAnimatable a) { return TEXTURE; }
                @Override public ResourceLocation getAnimationResource(ArmAnimatable a) { return ANIMATION; }

                @Override
                public void setCustomAnimations(ArmAnimatable animatable, long id,
                                                AnimationState<ArmAnimatable> state) {
                    super.setCustomAnimations(animatable, id, state);
                    // ZP(180) in onRenderArm mirrors X with det=+1, so Geo LeftArm maps to vanilla RIGHT and Geo RightArm maps to vanilla LEFT.
                    boolean showGeoRight = animatable.activeArm == HumanoidArm.LEFT;
                    getBone("RightArm").ifPresent(b -> {
                        b.setHidden(!showGeoRight);
                        b.setChildrenHidden(!showGeoRight);
                    });
                    getBone("LeftArm").ifPresent(b -> {
                        b.setHidden(showGeoRight);
                        b.setChildrenHidden(showGeoRight);
                    });
                }
            });
        }

        @Override
        public void preRender(PoseStack poseStack, ArmAnimatable animatable, BakedGeoModel model,
                              MultiBufferSource bufferSource, VertexConsumer buffer, boolean isReRender,
                              float partialTick, int packedLight, int packedOverlay,
                              float red, float green, float blue, float alpha) {
            this.objectRenderTranslations = new Matrix4f(poseStack.last().pose());
            scaleModelForRender(this.scaleWidth, this.scaleHeight, poseStack, animatable, model, isReRender,
                    partialTick, packedLight, packedOverlay);
        }
    }

    private RabbitPlayerGeoRenderer() {}
}
