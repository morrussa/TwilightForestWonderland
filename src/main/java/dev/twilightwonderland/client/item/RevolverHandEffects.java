package dev.twilightwonderland.client.item;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.client.firstperson.FirstPersonItemRenderer;
import dev.twilightwonderland.combat.revolver.RevolverItem;
import dev.twilightwonderland.combat.revolver.RevolverTiming;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.client.event.RenderHandEvent;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

final class RevolverHandEffects {
    private static final ResourceLocation FLASH = ResourceLocation.fromNamespaceAndPath(TwilightWonderland.MOD_ID,
            "textures/effects/revolver_flash.png");
    private static final ItemStack ROUND = new ItemStack(Items.IRON_NUGGET);

    static Parts parts(ItemStack stack) {
        var models = Minecraft.getInstance().getModelManager();
        BakedModel body = models.getModel(RevolverItem.hasScalpel(stack) ? RevolverModels.TIED_BODY : RevolverModels.BODY);
        BakedModel cylinder = models.getModel(RevolverModels.CYLINDER);
        BakedModel yoke = models.getModel(RevolverModels.OPEN_YOKE);
        BakedModel rod = models.getModel(RevolverModels.EJECTOR_ROD);
        BakedModel round = models.getModel(RevolverModels.ROUND);
        BakedModel missing = models.getMissingModel();
        return body == missing || cylinder == missing || yoke == missing || rod == missing || round == missing
                ? null : new Parts(body, cylinder, yoke, rod, round);
    }

    record Parts(BakedModel body, BakedModel cylinder, BakedModel yoke, BakedModel rod, BakedModel round) {}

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
        var rig = new RevolverViewRig(frame, side, fit, event.getEquipProgress(), event.getSwingProgress(), sample.kick());

        pose.pushPose();
        try {
            transform(pose, rig.body);
            draw(renderer, stack, event, parts.body);
            if (frame.open() > 0.001F) drawYoke(renderer, stack, event, parts.yoke, frame.open());
            flash(event, RevolverTiming.muzzleFlash(sample.shotAge()));
        } finally {
            pose.popPose();
        }
        pose.pushPose();
        try {
            transform(pose, rig.cylinder);
            draw(renderer, stack, event, parts.cylinder);
            pose.pushPose();
            pose.translate(-RevolverReloadMotion.ROD_TRAVEL * frame.press(), 0, 0);
            draw(renderer, stack, event, parts.rod);
            pose.popPose();
            for (int slot = 0; frame.open() > 0.001F && slot < RevolverItem.CAPACITY; slot++) {
                if (!frame.seated(slot)) continue;
                var p = RevolverReloadMotion.slot(slot);
                pose.pushPose();
                pose.translate(p.x(), p.y(), p.z());
                draw(renderer, ROUND, event, parts.round);
                pose.popPose();
            }
        } finally {
            pose.popPose();
        }

        var gesture = frame.support();
        Vector3f target = rig.support(gesture, spareEmpty);
        if (frame.carriedSlot() >= 0) {
            pose.pushPose();
            try {
                transform(pose, new Matrix4f(rig.cylinder).setTranslation(target));
                pose.mulPose(Axis.YP.rotationDegrees(-25.0F * side * gesture.tilt()));
                pose.mulPose(Axis.ZP.rotationDegrees(20.0F * gesture.tilt()));
                draw(renderer, ROUND, event, parts.round);
            } finally {
                pose.popPose();
            }
        }
        wrist(event, player, sample.arm(), rig.grip(), fit, frame.pose().grip(), false, 0.0F);
        if (support && (spareEmpty || gesture.presence() > 0.001F)) {
            wrist(event, player, sample.arm().getOpposite(), target, fit, gesture.wristRoll(), true, gesture.presence());
        }
    }

    private static void wrist(RenderHandEvent event, LocalPlayer player, HumanoidArm arm, Vector3f palm,
                              float fit, float twist, boolean support, float reach) {
        float side = arm == HumanoidArm.RIGHT ? 1.0F : -1.0F;
        Vector3f axis = new Vector3f(palm).sub(side * (support ? 0.54F : 0.60F) * fit, -0.55F, -0.06F).normalize();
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
            // These five mesh parts and the round use the block atlas. The left view reverses triangle winding.
            pose.translate(-0.5F, -0.5F, -0.5F);
            var vertices = ItemRenderer.getFoilBufferDirect(event.getMultiBufferSource(),
                    RenderType.entityCutoutNoCull(TextureAtlas.LOCATION_BLOCKS), true, stack.hasFoil());
            renderer.renderModelLists(model, stack, event.getPackedLight(), OverlayTexture.NO_OVERLAY, pose, vertices);
        } finally {
            pose.popPose();
        }
    }

    private static void flash(RenderHandEvent event, float flash) {
        if (flash <= 0.0F) return;
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        pose.translate((17.665F - 8.0F) / 16.0F, (9.665F - 8.0F) / 16.0F, 0.0F);
        float size = Mth.lerp(flash, 0.104F, 0.122F);
        int alpha = Mth.ceil(248.0F * Mth.sqrt(flash));
        var vertices = event.getMultiBufferSource().getBuffer(RenderType.entityTranslucentEmissive(FLASH));
        front(vertices, pose.last(), size, alpha);
        side(vertices, pose.last(), size * 0.88F, alpha);
        pose.popPose();
    }

    private static void front(VertexConsumer vertices, PoseStack.Pose pose, float size, int alpha) {
        float x = size * 0.72F;
        put(vertices, pose, x, -size, -size, 0.0F, 1.0F, alpha, 1.0F, 0.0F);
        put(vertices, pose, x, -size, size, 1.0F, 1.0F, alpha, 1.0F, 0.0F);
        put(vertices, pose, x, size, size, 1.0F, 0.0F, alpha, 1.0F, 0.0F);
        put(vertices, pose, x, size, -size, 0.0F, 0.0F, alpha, 1.0F, 0.0F);
    }

    private static void side(VertexConsumer vertices, PoseStack.Pose pose, float size, int alpha) {
        put(vertices, pose, 0.0F, -size, 0.0F, 0.0F, 1.0F, alpha, 0.0F, 1.0F);
        put(vertices, pose, size * 2.4F, -size, 0.0F, 1.0F, 1.0F, alpha, 0.0F, 1.0F);
        put(vertices, pose, size * 2.4F, size, 0.0F, 1.0F, 0.0F, alpha, 0.0F, 1.0F);
        put(vertices, pose, 0.0F, size, 0.0F, 0.0F, 0.0F, alpha, 0.0F, 1.0F);
    }

    private static void put(VertexConsumer vertices, PoseStack.Pose pose, float x, float y, float z, float u, float v,
                            int alpha, float nx, float nz) {
        vertices.vertex(pose.pose(), x, y, z).color(255, 255, 255, alpha).uv(u, v)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(pose.normal(), nx, 0.0F, nz).endVertex();
    }

    private RevolverHandEffects() {}
}
