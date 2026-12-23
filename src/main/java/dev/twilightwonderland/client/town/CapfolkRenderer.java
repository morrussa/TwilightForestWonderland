package dev.twilightwonderland.client.town;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.town.Capfolk;
import dev.twilightwonderland.town.TownAddress;
import dev.twilightwonderland.town.TownResidents;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.EnumMap;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class CapfolkRenderer extends MobRenderer<Capfolk, CapfolkModel> {
    private final EnumMap<TownAddress, ResourceLocation> skins = new EnumMap<>(TownAddress.class);

    @SubscribeEvent public static void layers(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(CapfolkModel.LAYER, CapfolkModel::layer);
    }

    @SubscribeEvent public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(TownResidents.CAPFOLK.get(), CapfolkRenderer::new);
    }

    private CapfolkRenderer(EntityRendererProvider.Context context) {
        super(context, new CapfolkModel(context.bakeLayer(CapfolkModel.LAYER)), .35F);
        for (var job : TownAddress.values()) {
            skins.put(job, ResourceLocation.fromNamespaceAndPath(TwilightWonderland.MOD_ID,
                    "textures/entity/capfolk/" + job.getSerializedName() + ".png"));
        }
        addLayer(new Wares(this, context.getItemInHandRenderer()));
    }

    @Override public ResourceLocation getTextureLocation(Capfolk entity) { return skins.get(entity.address()); }

    /** The samples are a visual prop, not seven endlessly renewable equipment drops. */
    private static final class Wares extends RenderLayer<Capfolk, CapfolkModel> {
        private final ItemInHandRenderer items;
        private final EnumMap<TownAddress, ItemStack> samples = new EnumMap<>(TownAddress.class);
        private final ItemStack cup = new ItemStack(Items.FLOWER_POT);

        Wares(CapfolkRenderer renderer, ItemInHandRenderer items) {
            super(renderer);
            this.items = items;
            for (var shop : TownAddress.values()) {
                samples.put(shop, new ItemStack(switch (shop) {
                    case FLORIST -> Items.OXEYE_DAISY;
                    case APOTHECARY -> Items.HONEY_BOTTLE;
                    case COLLECTOR -> Items.CLOCK;
                    case BAKER -> Items.BREAD;
                    case TAILOR -> Items.SHEARS;
                    case POSTMASTER -> Items.PAPER;
                    case GROWER -> Items.RED_MUSHROOM;
                }));
            }
        }

        @Override public void render(PoseStack poses, MultiBufferSource buffers, int light, Capfolk resident,
                                     float stride, float speed, float partial, float age, float yaw, float pitch) {
            if (resident.isInvisible()) return;
            poses.pushPose();
            getParentModel().sleeve().translateAndRotate(poses);
            poses.translate(0, .35, -.095);
            poses.mulPose(Axis.XP.rotationDegrees(-90));
            poses.mulPose(Axis.YP.rotationDegrees(180));
            poses.scale(.7F, .7F, .7F);
            items.renderItem(resident, resident.atTea() ? cup : samples.get(resident.address()),
                    ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, false, poses, buffers, light);
            poses.popPose();
        }
    }
}
