package dev.twilightwonderland.client.boat;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.boat.BoatEntities;
import dev.twilightwonderland.boat.PaperBoat;
import dev.twilightwonderland.item.WonderlandItems;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Quaternionf;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class PaperBoatRenderer extends EntityRenderer<PaperBoat> {
    private static final ResourceLocation HULL_MODEL = new ResourceLocation(TwilightWonderland.MOD_ID, "item/paper_boat");
    private static final float HULL_SCALE = 1.55F;
    // ItemRenderer centers on (8, 8, 8). Lift that pivot to align the model's bottom with the hitbox.
    private static final float HULL_ORIGIN_Y = 0.085F;

    private final ItemRenderer items;
    private final ModelManager models;
    private final ItemStack hull = new ItemStack(WonderlandItems.PAPER_BOAT.get());

    public PaperBoatRenderer(EntityRendererProvider.Context context) {
        super(context);
        items = context.getItemRenderer();
        models = context.getModelManager();
        shadowRadius = 0.65F;
    }

    @SubscribeEvent
    public static void registerRenderer(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(BoatEntities.PAPER_BOAT.get(), PaperBoatRenderer::new);
    }

    @SubscribeEvent
    public static void registerModel(ModelEvent.RegisterAdditional event) {
        event.register(HULL_MODEL);
    }

    @Override
    public void render(PaperBoat boat, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        pose.pushPose();
        pose.translate(0.0F, HULL_ORIGIN_Y + boat.hullLift(partialTick), 0.0F);
        pose.mulPose(Axis.YP.rotationDegrees(180.0F - yaw)); // The bow points toward model -Z.

        float hurtTime = boat.getHurtTime() - partialTick;
        if (hurtTime > 0.0F) {
            float damage = Math.max(boat.getDamage() - partialTick, 0.0F);
            pose.mulPose(Axis.XP.rotationDegrees(Mth.sin(hurtTime) * hurtTime * damage * boat.getHurtDir() / 10.0F));
        }
        float bubbleAngle = boat.getBubbleAngle(partialTick);
        if (!Mth.equal(bubbleAngle, 0.0F)) {
            pose.mulPose(new Quaternionf().rotationAxis(bubbleAngle * Mth.DEG_TO_RAD, 1.0F, 0.0F, 1.0F));
        }

        // Rowing rocks the folded hull instead of drawing vanilla oars or changing the rider model.
        float left = Mth.sin(boat.getRowingTime(Boat.PADDLE_LEFT, partialTick));
        float right = Mth.sin(boat.getRowingTime(Boat.PADDLE_RIGHT, partialTick));
        if (left != 0.0F || right != 0.0F) {
            pose.mulPose(Axis.XP.rotationDegrees(1.5F * (left + right)));
            pose.mulPose(Axis.ZP.rotationDegrees(3.0F * (left - right)));
        }

        pose.scale(HULL_SCALE, HULL_SCALE, HULL_SCALE);
        items.render(hull, ItemDisplayContext.NONE, false, pose, buffers, light, OverlayTexture.NO_OVERLAY,
                models.getModel(HULL_MODEL));
        pose.popPose();
        super.render(boat, yaw, partialTick, pose, buffers, light);
    }

    @Override
    public ResourceLocation getTextureLocation(PaperBoat boat) {
        return InventoryMenu.BLOCK_ATLAS;
    }
}
