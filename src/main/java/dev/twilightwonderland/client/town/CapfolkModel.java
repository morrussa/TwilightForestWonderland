package dev.twilightwonderland.client.town;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.town.Capfolk;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** One shared mesh. The stepped cap tilts independently of the face; the tip is a little new shoot. */
final class CapfolkModel extends HierarchicalModel<Capfolk> {
    static final ModelLayerLocation LAYER = new ModelLayerLocation(
            ResourceLocation.fromNamespaceAndPath(TwilightWonderland.MOD_ID, "capfolk"), "main");
    private final ModelPart root, head, cap, shoot, leftLeg, rightLeg, leftArm, rightArm;

    CapfolkModel(ModelPart root) {
        this.root = root;
        head = root.getChild("head");
        cap = head.getChild("cap");
        shoot = cap.getChild("shoot");
        leftLeg = root.getChild("left_boot");
        rightLeg = root.getChild("right_boot");
        leftArm = root.getChild("left_sleeve");
        rightArm = root.getChild("right_sleeve");
    }

    static LayerDefinition layer() {
        var mesh = new MeshDefinition();
        var root = mesh.getRoot();
        var head = root.addOrReplaceChild("head", CubeListBuilder.create()
                .texOffs(60, 0).addBox(-5, -7, -4, 10, 8, 8), PartPose.offset(0, 12, 0));
        var cap = head.addOrReplaceChild("cap", CubeListBuilder.create()
                .texOffs(0, 0).addBox(-8, -2, -7, 16, 2, 14)
                .texOffs(0, 16).addBox(-6, -5, -5.5F, 12, 3, 11)
                .texOffs(46, 16).addBox(-3.5F, -7, -3.5F, 8, 2, 7), PartPose.offset(0, -6, 0));
        cap.addOrReplaceChild("shoot", CubeListBuilder.create()
                .texOffs(96, 0).addBox(-1, -3, -1, 2, 4, 2)
                .texOffs(104, 0).addBox(0, -4, -1, 4, 2, 2),
                PartPose.offsetAndRotation(1, -7, 0, .1F, .2F, .36F));
        root.addOrReplaceChild("coat", CubeListBuilder.create()
                .texOffs(0, 30).addBox(-4, 12, -3, 8, 8, 6)
                .texOffs(76, 16).addBox(-5, 18.2F, -4, 10, 2, 8)
                .texOffs(76, 30).addBox(-4.5F, 12.8F, -3.5F, 9, 2, 7)
                .texOffs(110, 30).addBox(-1.5F, 13.2F, -4.4F, 3, 3, 1)
                .texOffs(28, 30).addBox(-3, 14, 3.1F, 6, 5, 2), PartPose.ZERO);
        for (int sign : new int[]{-1, 1}) {
            String side = sign > 0 ? "left" : "right";
            root.addOrReplaceChild(side + "_sleeve", CubeListBuilder.create()
                    .texOffs(44, 30).addBox(-1.5F, -1, -2, 3, 7, 4), PartPose.offset(5.5F * sign, 14.3F, 0));
            root.addOrReplaceChild(side + "_boot", CubeListBuilder.create()
                    .texOffs(58, 30).addBox(-1.5F, 0, -3, 3, 4, 5), PartPose.offset(2 * sign, 20, 0));
        }
        return LayerDefinition.create(mesh, 128, 64);
    }

    @Override public ModelPart root() { return root; }

    @Override public void setupAnim(Capfolk entity, float stride, float speed, float age, float yaw, float pitch) {
        float time = age + entity.getId() * 17;
        float walk = Mth.sin(stride * .82F) * Math.min(1, speed * 2);
        float sip = entity.atTea() ? Math.max(0, Mth.sin(time * .065F)) : 0;
        float phase = (age + entity.getId()) % 180;
        float work = entity.working() && phase < 32 ? Mth.sin(phase * .098F) : 0;
        // The hip pivot is four pixels above the standing origin. Rest the coat on the seat.
        root.y = riding ? 3.65F : 0;
        leftLeg.xRot = riding ? -1.32F : walk;
        rightLeg.xRot = riding ? -1.32F : -walk;
        leftArm.xRot = -.12F - walk * .6F - work;
        rightArm.xRot = entity.atTea() ? -1.32F - sip * .57F
                : -.86F + walk * .21F - work * (.4F + Mth.sin(phase * .56F) * .32F);
        rightArm.zRot = -.08F - work * .17F;
        leftArm.zRot = .08F + work * .17F;
        head.yRot = Mth.clamp(yaw, -48, 48) * Mth.DEG_TO_RAD;
        head.xRot = Mth.clamp(pitch, -27, 25) * Mth.DEG_TO_RAD + .08F * sip + .12F * work;
        head.y = 12 + .14F * Mth.sin(time * .1F) - Math.abs(walk) * .38F;
        cap.zRot = .075F + walk * .055F + .022F * Mth.sin(time * .085F);
        shoot.zRot = .36F + .1F * Mth.sin(time * .15F) - walk * .22F;
    }

    ModelPart sleeve() { return rightArm; }
}
