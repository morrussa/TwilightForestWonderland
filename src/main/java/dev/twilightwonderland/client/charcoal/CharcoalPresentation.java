package dev.twilightwonderland.client.charcoal;

import com.mojang.math.Axis;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.charcoal.CharcoalNetwork.Phase;
import dev.twilightwonderland.charcoal.CharcoalNetwork.Portrait;
import dev.twilightwonderland.charcoal.Identification;
import dev.twilightwonderland.charcoal.PainterCharcoalItem;
import dev.twilightwonderland.client.companion.ClientCompanionState;
import dev.twilightwonderland.client.companion.ClientRabbitBodyState;
import dev.twilightwonderland.client.firstperson.FirstPersonChannel;
import dev.twilightwonderland.client.firstperson.FirstPersonController;
import dev.twilightwonderland.client.firstperson.FirstPersonFrame;
import dev.twilightwonderland.client.firstperson.FirstPersonItemRenderer;
import dev.twilightwonderland.client.firstperson.FirstPersonLayer;
import dev.twilightwonderland.client.firstperson.UseTimeline;
import dev.twilightwonderland.config.WonderlandClientConfig;
import dev.twilightwonderland.sound.WonderlandSounds;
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
    private static final Set<FirstPersonChannel> DRAW = Set.of(FirstPersonChannel.HANDS, FirstPersonChannel.HUD,
            FirstPersonChannel.AUDIO);
    private static final ResourceLocation FOLIO = ResourceLocation.fromNamespaceAndPath(
            TwilightWonderland.MOD_ID, "textures/gui/charcoal_folio.png");
    private final UseTimeline<Portrait> cues = new UseTimeline<>();
    private Portrait portrait;
    private CharcoalSketch sketch;
    private Component name;
    private int releaseTicks;
    private int drawingSide = 1;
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
        if (packet.phase() == Phase.LOCK) {
            INSTANCE.reset();
            HumanoidArm arm = mc.player.getUsedItemHand() == InteractionHand.MAIN_HAND
                    ? mc.player.getMainArm() : mc.player.getMainArm().getOpposite();
            INSTANCE.drawingSide = arm == HumanoidArm.RIGHT ? 1 : -1;
        }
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
        cues.reset();
        rabbit = null;
    }

    @Override
    public void tick(FirstPersonFrame frame) {
        if (releaseTicks > 0 && --releaseTicks == 0) reset();
        cues.advance(portrait != null && portrait.phase() == Phase.LOCK
                && frame.player().getUseItem().getItem() instanceof PainterCharcoalItem ? portrait : null,
                frame.player().getTicksUsingItem());
    }

    @Override
    public void audioTick(FirstPersonFrame frame, boolean ownsAudio) {
        if (!ownsAudio) return;
        var player = frame.player();
        if (cues.crossed(2) || cues.crossed(10)) player.playSound(WonderlandSounds.CHARCOAL_STROKE.get(),
                .46F, cues.crossed(2) ? 1.12F : .89F);
        if (cues.crossed(20)) player.playSound(WonderlandSounds.CHARCOAL_CUFF.get(), .45F, .95F);
        if (cues.crossed(Identification.FULL_TICKS)) player.playSound(WonderlandSounds.HEARTBEAT_CLOSE.get(), .38F, 1.12F);
    }

    @Override
    public Set<FirstPersonChannel> channels(FirstPersonFrame frame) {
        if (portrait == null) return Set.of();
        if (releaseTicks > 0) return Set.of(FirstPersonChannel.HUD);
        if (!(frame.player().getUseItem().getItem() instanceof PainterCharcoalItem)) return Set.of();
        return WonderlandClientConfig.customFirstPersonAnimationsEnabled() && frame.firstPerson()
                && frame.minecraft().getEntityRenderDispatcher().getRenderer(frame.player())
                instanceof net.minecraft.client.renderer.entity.player.PlayerRenderer
                ? DRAW : Set.of(FirstPersonChannel.HUD, FirstPersonChannel.AUDIO);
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
        float draw = Mth.sin(time * 1.45F) * motion;
        var pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(side * (.36F + .04F * draw - .03F * grip),
                -.20F + .018F * motion * Mth.cos(time * .8F) - .06F * Mth.clamp(time / 30F, 0, 1), -.78F);
        pose.pushPose();
        pose.mulPose(Axis.ZP.rotationDegrees(-side * 25));
        pose.mulPose(Axis.XP.rotationDegrees(-18));
        FirstPersonItemRenderer.wrist(pose, event, player, arm);
        pose.popPose();

        pose.pushPose();
        pose.translate(-side * .063F, .073F, .047F);
        pose.mulPose(Axis.ZP.rotationDegrees(side * (32 + draw * 8 - grip * 7)));
        pose.mulPose(Axis.YP.rotationDegrees(side * -18));
        pose.scale(.53F, .53F, .53F);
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
        float absorption = releaseTicks > 0 ? portrait.absorption() : ClientCompanionState.watchBasePool();
        float progress = Math.min(1, (ticks + frame.partialTick()) / Identification.FULL_TICKS);
        SenTier tier = SenTier.classify(ClientSen.get());
        boolean anatomy = tier == SenTier.LOW;
        float scale = Math.min(1.10F, Math.min(g.guiHeight() / 250F, g.guiWidth() / 360F));
        var pose = g.pose();
        pose.pushPose();
        int side = drawingSide;
        float tear = releaseTicks == 0 ? 0 : Mth.clamp((9 - releaseTicks + frame.partialTick()) / 9F, 0, 1);
        pose.translate(g.guiWidth() * (side > 0 ? .21F : .79F),
                g.guiHeight() * .395F + frame.effectScale() * (tear * tear * 6 + Math.max(0, 1 - ticks / 6F) * 9), 0);
        pose.mulPose(Axis.ZP.rotationDegrees(side * frame.effectScale() * (-3 + progress * 3 - tear * 7)));
        pose.scale(scale, scale, 1);
        pose.translate(-28, -31, 0);
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        g.blit(FOLIO, -12, -15, 0, 0, 80, 96, 80, 96);
        com.mojang.blaze3d.systems.RenderSystem.disableBlend();
        g.drawManaged(() -> {
            if (anatomy) g.fill(-1, 0, 57, 61, 0x21A93028);
            if (sketch != null) sketch.draw(g, progress, anatomy, tier == SenTier.HIGH ? 0xFF29242A : 0xFF6F2427);
            for (int i = 0; i < 3; i++) {
                int x = 2 + i * 18;
                int width = Mth.clamp((ticks - 10 * i) * 15 / 10, 0, 15);
                if (width > 0) g.fill(x, 66, x + width, 68, width == 15 ? 0xFFFFDF79 : anatomy ? 0xFFD54548 : 0xFFA58169);
            }
            if (releaseTicks > 0) {
                for (int i = 0; i < Math.min(52, (int)(tear * 180) + 3); i++) {
                    int y = 54 - i + (i / 7) % 2;
                    g.fill(i + 2, y, i + 3, y + 4, 0xFF2A1718);
                    g.fill(i + 2, y - 1, i + 3, y, 0xFFFFE6C1);
                }
            }
        });
        if (name != null) g.drawCenteredString(mc.font, mc.font.plainSubstrByWidth(name.getString(), 108), 28, -25, 0xFFFFE5AD);
        Identification quote = Identification.quote(ticks, absorption);
        Component caption = quote.damage() > 0
                ? Component.translatable("hud.twilight_wonderland.charcoal.price", Identification.percent(ticks),
                        String.format(Locale.ROOT, "%.1f", quote.cost()))
                : Component.translatable("hud.twilight_wonderland.charcoal.drawing");
        int half = mc.font.width(caption) / 2 + 4;
        g.fill(28 - half, 81, 28 + half, 94, 0xBB211B28);
        g.drawCenteredString(mc.font, caption, 28, 83, 0xFFFFD986);
        pose.popPose();
    }
}
