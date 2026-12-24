package dev.twilightwonderland.client.firstperson;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexSorting;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.client.bond.BondDialogueScreen;
import dev.twilightwonderland.client.companion.PocketWatchPresentation;
import dev.twilightwonderland.client.companion.RabbitHugCinematicClient;
import dev.twilightwonderland.client.grapple.GrappleHandRenderer;
import dev.twilightwonderland.client.guillotine.GuillotineCinematicClient;
import dev.twilightwonderland.client.hatter.MadHatterTeaCinematicClient;
import dev.twilightwonderland.client.hallucination.HallucinationSensoryEffects;
import dev.twilightwonderland.client.item.MedicineAnimation;
import dev.twilightwonderland.client.item.DealerScene;
import dev.twilightwonderland.client.item.RevolverReloadPresentation;
import dev.twilightwonderland.client.lake.PastRabbitEmbraceCinematicClient;
import dev.twilightwonderland.client.lake.PastRabbitStrangleCinematicClient;
import dev.twilightwonderland.client.lich.LichGrabCinematicClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.ForgeHooksClient;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.LinkedHashMap;
import java.util.Map;
import org.joml.Matrix4f;

/**
 * The mod's single presentation entry point. Does not change camera options, game mode,
 * player input, health or inventory. Future scenes register a higher-priority layer here.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class FirstPersonController {
    public static final int AMBIENT_PRIORITY = 0;
    public static final int ITEM_PRIORITY = 100;
    public static final int SCENE_PRIORITY = 200;
    private record Entry(int priority, FirstPersonLayer layer) {}
    private static final Map<ResourceLocation, Entry> LAYERS = new LinkedHashMap<>();
    private static final MedicineAnimation MEDICINE = new MedicineAnimation();
    private static LocalPlayer player;
    private static ClientLevel level;

    static {
        register(new ResourceLocation(TwilightWonderland.MOD_ID, "guillotine"),
                SCENE_PRIORITY, GuillotineCinematicClient.INSTANCE);
        register(new ResourceLocation(TwilightWonderland.MOD_ID, "rabbit_hug"),
                SCENE_PRIORITY - 1, RabbitHugCinematicClient.INSTANCE);
        register(new ResourceLocation(TwilightWonderland.MOD_ID, "past_rabbit_strangle"),
                SCENE_PRIORITY - 1, PastRabbitStrangleCinematicClient.INSTANCE);
        register(ResourceLocation.fromNamespaceAndPath(TwilightWonderland.MOD_ID, "mad_hatter_tea"),
                SCENE_PRIORITY - 1, MadHatterTeaCinematicClient.INSTANCE);
        register(ResourceLocation.fromNamespaceAndPath(TwilightWonderland.MOD_ID, "past_rabbit_embrace"),
                SCENE_PRIORITY - 1, PastRabbitEmbraceCinematicClient.INSTANCE);
        register(new ResourceLocation(TwilightWonderland.MOD_ID, "lich_grab"),
                SCENE_PRIORITY - 2, LichGrabCinematicClient.INSTANCE);
        register(new ResourceLocation(TwilightWonderland.MOD_ID, "dealer"),
                SCENE_PRIORITY - 3, DealerScene.INSTANCE);
        register(new ResourceLocation(TwilightWonderland.MOD_ID, "medicine"), ITEM_PRIORITY, MEDICINE);
        register(new ResourceLocation(TwilightWonderland.MOD_ID, "revolver_reload"), ITEM_PRIORITY,
                RevolverReloadPresentation.INSTANCE);
        register(ResourceLocation.fromNamespaceAndPath(TwilightWonderland.MOD_ID, "hatter_grapple"), ITEM_PRIORITY,
                GrappleHandRenderer.INSTANCE);
        register(new ResourceLocation(TwilightWonderland.MOD_ID, "pocket_watch"), ITEM_PRIORITY - 1,
                PocketWatchPresentation.INSTANCE);
        register(new ResourceLocation(TwilightWonderland.MOD_ID, "hallucinations"),
                AMBIENT_PRIORITY, new HallucinationSensoryEffects());
    }

    /** Register once during client setup, on the client thread, before rendering starts. */
    public static void register(ResourceLocation id, int priority, FirstPersonLayer layer) {
        if (LAYERS.putIfAbsent(id, new Entry(priority, layer)) != null) {
            throw new IllegalArgumentException("Duplicate first-person layer: " + id);
        }
    }

    public static void medicineFinished(boolean suppressed, boolean injection) {
        if (frame(0) != null) MEDICINE.finished(suppressed, injection);
    }

    private static FirstPersonFrame frame(float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != player || mc.level != level) {
            reset();
            player = mc.player;
            level = mc.level;
        }
        if (player == null || level == null || !player.isAlive()) {
            reset();
            return null;
        }
        FirstPersonFrame frame = new FirstPersonFrame(mc, player, partialTick);
        for (Entry entry : LAYERS.values()) entry.layer().prepare(frame);
        return frame;
    }

    private static Map<FirstPersonChannel, FirstPersonLayer> owners(FirstPersonFrame frame) {
        return FirstPersonArbiter.resolve(LAYERS.values().stream()
                .map(e -> new FirstPersonArbiter.Claim<>(e.layer(), e.priority(), e.layer().channels(frame)))
                .toList());
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        FirstPersonFrame frame = frame(0);
        if (frame == null || frame.minecraft().isPaused()) return;
        for (Entry entry : LAYERS.values()) entry.layer().tick(frame);
        FirstPersonLayer audio = owners(frame).get(FirstPersonChannel.AUDIO);
        for (Entry entry : LAYERS.values()) entry.layer().audioTick(frame, entry.layer() == audio);
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void hands(RenderHandEvent event) {
        if (event.isCanceled()) return;
        if (Minecraft.getInstance().screen instanceof BondDialogueScreen) {
            event.setCanceled(true);
            return;
        }
        FirstPersonFrame frame = frame(event.getPartialTick());
        if (frame == null || !frame.firstPerson()) return;
        FirstPersonLayer owner = owners(frame).get(FirstPersonChannel.HANDS);
        if ((owner != null && owner.hands(frame, event)) || RevolverReloadPresentation.INSTANCE.idleHands(frame, event)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void camera(ViewportEvent.ComputeCameraAngles event) {
        FirstPersonFrame frame = frame((float) event.getPartialTick());
        if (frame == null || !frame.firstPerson()) return;
        FirstPersonLayer owner = owners(frame).get(FirstPersonChannel.CAMERA);
        if (owner != null) owner.camera(frame, event);
    }

    @SubscribeEvent
    public static void fov(ViewportEvent.ComputeFov event) {
        // Preserve the hand projection: the needle and skin must share a stable projection.
        if (!event.usedConfiguredFov()) return;
        FirstPersonFrame frame = frame((float) event.getPartialTick());
        if (frame == null || !frame.firstPerson()) return;
        FirstPersonLayer owner = owners(frame).get(FirstPersonChannel.FOV);
        if (owner != null) owner.fov(frame, event);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void tableHud(RenderGuiEvent.Pre event) {
        if (DealerScene.atTable() || Minecraft.getInstance().screen instanceof BondDialogueScreen) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void hud(RenderGuiEvent.Post event) {
        FirstPersonFrame frame = frame(event.getPartialTick());
        if (frame == null) return;
        FirstPersonLayer hud = owners(frame).get(FirstPersonChannel.HUD);
        if (hud != null && frame.hudVisible()) hud.hud(frame, event.getGuiGraphics());
    }

    @SubscribeEvent
    public static void screen(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        FirstPersonFrame frame = frame(event.renderTickTime);
        if (frame == null) return;
        FirstPersonLayer owner = owners(frame).get(FirstPersonChannel.OVERLAY);
        if (owner == null) return;
        // GameRenderer skips Gui.render altogether under F1, so RenderGuiEvent cannot own eyelids.
        // RenderTick END is before the main framebuffer is blitted. Restore both shared matrices.
        var mc = frame.minecraft();
        var window = mc.getWindow();
        float far = ForgeHooksClient.getGuiFarPlane();
        var modelView = RenderSystem.getModelViewStack();
        RenderSystem.backupProjectionMatrix();
        modelView.pushPose();
        try {
            RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0, window.getGuiScaledWidth(),
                    window.getGuiScaledHeight(), 0, 1000, far), VertexSorting.ORTHOGRAPHIC_Z);
            modelView.setIdentity();
            modelView.translate(0, 0, 1000 - far);
            RenderSystem.applyModelViewMatrix();
            GuiGraphics graphics = new GuiGraphics(mc, mc.renderBuffers().bufferSource());
            owner.overlay(frame, graphics);
            graphics.flush();
        } finally {
            RenderSystem.setShaderColor(1, 1, 1, 1);
            modelView.popPose();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.restoreProjectionMatrix();
        }
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        reset();
        player = null;
        level = null;
    }

    public static void reset() {
        for (Entry entry : LAYERS.values()) entry.layer().reset();
    }

    private FirstPersonController() {}
}
