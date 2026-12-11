package dev.twilightwonderland.client.companion;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * Lightweight vanilla-style external rabbit accessories rendered on top of the Alex player model
 * in COMPAT_ALEX mode: asymmetrical rabbit ears (upright w/ suit pin + folded w/ ribbon bow),
 * tiny gothic gold crown, side pocket-watch hair bow, back bustle bow, fluffy rabbit tail,
 * and hip pocket watch.
 */
public final class RabbitBodyAccessoriesModel {
    public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(
            new ResourceLocation(TwilightWonderland.MOD_ID, "rabbit_body_accessories"), "main");

    private final ModelPart headRoot;
    private final ModelPart uprightEar;
    private final ModelPart foldedEarBase;
    private final ModelPart foldedEarFlap;
    private final ModelPart bodyRoot;
    private final ModelPart rabbitTail;
    private final ModelPart leftRibbonTail;
    private final ModelPart rightRibbonTail;
    private final ModelPart hipWatch;

    public RabbitBodyAccessoriesModel(ModelPart root) {
        this.headRoot = root.getChild("head_accessories");
        this.uprightEar = headRoot.getChild("upright_ear");
        this.foldedEarBase = headRoot.getChild("folded_ear_base");
        this.foldedEarFlap = foldedEarBase.getChild("folded_ear_flap");
        this.bodyRoot = root.getChild("body_accessories");
        this.rabbitTail = bodyRoot.getChild("rabbit_tail");
        ModelPart bustleBow = bodyRoot.getChild("back_bustle_bow");
        this.leftRibbonTail = bustleBow.getChild("left_ribbon_tail");
        this.rightRibbonTail = bustleBow.getChild("right_ribbon_tail");
        this.hipWatch = bodyRoot.getChild("hip_pocket_watch");
    }

    public static LayerDefinition createLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        // ===== Head-anchored accessories (standard vanilla head spans x[-4,4], y[-8,0], z[-4,4]) =====
        PartDefinition head = root.addOrReplaceChild("head_accessories", CubeListBuilder.create(), PartPose.ZERO);

        // Left-side upright rabbit ear + suit pin
        PartDefinition upright = head.addOrReplaceChild("upright_ear",
                CubeListBuilder.create()
                        .texOffs(0, 0)
                        .addBox(-1.0F, -7.0F, -0.5F, 2.0F, 7.0F, 1.0F, CubeDeformation.NONE),
                PartPose.offsetAndRotation(2.2F, -7.8F, 0.2F, -0.08F, -0.14F, 0.14F));
        upright.addOrReplaceChild("ear_suit_pin",
                CubeListBuilder.create()
                        .texOffs(12, 0)
                        .addBox(-0.5F, -4.6F, -0.85F, 1.0F, 2.0F, 1.0F, new CubeDeformation(-0.15F)),
                PartPose.ZERO);

        // Right-side folded rabbit ear (base + drooping flap + burgundy bow), offset cleanly outside hat layer (±4.5)
        PartDefinition folded = head.addOrReplaceChild("folded_ear_base",
                CubeListBuilder.create()
                        .texOffs(16, 0)
                        .addBox(-1.0F, -3.2F, -0.5F, 2.0F, 3.2F, 1.0F, CubeDeformation.NONE),
                PartPose.offsetAndRotation(-2.75F, -8.2F, 0.35F, 0.08F, 0.14F, -0.34F));
        folded.addOrReplaceChild("folded_ear_flap",
                CubeListBuilder.create()
                        .texOffs(26, 0)
                        .addBox(-1.0F, 0.0F, -0.5F, 2.0F, 5.2F, 1.0F, CubeDeformation.NONE),
                PartPose.offsetAndRotation(-0.35F, -3.1F, -0.20F, -0.28F, 0.10F, -0.82F));
        head.addOrReplaceChild("folded_ear_bow",
                CubeListBuilder.create()
                        .texOffs(38, 0)
                        .addBox(-1.5F, -1.0F, -0.5F, 3.0F, 2.0F, 1.0F, new CubeDeformation(-0.08F)),
                PartPose.offsetAndRotation(-3.65F, -8.6F, -0.95F, 0.12F, 0.32F, -0.28F));

        // Tiny gothic gold crown resting cleanly on top of the head
        head.addOrReplaceChild("gothic_crown",
                CubeListBuilder.create()
                        .texOffs(0, 16)
                        .addBox(-2.0F, -2.0F, -2.0F, 4.0F, 2.0F, 4.0F, new CubeDeformation(-0.18F)),
                PartPose.offsetAndRotation(-0.1F, -8.35F, -0.3F, 0.05F, 0.0F, -0.04F));

        // Side pocket-watch hair bow + mini dial seated cleanly outside left temple hair (beyond ±4.5 hat cube)
        PartDefinition sideBow = head.addOrReplaceChild("side_hair_bow",
                CubeListBuilder.create()
                        .texOffs(20, 16)
                        .addBox(-1.5F, -1.0F, -0.5F, 3.0F, 2.0F, 1.0F, new CubeDeformation(-0.05F)),
                PartPose.offsetAndRotation(3.95F, -7.85F, -4.15F, 0.08F, -0.45F, 0.16F));
        sideBow.addOrReplaceChild("mini_head_watch",
                CubeListBuilder.create()
                        .texOffs(32, 16)
                        .addBox(-1.5F, -1.5F, -0.65F, 3.0F, 3.0F, 1.0F, new CubeDeformation(-0.18F)),
                PartPose.offset(0.18F, 0.55F, -0.42F));

        // ===== Body-anchored accessories (vanilla body spans x[-4,4], y[0,12], z[-2,2]) =====
        PartDefinition body = root.addOrReplaceChild("body_accessories", CubeListBuilder.create(), PartPose.ZERO);

        PartDefinition bustle = body.addOrReplaceChild("back_bustle_bow",
                CubeListBuilder.create()
                        .texOffs(0, 32)
                        .addBox(-3.0F, -1.5F, -0.5F, 6.0F, 3.0F, 2.0F, new CubeDeformation(-0.25F)),
                PartPose.offsetAndRotation(0.0F, 9.6F, 2.1F, 0.15F, 0.0F, 0.0F));
        bustle.addOrReplaceChild("left_ribbon_tail",
                CubeListBuilder.create()
                        .texOffs(20, 32)
                        .addBox(-1.0F, 0.0F, -0.5F, 2.0F, 5.0F, 1.0F, new CubeDeformation(-0.15F)),
                PartPose.offsetAndRotation(1.6F, 0.6F, 0.4F, 0.24F, 0.0F, -0.22F));
        bustle.addOrReplaceChild("right_ribbon_tail",
                CubeListBuilder.create()
                        .texOffs(20, 32)
                        .addBox(-1.0F, 0.0F, -0.5F, 2.0F, 5.0F, 1.0F, new CubeDeformation(-0.15F)),
                PartPose.offsetAndRotation(-1.6F, 0.6F, 0.4F, 0.24F, 0.0F, 0.22F));

        // Fluffy white rabbit tail puffball
        body.addOrReplaceChild("rabbit_tail",
                CubeListBuilder.create()
                        .texOffs(32, 32)
                        .addBox(-1.5F, -1.5F, -0.5F, 3.0F, 3.0F, 3.0F, new CubeDeformation(-0.15F)),
                PartPose.offset(0.0F, 10.2F, 2.5F));

        // Hip pocket watch on left hip (nudged slightly forward/outward so it stays readable beside resting arm)
        body.addOrReplaceChild("hip_pocket_watch",
                CubeListBuilder.create()
                        .texOffs(48, 32)
                        .addBox(-1.5F, -1.5F, -0.5F, 3.0F, 3.0F, 1.0F, new CubeDeformation(-0.18F)),
                PartPose.offsetAndRotation(4.15F, 10.6F, -2.05F, 0.08F, -0.52F, -0.10F));

        return LayerDefinition.create(mesh, 64, 64);
    }

    public void setupAnim(AbstractClientPlayer player, float limbSwing, float limbSwingAmount,
                          float ageInTicks, float partialTick) {
        float breath = Mth.sin(ageInTicks * 0.09F);
        float walkBounce = Mth.cos(limbSwing * 0.6662F) * limbSwingAmount;
        float velY = (float) Mth.clamp(player.getDeltaMovement().y, -0.6, 0.6);

        // Ears bounce playfully with footsteps and trail smoothly when jumping/falling
        uprightEar.xRot = -0.08F + walkBounce * 0.14F - velY * 0.42F + breath * 0.03F;
        uprightEar.zRot = 0.14F + Mth.sin(ageInTicks * 0.06F) * 0.04F;

        foldedEarBase.xRot = 0.08F + walkBounce * 0.08F - velY * 0.25F;
        foldedEarFlap.xRot = -0.28F + walkBounce * 0.18F - velY * 0.35F + breath * 0.03F;

        // Subtle tail wiggle & ribbon flutter
        rabbitTail.yRot = Mth.sin(ageInTicks * 0.12F) * 0.08F + walkBounce * 0.20F;
        rabbitTail.xRot = 0.10F + Math.abs(walkBounce) * 0.12F;

        float speedSway = Math.min(0.45F, limbSwingAmount * 0.55F);
        leftRibbonTail.xRot = 0.24F + speedSway + breath * 0.04F;
        rightRibbonTail.xRot = 0.24F + speedSway - breath * 0.04F;
        hipWatch.zRot = -0.10F + walkBounce * 0.16F;
    }

    public void renderHeadParts(PoseStack poseStack, VertexConsumer consumer, int packedLight, int packedOverlay) {
        headRoot.render(poseStack, consumer, packedLight, packedOverlay, 1.0F, 1.0F, 1.0F, 1.0F);
    }

    public void renderBodyParts(PoseStack poseStack, VertexConsumer consumer, int packedLight, int packedOverlay) {
        bodyRoot.render(poseStack, consumer, packedLight, packedOverlay, 1.0F, 1.0F, 1.0F, 1.0F);
    }
}
