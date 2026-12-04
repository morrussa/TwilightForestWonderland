package dev.twilightwonderland.client.naga;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.combat.naga.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;
import twilightforest.entity.boss.Naga;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;

public final class NagaGeoModel extends GeoModel<NagaVisual> {
    private static final ResourceLocation MODEL = resource("geo/naga.geo.json");
    private static final ResourceLocation TEXTURE = resource("textures/entity/naga.png");
    private static final ResourceLocation ANIMATIONS = resource("animations/naga.animation.json");
    private static final String[] BODY = new String[12];
    private static final String[] CAPS = {"_cut", "_front_cut"};
    static { for (int i = 0; i < BODY.length; i++) BODY[i] = "segment_%02d".formatted(i + 1); }
    private static ResourceLocation resource(String path) { return new ResourceLocation(TwilightWonderland.MOD_ID, path); }

    @Override public ResourceLocation getModelResource(NagaVisual visual) { return MODEL; }
    @Override public ResourceLocation getTextureResource(NagaVisual visual) { return TEXTURE; }
    @Override public ResourceLocation getAnimationResource(NagaVisual visual) { return ANIMATIONS; }

    @Override public void setCustomAnimations(NagaVisual visual, long instanceId, AnimationState<NagaVisual> state) {
        if (!(state.getData(DataTickets.ENTITY) instanceof Naga naga)) return;
        poseLive(naga, state.getPartialTick());
    }

    public void poseLive(Naga naga, float partial) {
        var combat = ((NagaAccess) naga).twilightWonderland$combat();
        Vec3 root = naga.getPosition(partial);
        List<NagaCombat.PartPose> poses = combat.renderPoses(partial);
        if (poses.isEmpty()) poses = spawnPose(naga, root);
        int sections = Math.min(12, poses.size() - 1);
        float collapse = Mth.clamp((naga.deathTime + (naga.deathTime > 0 ? partial : 0)) / 24F, 0, 1);
        var headPose = poses.get(0);
        GeoBone head = getBone("head").orElseThrow();
        place(head, headPose.center().subtract(root), headPose.yaw(), headPose.pitch(), collapse);
        orient(head, headPose.yaw(), headPose.pitch() * (1 - collapse), headPose.roll());
        head.setRotZ(head.getRotZ() + collapse * 0.45F);
        for (int i = 1; i <= 12; i++) {
            GeoBone bone = getBone(BODY[i - 1]).orElseThrow();
            bone.setHidden(i > sections);
            if (i > sections) continue;
            var pose = poses.get(i);
            place(bone, pose.center().subtract(root), pose.yaw(), pose.pitch(), collapse);
            orient(bone, pose.yaw(), pose.pitch() * (1 - collapse), pose.roll());
            // One armored section per collision part. Severed stumps keep their original
            // thickness instead of being reshaped into a new tapered, uninjured tail.
            caps(i, i == sections && sections < 12, false);
        }
        // Eyes remain attached to the animated head, including a clear dazed squint.
        getBone("eyes").ifPresent(bone -> bone.setScaleY(naga.isDazed() || naga.isDeadOrDying() ? 0.24F : 1F));
        if(combat.renderAction(partial).burrow()) {
            double tick=combat.renderAge(partial);
            double jaw=tick<NagaBurrow.LAUNCH?5:combat.holding()?22:tick<NagaBurrow.PEAK+4?42:
                    8+34*(1-Mth.clamp((tick-NagaBurrow.PEAK-4)/12,0,1));
            getBone("jaw").ifPresent(bone->bone.setRotX((float)Math.toRadians(jaw)));
        }
    }

    private static void place(GeoBone bone, Vec3 relative, float yaw, float pitch, float collapse) {
        bone.setPosX((float) (-relative.x * 16 + bone.getPivotX()));
        bone.setPosY((float) (Mth.lerp(collapse, relative.y, 0.65 * NagaDimensions.SCALE) * 16 - bone.getPivotY()));
        bone.setPosZ((float) (relative.z * 16 - bone.getPivotZ()));
        bone.setRotX(pitch * Mth.DEG_TO_RAD * (1 - collapse));
        bone.setRotY(-yaw * Mth.DEG_TO_RAD);
        bone.setRotZ(0);
        bone.setScaleX(1); bone.setScaleY(1); bone.setScaleZ(1);
        bone.setHidden(false);
    }
    private static void orient(GeoBone bone, float yaw, float pitch, float roll) {
        Vector3d angles = NagaRotations.zyx(NagaPoseSolver.orientation(new NagaCombat.PartPose(Vec3.ZERO,yaw,pitch,roll)),null);
        bone.setRotX((float)angles.x); bone.setRotY((float)angles.y); bone.setRotZ((float)angles.z);
    }

    private void caps(int index, boolean rear, boolean front) {
        for (String suffix : CAPS) {
            GeoBone cap = getBone(BODY[index - 1] + suffix).orElseThrow();
            cap.setScaleX(1); cap.setScaleY(1); cap.setScaleZ(1);
            cap.setHidden(suffix.equals("_cut") ? !rear : !front);
        }
    }

    public void poseDetached(Naga naga, NagaCombat.DetachedTail piece, float partial) {
        getBone("head").orElseThrow().setHidden(true);
        double age = naga.level().getGameTime() - piece.born() + partial;
        float scale = (float) Mth.clamp((100 - age) / 15, 0, 1);
        Vec3 root = naga.getPosition(partial);
        for (int i = 1; i <= 12; i++) {
            GeoBone bone = getBone(BODY[i - 1]).orElseThrow();
            bone.setHidden(i < piece.first() || i >= piece.poses().size());
            if (bone.isHidden()) continue;
            var pose = piece.poses().get(i);
            double y = Math.max(piece.floors().get(i), pose.center().y - age * age * 0.025);
            Vec3 drift = piece.poses().get(piece.first()).center()
                    .subtract(piece.poses().get(piece.first() - 1).center()).multiply(1, 0, 1).normalize()
                    .scale(Math.min(age / 12, 1) * 1.2);
            Vec3 center = new Vec3(pose.center().x, y, pose.center().z).add(drift);
            float settling = (float) Math.min(age / 16, 1);
            place(bone, center.subtract(root), pose.yaw(), pose.pitch() * (1 - settling), 0);
            bone.setScaleX(scale); bone.setScaleY(scale); bone.setScaleZ(scale);
            caps(i, i == piece.poses().size() - 1 && i < 12, i == piece.first());
        }
    }

    private static List<NagaCombat.PartPose> spawnPose(Naga naga, Vec3 root) {
        var local = NagaMotions.sample(NagaAction.IDLE, (naga.tickCount % 90) / 90.0,
                ((NagaAccess) naga).twilightWonderland$combat().count());
        List<NagaCombat.PartPose> result = new ArrayList<>();
        float radians = -naga.getYRot() * Mth.DEG_TO_RAD;
        for (int i = 0; i < local.points().length; i++) {
            Vec3 direction = (i == 0 ? local.direction() : local.points()[i - 1].subtract(local.points()[i])).yRot(radians);
            result.add(new NagaCombat.PartPose(local.points()[i].yRot(radians).add(root),
                    (float) Math.toDegrees(Math.atan2(-direction.x, direction.z)),
                    (float) -Math.toDegrees(Math.atan2(direction.y, direction.horizontalDistance()))));
        }
        return result;
    }
}
