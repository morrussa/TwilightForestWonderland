package dev.twilightwonderland.client.charcoal;

import com.mojang.math.Axis;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.charcoal.CharcoalNetwork.Phase;
import dev.twilightwonderland.charcoal.CharcoalNetwork.Portrait;
import dev.twilightwonderland.charcoal.Identification;
import dev.twilightwonderland.charcoal.PainterCharcoalItem;
import dev.twilightwonderland.client.companion.ClientRabbitBodyState;
import dev.twilightwonderland.client.firstperson.FirstPersonChannel;
import dev.twilightwonderland.client.firstperson.FirstPersonController;
import dev.twilightwonderland.client.firstperson.FirstPersonFrame;
import dev.twilightwonderland.client.firstperson.FirstPersonItemRenderer;
import dev.twilightwonderland.client.firstperson.FirstPersonLayer;
import dev.twilightwonderland.cognitive.SenTier;
import dev.twilightwonderland.sen.ClientSen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

import java.util.Locale;
import java.util.Set;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class CharcoalPresentation implements FirstPersonLayer {
    private static final CharcoalPresentation INSTANCE = new CharcoalPresentation();
    private static final Set<FirstPersonChannel> DRAW = Set.of(FirstPersonChannel.HANDS, FirstPersonChannel.HUD);
    private Portrait portrait;
    private CharcoalSketch sketch;
    private Component name;
    private int releaseTicks;
    private PlayerModel<LivingEntity> rabbit;

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> FirstPersonController.register(
                ResourceLocation.fromNamespaceAndPath(TwilightWonderland.MOD_ID, "charcoal"),
                FirstPersonController.ITEM_PRIORITY + 1, INSTANCE));
    }

    public static void receive(Portrait packet) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        if (packet.phase() == Phase.CANCEL) {
            INSTANCE.reset();
            if (mc.player.getUseItem().getItem() instanceof PainterCharcoalItem) mc.player.stopUsingItem();
            return;
        }
        if (packet.phase() == Phase.LOCK) INSTANCE.reset();
        INSTANCE.portrait = packet;
        INSTANCE.releaseTicks = packet.phase() == Phase.RELEASE ? 9 : 0;
        if (mc.level.getEntity(packet.target()) instanceof LivingEntity target) INSTANCE.name = target.getDisplayName();
    }

    @Override
    public void reset() {
        portrait = null;
        sketch = null;
        name = null;
        releaseTicks = 0;
    }

    @Override
    public void tick(FirstPersonFrame frame) {
        if (releaseTicks > 0 && --releaseTicks == 0) reset();
    }

    @Override
    public Set<FirstPersonChannel> channels(FirstPersonFrame frame) {
        if (portrait == null) return Set.of();
        if (releaseTicks > 0) return Set.of(FirstPersonChannel.HUD);
        return frame.player().getUseItem().getItem() instanceof PainterCharcoalItem ? DRAW : Set.of();
    }

    @Override
    public boolean hands(FirstPersonFrame frame, RenderHandEvent event) {
        var player = frame.player();
        if (event.getHand() != player.getUsedItemHand()) return false;
        HumanoidArm arm = event.getHand() == InteractionHand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite();
        int side = arm == HumanoidArm.RIGHT ? 1 : -1;
        float time = player.getTicksUsingItem() + frame.partialTick();
        float grip = (float) Mth.smoothstep(Mth.clamp((time - 14) / 16, 0, 1));
        float motion = (1 - grip) * frame.effectScale();
        var pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(side * (.32F + .036F * motion * Mth.sin(time * 1.45F)),
                -.20F + .022F * motion * Mth.cos(time * .8F), -.78F);
        pose.pushPose();
        pose.mulPose(Axis.ZP.rotationDegrees(-side * 25));
        pose.mulPose(Axis.XP.rotationDegrees(-18));
        FirstPersonItemRenderer.wrist(pose, event, player, arm);
        pose.popPose();

        pose.pushPose();
        pose.translate(-side * .055F, .07F, .04F);
        pose.mulPose(Axis.ZP.rotationDegrees(45 + side * 33 + motion * Mth.sin(time) * 6));
        pose.scale(.41F, .41F, .41F);
        frame.minecraft().getItemRenderer().renderStatic(player.getUseItem(), ItemDisplayContext.NONE,
                event.getPackedLight(), OverlayTexture.NO_OVERLAY, pose, event.getMultiBufferSource(), player.level(), 0);
        pose.popPose();

        if (grip > 0) {
            if (rabbit == null) rabbit = new PlayerModel<>(frame.minecraft().getEntityModels().bakeLayer(ModelLayers.PLAYER_SLIM), true);
            boolean right = arm == HumanoidArm.RIGHT;
            var skin = event.getMultiBufferSource().getBuffer(RenderType.entityCutoutNoCull(ClientRabbitBodyState.ALEX_SKIN_TEXTURE));
            pose.translate(side * (.085F + (1 - grip) * 1.35F), -.015F, .12F);
            pose.mulPose(Axis.ZP.rotationDegrees(-side * (85 - grip * 29)));
            pose.mulPose(Axis.XP.rotationDegrees(-14));
            pose.scale(.87F, .87F, .87F);
            pose.translate(side * 5.5F / 16, -12.5F / 16, 0);
            (right ? rabbit.rightArm : rabbit.leftArm).render(pose, skin, event.getPackedLight(), OverlayTexture.NO_OVERLAY);
            (right ? rabbit.rightSleeve : rabbit.leftSleeve).render(pose, skin, event.getPackedLight(), OverlayTexture.NO_OVERLAY);
        }
        pose.popPose();
        return true;
    }

    @Override
    public void hud(FirstPersonFrame frame, GuiGraphics g) {
        var mc = frame.minecraft();
        if (sketch == null && frame.player().level().getEntity(portrait.target()) instanceof LivingEntity target) {
            sketch = new CharcoalSketch(target);
        }
        int ticks = releaseTicks > 0 ? portrait.ticks() : frame.player().getTicksUsingItem();
        float absorption = releaseTicks > 0 ? portrait.absorption() : frame.player().getAbsorptionAmount();
        float progress = Math.min(1, (ticks + frame.partialTick()) / Identification.FULL_TICKS);
        SenTier tier = SenTier.classify(ClientSen.get());
        boolean anatomy = tier == SenTier.LOW;
        float scale = Math.min(1.25F, Math.min(g.guiHeight() / 230F, g.guiWidth() / 320F));
        var pose = g.pose();
        pose.pushPose();
        pose.translate(g.guiWidth() * .21F, g.guiHeight() * .45F, 0);
        pose.scale(scale, scale, 1);
        pose.translate(-28, -31, 0);
        g.drawManaged(() -> {
            g.fill(-3, -3, 60, 69, 0x90241A1C);
            g.fill(-4, -5, 59, 67, anatomy ? 0xF9E5B591 : 0xF5EAD8B4);
            g.fill(-1, -2, 56, 1, 0x6646322C);
            g.fill(0, 59, 56, 60, 0x6046322C);
            if (sketch != null) sketch.draw(g, progress, anatomy, tier == SenTier.HIGH ? 0xFF29242A : 0xFF6F2427);
            int filled = Math.round(progress * 54);
            for (int i = 0; i < 54; i += 18) {
                g.fill(1 + i, 62, 17 + i, 64, 0x70453329);
                if (filled > i) g.fill(1 + i, 62, 1 + Math.min(i + 16, filled), 64, anatomy ? 0xFF9F2430 : 0xFF302629);
            }
            if (releaseTicks > 0) {
                for (int i = 0; i < 52; i++) {
                    int y = 54 - i + (i / 7) % 2;
                    g.fill(i + 2, y, i + 3, y + 4, 0xFF2A1718);
                    g.fill(i + 2, y - 1, i + 3, y, 0xFFFFE6C1);
                }
            }
        });
        if (name != null) g.drawCenteredString(mc.font, mc.font.plainSubstrByWidth(name.getString(), 108), 28, -17, 0xFFFFE5AD);
        Identification quote = Identification.quote(ticks, absorption);
        Component caption = quote.damage() > 0
                ? Component.translatable("hud.twilight_wonderland.charcoal.price", Identification.percent(ticks),
                        String.format(Locale.ROOT, "%.1f", quote.cost()))
                : Component.translatable("hud.twilight_wonderland.charcoal.drawing");
        g.drawCenteredString(mc.font, caption, 28, 72, 0xFFFFD063);
        pose.popPose();
    }
}
