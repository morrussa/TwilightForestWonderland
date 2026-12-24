package dev.twilightwonderland.client.decor;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.twilightwonderland.client.firstperson.BondSceneRig;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.decor.*;
import dev.twilightwonderland.sen.ClientSen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.phys.Vec3;

/** Private changes to the table setting must not edit the shared world or spend a second cup. */
final class TeaSettingRenderer implements BlockEntityRenderer<TeaSetting> {
    private final ItemRenderer items;
    private final ItemStack[] flowers = {ItemStack.EMPTY, new ItemStack(Items.POPPY), new ItemStack(Items.OXEYE_DAISY),
            new ItemStack(Items.CORNFLOWER)};

    TeaSettingRenderer(BlockEntityRendererProvider.Context context) { items = context.getItemRenderer(); }

    @Override public void render(TeaSetting tile, float pt, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        var state = tile.getBlockState();
        var block = state.getBlock();
        if (block instanceof TeaChairBlock && !state.getValue(TeaChairBlock.GUEST)) return;
        if (block == WonderlandDecorContent.TEAPOT.get()) return;
        var mc = Minecraft.getInstance();
        boolean low = ClientSen.get() <= WonderlandConfig.LOW_SEN_THRESHOLD.get();
        pose.pushPose();
        try {
            pose.translate(.5, 0, .5);
            var face = state.getValue(HorizontalDirectionalBlock.FACING);
            pose.mulPose(Axis.YP.rotationDegrees(-face.toYRot()));
            if (block instanceof TeaChairBlock) {
                if (low) {
                    for (int x : new int[]{-1, 1}) for (int z : new int[]{-1, 1}) {
                        pose.pushPose();
                        pose.translate(.31 * x - .16, 0, .31 * z - .16);
                        pose.scale(.32F, .26F, .32F);
                        mc.getBlockRenderer().renderSingleBlock(Blocks.COBBLED_DEEPSLATE.defaultBlockState(), pose,
                                buffers, light, overlay);
                        pose.popPose();
                    }
                }
                if (tile.servings() > 0) {
                    pose.translate(.32, 1.22, -.28);
                    pose.scale(.38F, .38F, .38F);
                    draw(flowers[Math.min(3, tile.servings())], pose, buffers, light);
                }
            } else if (block == WonderlandDecorContent.CAKE_STAND.get()) {
                for (int i = 0; i < 3; i++) {
                    ItemStack food = tile.tier(i);
                    if (food.isEmpty()) continue;
                    pose.pushPose();
                    boolean cake = food.is(Items.CAKE);
                    pose.translate(0, (3 + i * 5) / 16.0 + (cake ? .12 : .029), 0);
                    pose.mulPose(Axis.YP.rotationDegrees(31 * i));
                    if (!cake) pose.mulPose(Axis.XP.rotationDegrees(90));
                    float size = (cake ? .44F : .69F) - .085F * i;
                    pose.scale(size, size, size);
                    draw(food, pose, buffers, light);
                    pose.popPose();
                }
            } else {
                if (low && block == WonderlandDecorContent.CHIPPED_CUP.get() && mc.player != null
                        && mc.player.getVehicle() instanceof TeaSeat seat && isGuestPlace(seat, tile)) {
                    float t = Mth.clamp((seat.tickCount + pt - 40) / 30F, 0, 1);
                    pose.mulPose(Axis.YP.rotationDegrees(180 * t * t * (3 - 2 * t)));
                }
                pose.translate(0, .125, 0);
                pose.scale(.56F, .56F, .56F);
                draw(new ItemStack(block), pose, buffers, light);
                if (tile.servings() > 0) {
                    var surface = new BondSceneRig.Surface(pose.last(),
                            buffers.getBuffer(RenderType.entityCutoutNoCull(BondSceneRig.WHITE)), light);
                    surface.quad(0xffac5423, new Vec3(-.251,.121,.251), new Vec3(.251,.121,.251),
                            new Vec3(.251,.121,-.251), new Vec3(-.251,.121,-.251));
                }
            }
        } finally { pose.popPose(); }
    }

    private static boolean isGuestPlace(TeaSeat seat, TeaSetting cup) {
        var chair = seat.level().getBlockState(seat.blockPosition());
        return chair.getBlock() instanceof TeaChairBlock && chair.getValue(TeaChairBlock.GUEST)
                && seat.blockPosition().relative(chair.getValue(HorizontalDirectionalBlock.FACING))
                .above().equals(cup.getBlockPos());
    }

    private void draw(ItemStack item, PoseStack pose, MultiBufferSource buffers, int light) {
        items.renderStatic(item, ItemDisplayContext.NONE, light, OverlayTexture.NO_OVERLAY, pose, buffers,
                Minecraft.getInstance().level, 0);
    }
}
