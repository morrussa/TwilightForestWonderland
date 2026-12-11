package dev.twilightwonderland.client.boat;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.boat.BoatEntities;
import dev.twilightwonderland.boat.PaperBoat;
import dev.twilightwonderland.boat.PaperBoatColors;
import dev.twilightwonderland.item.WonderlandItems;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterColorHandlersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Quaternionf;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class PaperBoatRenderer extends EntityRenderer<PaperBoat> {
    private final PaperBoatModel model = new PaperBoatModel();

    public PaperBoatRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 0.72F;
    }

    @SubscribeEvent
    public static void registerRenderer(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(BoatEntities.PAPER_BOAT.get(), PaperBoatRenderer::new);
    }

    @SubscribeEvent
    public static void registerItemColors(RegisterColorHandlersEvent.Item event) {
        event.register((stack, tintIndex) -> tintIndex == 0
                        ? PaperBoatColors.tintPackedRgb(PaperBoatColors.getColor(stack))
                        : 0xFFFFFF,
                WonderlandItems.PAPER_BOAT.get());
    }

    @Override
    public void render(PaperBoat boat, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        pose.pushPose();

        float age = boat.tickCount + partialTick;
        boolean floating = boat.isInWater() && !boat.isUnderWater();
        float waterBob = floating ? Mth.sin(age * 0.09F) * 0.022F : 0.0F;
        pose.translate(0.0F, boat.hullLift(partialTick) + waterBob, 0.0F);
        pose.mulPose(Axis.YP.rotationDegrees(180.0F - yaw)); // Model -Z points toward the bow.

        float hurtTime = boat.getHurtTime() - partialTick;
        if (hurtTime > 0.0F) {
            float damage = Math.max(boat.getDamage() - partialTick, 0.0F);
            pose.mulPose(Axis.XP.rotationDegrees(Mth.sin(hurtTime) * hurtTime * damage * boat.getHurtDir() / 10.0F));
        }

        float bubbleAngle = boat.getBubbleAngle(partialTick);
        if (!Mth.equal(bubbleAngle, 0.0F)) {
            pose.mulPose(new Quaternionf().setAngleAxis(bubbleAngle * Mth.DEG_TO_RAD, 1.0F, 0.0F, 1.0F));
        }

        // Gentle fairy-tale water sway, turn banking, bow-up glide pitch, and soft rowing rock
        float swayRoll = floating ? Mth.sin(age * 0.065F) * 1.35F : 0.0F;
        float swayPitch = floating ? Mth.cos(age * 0.055F) * 0.85F : 0.0F;
        float left = Mth.sin(boat.getRowingTime(Boat.PADDLE_LEFT, partialTick));
        float right = Mth.sin(boat.getRowingTime(Boat.PADDLE_RIGHT, partialTick));
        float rowPitch = 1.2F * (left + right);
        float rowRoll = 2.4F * (left - right);

        pose.mulPose(Axis.XP.rotationDegrees(swayPitch + boat.glidePitch(partialTick) + rowPitch));
        pose.mulPose(Axis.ZP.rotationDegrees(swayRoll + boat.steerLean(partialTick) + rowRoll));

        float flutterDeg = floating ? Mth.sin(age * 0.12F) * 1.1F : 0.0F;
        float[] rgb = PaperBoatColors.tintRgb(boat.getPaperColor());
        VertexConsumer consumer = buffers.getBuffer(RenderType.entitySolid(PaperBoatModel.TEXTURE));
        model.renderOrigami(pose, consumer, light, OverlayTexture.NO_OVERLAY,
                rgb[0], rgb[1], rgb[2], 1.0F, boat.foldOpen(partialTick), flutterDeg);

        if (!boat.isUnderWater()) {
            VertexConsumer waterMask = buffers.getBuffer(RenderType.waterMask());
            model.renderWaterMask(pose, waterMask);
        }

        pose.popPose();
        super.render(boat, yaw, partialTick, pose, buffers, light);
    }

    @Override
    public ResourceLocation getTextureLocation(PaperBoat boat) {
        return PaperBoatModel.TEXTURE;
    }
}
